package com.carlosamaral.petlives.dataexport.application

import com.carlosamaral.petlives.dataexport.domain.ExportRules
import com.carlosamaral.petlives.dataexport.domain.ExportTable
import com.carlosamaral.petlives.shared.audit.AuditAction
import com.carlosamaral.petlives.shared.audit.AuditWriter
import com.carlosamaral.petlives.shared.audit.AuthorRefs
import com.carlosamaral.petlives.shared.config.PetlivesProperties
import com.carlosamaral.petlives.shared.domain.AuthorRef
import com.carlosamaral.petlives.shared.domain.Page
import com.carlosamaral.petlives.shared.domain.PageRequest
import com.carlosamaral.petlives.shared.domain.ProblemException
import com.carlosamaral.petlives.shared.domain.ProblemType
import com.carlosamaral.petlives.shared.domain.Problems
import com.carlosamaral.petlives.shared.domain.Uuid7
import com.carlosamaral.petlives.shared.persistence.KeysetPaginator
import com.carlosamaral.petlives.shared.persistence.SortSpec
import com.carlosamaral.petlives.shared.persistence.instant
import com.carlosamaral.petlives.shared.persistence.instantOrNull
import com.carlosamaral.petlives.shared.persistence.longOrNull
import com.carlosamaral.petlives.shared.persistence.sql
import com.carlosamaral.petlives.shared.persistence.uuid
import com.carlosamaral.petlives.shared.persistence.uuidOrNull
import com.carlosamaral.petlives.shared.security.Pseudonymizer
import com.carlosamaral.petlives.shared.security.ScopeService
import jakarta.annotation.PreDestroy
import java.io.BufferedWriter
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths
import java.security.DigestOutputStream
import java.security.MessageDigest
import java.time.Clock
import java.time.Instant
import java.time.ZoneId
import java.time.temporal.IsoFields
import java.util.UUID
import java.util.concurrent.Executors
import org.slf4j.LoggerFactory
import org.springframework.dao.DuplicateKeyException
import org.springframework.jdbc.core.simple.JdbcClient
import org.springframework.stereotype.Service
import org.springframework.transaction.PlatformTransactionManager
import org.springframework.transaction.TransactionDefinition
import org.springframework.transaction.support.TransactionTemplate
import tools.jackson.databind.JsonNode
import tools.jackson.databind.ObjectMapper

data class ExportFileDto(val entity: String, val path: String, val rows: Long, val sha256: String)

/** `DataExportRunDto` (contratos §5.6). `files[].path` é relativo a `petlives.export-dir`. */
data class DataExportRunDto(
    val id: UUID, val trigger: String, val triggeredBy: AuthorRef?, val status: String, val fromServerSeq: Long, val toServerSeq: Long?,
    val startedAt: Instant, val finishedAt: Instant?, val rowCounts: JsonNode?, val files: JsonNode?, val errorMessage: String?,
)

data class ExportFilter(val status: String?, val from: Instant?, val to: Instant?)

/**
 * RF-B09: exportação incremental pseudonimizada para análise (ADR-007). Cada execução grava um arquivo JSON Lines por
 * tabela com as linhas de `server_seq` em `(from, to]`, `to` = marca d'água segura (ADR-012: nenhuma linha de
 * transação ainda aberta e nada depois da primeira dessas). Uma execução por vez (índice único parcial em `RUNNING`).
 */
@Service
class DataExportService(
    private val jdbc: JdbcClient,
    txManager: PlatformTransactionManager,
    private val mapper: ObjectMapper,
    private val pseudonymizer: Pseudonymizer,
    private val props: PetlivesProperties,
    private val audit: AuditWriter,
    private val authors: AuthorRefs,
    private val paginator: KeysetPaginator,
    private val scope: ScopeService,
    private val clock: Clock,
) {
    private val log = LoggerFactory.getLogger(DataExportService::class.java)
    private val executor = Executors.newSingleThreadExecutor { Thread(it, "data-export").apply { isDaemon = true } }
    private val snapshot = TransactionTemplate(txManager).apply {
        isolationLevel = TransactionDefinition.ISOLATION_REPEATABLE_READ
        isReadOnly = true
    }

    @PreDestroy
    fun shutdown() {
        executor.shutdown()
    }

    // ---------------------------------------------------------------- disparo

    /** X1 e agendamento: grava a execução `RUNNING` (409 se já houver uma) e processa em segundo plano. */
    fun start(trigger: String, userId: UUID?): DataExportRunDto {
        val id = startRun(trigger, userId)
        val accepted = get(id) // lido antes de iniciar o trabalho: a resposta 202 sempre mostra RUNNING
        executor.execute { runExport(id) }
        return accepted
    }

    /** Cria a linha `RUNNING` (commit imediato). Separado de [start] para os testes executarem [runExport] de forma síncrona. */
    fun startRun(trigger: String, userId: UUID?): UUID {
        failStale()
        val id = Uuid7.generate()
        val from = jdbc.sql("SELECT COALESCE(max(to_server_seq), 0) FROM data_export_run WHERE status = 'SUCCEEDED'").query(Long::class.java).single()
        try {
            jdbc.sql("INSERT INTO data_export_run (id, trigger, triggered_by, status, from_server_seq) VALUES (:id, :t, :u, 'RUNNING', :f)")
                .param("id", id).param("t", trigger).param("u", userId).param("f", from).update()
        } catch (e: DuplicateKeyException) {
            throw ProblemException(ProblemType.EXPORT_ALREADY_RUNNING, "Já existe uma exportação em andamento.")
        }
        audit.record(AuditAction.EXPORT, "data_export_run", id, metadata = mapOf("trigger" to trigger))
        return id
    }

    /** Execução que ficou `RUNNING` por mais de 6 horas (processo caiu) não pode travar as próximas. */
    private fun failStale() {
        jdbc.sql("UPDATE data_export_run SET status = 'FAILED', finished_at = now(), error_message = 'Interrompida (processo reiniciado ou sem resposta).' WHERE status = 'RUNNING' AND started_at < now() - interval '6 hours'").update()
    }

    // ---------------------------------------------------------------- execução

    fun runExport(runId: UUID) {
        try {
            val result = snapshot.execute { exportInSnapshot(runId) }!!
            jdbc.sql(
                "UPDATE data_export_run SET status = 'SUCCEEDED', to_server_seq = :to, finished_at = now(), row_counts = CAST(:rc AS jsonb), files = CAST(:f AS jsonb) WHERE id = :id",
            ).param("to", result.to).param("rc", mapper.writeValueAsString(result.counts)).param("f", mapper.writeValueAsString(result.files)).param("id", runId).update()
        } catch (e: Exception) {
            // Mensagem de exceção de banco pode ter valores: grava só a classe.
            log.error("Falha na exportação {}: {}", runId, e.javaClass.name)
            jdbc.sql("UPDATE data_export_run SET status = 'FAILED', finished_at = now(), error_message = :m WHERE id = :id")
                .param("m", "Falha ao gerar os arquivos (${e.javaClass.simpleName}).").param("id", runId).update()
        }
    }

    private class Result(val to: Long, val counts: Map<String, Long>, val files: List<ExportFileDto>)

    private fun exportInSnapshot(runId: UUID): Result {
        val from = jdbc.sql("SELECT from_server_seq FROM data_export_run WHERE id = :id").param("id", runId).query(Long::class.java).single()
        val tables = ExportRules.tables.filter { exists(it.table) }
        val watermark = watermark(tables, from)
        val counts = LinkedHashMap<String, Long>()
        val files = ArrayList<ExportFileDto>()
        if (watermark > from) {
            val dir = directory(runId)
            Files.createDirectories(dir)
            for (spec in tables) {
                val file = write(spec, dir.resolve("${spec.table}.jsonl"), from, watermark)
                if (file.rows == 0L) {
                    Files.deleteIfExists(dir.resolve("${spec.table}.jsonl"))
                    continue
                }
                counts[spec.table] = file.rows
                files += file.copy(path = "${dir.parent.fileName}/${dir.fileName}/${spec.table}.jsonl")
            }
        }
        return Result(watermark, counts, files)
    }

    private fun exists(table: String): Boolean = jdbc.sql("SELECT to_regclass(:t) IS NOT NULL").param("t", table).query(Boolean::class.java).single()

    /**
     * Marca d'água segura: menor entre a maior seq de linha segura e a (menor seq de linha ainda insegura − 1).
     * Assim nenhuma linha de transação aberta, nem uma de seq menor que commite depois, fica para trás.
     */
    private fun watermark(tables: List<ExportTable>, from: Long): Long {
        var safeMax = from
        var unsafeMin = Long.MAX_VALUE
        for (t in tables) {
            jdbc.sql(
                "SELECT max(server_seq) FILTER (WHERE server_txid < pg_snapshot_xmin(pg_current_snapshot())) AS safe_max, " +
                    "min(server_seq) FILTER (WHERE server_txid >= pg_snapshot_xmin(pg_current_snapshot())) AS unsafe_min FROM ${t.table} WHERE server_seq > :from",
            ).param("from", from).query { rs, _ -> rs.longOrNull("safe_max") to rs.longOrNull("unsafe_min") }.single().let { (safe, unsafe) ->
                if (safe != null && safe > safeMax) safeMax = safe
                if (unsafe != null && unsafe < unsafeMin) unsafeMin = unsafe
            }
        }
        val cap = if (unsafeMin == Long.MAX_VALUE) safeMax else minOf(safeMax, unsafeMin - 1)
        return maxOf(cap, from)
    }

    private fun write(spec: ExportTable, path: Path, from: Long, to: Long): ExportFileDto {
        val digest = MessageDigest.getInstance("SHA-256")
        var rows = 0L
        DigestOutputStream(Files.newOutputStream(path), digest).use { out ->
            BufferedWriter(java.io.OutputStreamWriter(out, StandardCharsets.UTF_8)).use { writer ->
                jdbc.sql("SELECT CAST(to_jsonb(t) AS text) FROM ${spec.table} t WHERE t.server_seq > :from AND t.server_seq <= :to ORDER BY t.server_seq")
                    .param("from", from).param("to", to).query(org.springframework.jdbc.core.RowCallbackHandler { rs ->
                        val row = ExportRules.transform(spec, mapper.readTree(rs.getString(1)), mapper) { pseudonymizer.hash(it) }
                        writer.write(mapper.writeValueAsString(row))
                        writer.write("\n")
                        rows++
                    })
            }
        }
        return ExportFileDto(spec.table, path.toString(), rows, digest.digest().joinToString("") { "%02x".format(it) })
    }

    /** `<export-dir>/<AAAA>-W<SS>/<runId>`. */
    private fun directory(runId: UUID): Path {
        val date = Instant.now(clock).atZone(ZoneId.of(props.timezone))
        val week = "%d-W%02d".format(date.get(IsoFields.WEEK_BASED_YEAR), date.get(IsoFields.WEEK_OF_WEEK_BASED_YEAR))
        return Paths.get(props.exportDir).resolve(week).resolve(runId.toString())
    }

    // ---------------------------------------------------------------- X2, X3

    private val sorts = listOf(SortSpec("-startedAt", "r.started_at", desc = true, sqlType = "timestamptz"), SortSpec("startedAt", "r.started_at", sqlType = "timestamptz"))

    fun list(filter: ExportFilter, request: PageRequest): Page<DataExportRunDto> {
        filter.status?.let { if (it !in setOf("RUNNING", "SUCCEEDED", "FAILED")) throw Problems.validation("status", "INVALID_VALUE", "Use RUNNING, SUCCEEDED ou FAILED.") }
        val where = StringBuilder("WHERE TRUE")
        val params = LinkedHashMap<String, Any?>()
        filter.status?.let { where.append(" AND r.status = :status"); params["status"] = it }
        filter.from?.let { where.append(" AND r.started_at >= :from"); params["from"] = it.sql() }
        filter.to?.let { where.append(" AND r.started_at <= :to"); params["to"] = it.sql() }
        val page = paginator.page(COLUMNS, "FROM data_export_run r $where", params, sorts, request, idExpr = "r.id") { rs, _ -> raw(rs) }
        val people = authors.byIds(page.items.mapNotNull { it.triggeredBy }, false)
        return Page(page.items.map { it.dto(it.triggeredBy?.let { u -> people[u] }) }, page.nextCursor, page.totalCount)
    }

    fun get(id: UUID): DataExportRunDto {
        val raw = jdbc.sql("SELECT $COLUMNS FROM data_export_run r WHERE r.id = :id").param("id", id).query { rs, _ -> raw(rs) }.optional()
            .orElseThrow { Problems.notFound("Exportação não encontrada.") }
        return raw.dto(authors.one(raw.triggeredBy, false))
    }

    private class Raw(
        val id: UUID, val trigger: String, val triggeredBy: UUID?, val status: String, val from: Long, val to: Long?, val startedAt: Instant,
        val finishedAt: Instant?, val rowCounts: JsonNode?, val files: JsonNode?, val error: String?,
    ) {
        fun dto(author: AuthorRef?) = DataExportRunDto(id, trigger, author, status, from, to, startedAt, finishedAt, rowCounts, files, error)
    }

    private fun raw(rs: java.sql.ResultSet) = Raw(
        rs.uuid("id"), rs.getString("trigger"), rs.uuidOrNull("triggered_by"), rs.getString("status"), rs.getLong("from_server_seq"), rs.longOrNull("to_server_seq"),
        rs.instant("started_at"), rs.instantOrNull("finished_at"), rs.getString("rc")?.let { mapper.readTree(it) }, rs.getString("fl")?.let { mapper.readTree(it) },
        rs.getString("error_message"),
    )

    private companion object {
        const val COLUMNS = "r.id, r.trigger, r.triggered_by, r.status, r.from_server_seq, r.to_server_seq, r.started_at, r.finished_at, " +
            "CAST(r.row_counts AS text) AS rc, CAST(r.files AS text) AS fl, r.error_message"
    }
}
