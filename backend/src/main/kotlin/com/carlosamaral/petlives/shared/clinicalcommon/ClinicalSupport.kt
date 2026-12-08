package com.carlosamaral.petlives.shared.clinicalcommon

import com.carlosamaral.petlives.shared.audit.AuthorRefs
import com.carlosamaral.petlives.shared.config.PetlivesProperties
import com.carlosamaral.petlives.shared.domain.AuthorRef
import com.carlosamaral.petlives.shared.domain.Authorship
import com.carlosamaral.petlives.shared.domain.FieldError
import com.carlosamaral.petlives.shared.domain.ProblemException
import com.carlosamaral.petlives.shared.domain.ProblemType
import com.carlosamaral.petlives.shared.domain.Problems
import com.carlosamaral.petlives.shared.domain.Profile
import com.carlosamaral.petlives.shared.domain.SourceDevice
import com.carlosamaral.petlives.shared.integration.DivergentCorrectionResolver
import com.carlosamaral.petlives.shared.integration.SyncConflictRecorder
import com.carlosamaral.petlives.shared.persistence.instant
import com.carlosamaral.petlives.shared.persistence.uuid
import com.carlosamaral.petlives.shared.persistence.uuidOrNull
import com.carlosamaral.petlives.shared.security.CurrentUser
import com.carlosamaral.petlives.shared.security.ScopeService
import com.carlosamaral.petlives.shared.web.SourceDeviceResolver
import java.math.BigDecimal
import java.sql.ResultSet
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import java.util.UUID
import org.springframework.beans.factory.ObjectProvider
import tools.jackson.databind.JsonNode
import org.springframework.jdbc.core.simple.JdbcClient
import org.springframework.stereotype.Component

/*
 * Peças comuns às escritas clínicas de health, reproduction, nutrition e environment (contratos §7, ADR-015/016).
 * Fica fora dos módulos de propósito: nenhum módulo importa classes de outro.
 */

enum class WriteOutcome { CREATED, EXISTING_SAME }

data class Written<T>(val dto: T, val outcome: WriteOutcome, val alerts: List<Any> = emptyList())

/**
 * Contexto de uma escrita. Web: `id` repetido com conteúdo diferente = 409 `id-already-used`.
 * Sync (contratos §9.2): 422 `immutable-record`; `recordedOffline` e `syncOperationId` vêm da operação.
 */
data class WriteCtx(
    val recordedOffline: Boolean = false,
    val idConflict: ProblemType = ProblemType.ID_ALREADY_USED,
    val syncOperationId: UUID? = null,
    val sync: Boolean = false,
) {
    companion object {
        val WEB = WriteCtx()
        fun sync(operationId: UUID, offline: Boolean) = WriteCtx(offline, ProblemType.IMMUTABLE_RECORD, operationId, true)
    }
}

/** `AnimalRef` do contrato (§2.1), local ao pacote para os módulos não se importarem. */
data class ClinicalAnimalRef(val id: UUID, val name: String, val speciesCode: String, val speciesName: String)

data class ClinicalMeta(
    val createdBy: UUID?, val eventAt: Instant, val recordedAt: Instant, val createdAt: Instant,
    val sourceDevice: String, val recordedOffline: Boolean,
)

/** Colunas `created_by, event_at, recorded_at, created_at, source_device, recorded_offline` do registro clínico. */
fun ResultSet.clinicalMeta() = ClinicalMeta(
    uuidOrNull("created_by"), instant("event_at"), instant("recorded_at"), instant("created_at"),
    getString("source_device"), getBoolean("recorded_offline"),
)

/** Perfis, relógio, fuso e origem da escrita. */
@Component
class ClinicalGuard(
    private val scope: ScopeService,
    private val props: PetlivesProperties,
    private val clock: Clock,
    private val devices: SourceDeviceResolver,
) {
    val zone: ZoneId get() = ZoneId.of(props.timezone)
    fun now(): Instant = clock.instant().truncatedTo(ChronoUnit.MICROS)
    fun today(): LocalDate = LocalDate.now(clock.withZone(zone))
    fun localDate(instant: Instant): LocalDate = instant.atZone(zone).toLocalDate()

    /** Criação clínica: só VET. ADMIN recebe o problema específico (ADR-016). */
    fun creator(): CurrentUser {
        val user = scope.current()
        return when (user.profile) {
            Profile.VET -> user
            Profile.ADMIN -> throw ProblemException(ProblemType.ADMIN_CANNOT_RECORD_CLINICAL, "O administrador não registra dado clínico; ele pode corrigir registros.")
            else -> throw Problems.forbidden()
        }
    }

    /** Correção: VET (autor ou outro) e ADMIN. */
    fun corrector(): CurrentUser {
        val user = scope.current()
        if (user.profile != Profile.VET && user.profile != Profile.ADMIN) throw Problems.forbidden()
        return user
    }

    /** `eventAt` ≤ agora + 5 min (contratos §7). */
    fun checkEventAt(eventAt: Instant, field: String = "eventAt") {
        if (eventAt.isAfter(now().plus(5, ChronoUnit.MINUTES))) {
            throw ProblemException(
                ProblemType.EVENT_IN_FUTURE, "A data do evento está no futuro.",
                listOf(FieldError(field, "EVENT_IN_FUTURE", "A data e hora do evento não pode estar no futuro.", eventAt.toString())),
            )
        }
    }

    fun recordedAt(requested: Instant?): Instant = (requested ?: now()).truncatedTo(ChronoUnit.MICROS)

    fun sourceDevice(user: CurrentUser): SourceDevice = devices.resolve(user.profile)
}

/** Monta `Authorship` (§2.1) com autores em lote; observador não vê identidade de autor TUTOR (§2.2). */
@Component
class AuthorshipFactory(private val authors: AuthorRefs, private val scope: ScopeService) {
    fun authors(ids: Collection<UUID?>): Map<UUID, AuthorRef> = authors.byIds(ids.filterNotNull(), scope.isObserver())

    fun author(id: UUID?, map: Map<UUID, AuthorRef>): AuthorRef = id?.let { map[it] } ?: AuthorRef(null, null, null)

    fun authorship(meta: ClinicalMeta, map: Map<UUID, AuthorRef>): Authorship = Authorship(
        author(meta.createdBy, map), meta.eventAt, meta.recordedAt, meta.createdAt,
        SourceDevice.valueOf(meta.sourceDevice), meta.recordedOffline,
    )
}

/** Leituras auxiliares sem filtro de escopo (o chamador já validou o acesso). */
@Component
class ClinicalLookups(private val jdbc: JdbcClient) {
    fun animalRefs(ids: Collection<UUID>): Map<UUID, ClinicalAnimalRef> =
        if (ids.isEmpty()) emptyMap()
        else jdbc.sql("SELECT a.id, a.name, sp.code, sp.name AS sp_name FROM animal a JOIN species sp ON sp.id = a.species_id WHERE a.id IN (:ids)")
            .param("ids", ids.toSet()).query { rs, _ -> ClinicalAnimalRef(rs.uuid("id"), rs.getString("name"), rs.getString("code"), rs.getString("sp_name")) }
            .list().associateBy { it.id }

    fun encounterTableExists(): Boolean =
        jdbc.sql("SELECT to_regclass('encounter') IS NOT NULL").query(Boolean::class.java).single()

    /** `encounterId` precisa existir e ser do mesmo animal (a tabela é do módulo clinical). */
    fun encounterBelongsToAnimal(encounterId: UUID, animalId: UUID): Boolean =
        encounterTableExists() && jdbc.sql("SELECT EXISTS (SELECT 1 FROM encounter WHERE id = :e AND animal_id = :a)")
            .param("e", encounterId).param("a", animalId).query(Boolean::class.java).single()

    fun rowVersion(table: String, id: UUID): Long =
        jdbc.sql("SELECT version FROM $table WHERE id = :id").param("id", id).query(Long::class.java).single()
}

object ClinicalSql {
    /** Versão vigente de uma cadeia: não preterida e sem correção posterior não preterida (ADR-015). */
    fun current(alias: String, table: String, child: String = "c_"): String =
        "$alias.rejected_by_conflict_id IS NULL AND NOT EXISTS (SELECT 1 FROM $table $child WHERE $child.previous_version_id = $alias.id AND $child.rejected_by_conflict_id IS NULL)"

    /** ADR-012: só transações já encerradas entram no pull. */
    const val PULL_SAFE = "server_txid < pg_snapshot_xmin(pg_current_snapshot())"
}

/** Comparação de conteúdo para idempotência por `id` (contratos §1.1) e correções divergentes. */
@Component
class ContentCompare(private val jdbc: JdbcClient) {

    /** `null` se não existe linha com o id; `true` se as colunas informadas têm os mesmos valores. */
    fun existingMatches(table: String, id: UUID, values: Map<String, Any?>): Boolean? {
        val cols = values.keys.toList()
        val row = jdbc.sql("SELECT ${cols.joinToString()} FROM $table WHERE id = :id").param("id", id)
            .query { rs, _ -> cols.associateWith { rs.getObject(it) } }.optional().orElse(null) ?: return null
        return cols.all { same(values[it], row[it]) }
    }

    companion object {
        fun same(a: Any?, b: Any?): Boolean {
            val x = normalize(a)
            val y = normalize(b)
            if (x == null || y == null) return x == null && y == null
            if (x is BigDecimal && y is BigDecimal) return x.compareTo(y) == 0
            return x == y
        }

        private fun normalize(v: Any?): Any? = when (v) {
            null -> null
            is java.sql.Timestamp -> v.toInstant().truncatedTo(ChronoUnit.MICROS)
            is java.time.OffsetDateTime -> v.toInstant().truncatedTo(ChronoUnit.MICROS)
            is Instant -> v.truncatedTo(ChronoUnit.MICROS)
            is java.sql.Date -> v.toLocalDate()
            is Int -> BigDecimal(v)
            is Long -> BigDecimal(v)
            is Number -> BigDecimal(v.toString())
            else -> v
        }
    }
}

/** Correções (contratos §7): versão preterida, correção divergente e chamada ao `SyncConflictRecorder`. */
@Component
class CorrectionSupport(private val jdbc: JdbcClient, private val recorder: ObjectProvider<SyncConflictRecorder>) {

    /** Correções vigentes (não preteridas) já existentes para a versão-base. */
    fun liveChildren(table: String, baseId: UUID): List<UUID> =
        jdbc.sql("SELECT id FROM $table WHERE previous_version_id = :b AND rejected_by_conflict_id IS NULL ORDER BY created_at, id")
            .param("b", baseId).query { rs, _ -> rs.uuid("id") }.list()

    fun requireNotRejected(rejectedByConflictId: UUID?) {
        if (rejectedByConflictId != null) throw ProblemException(ProblemType.VERSION_REJECTED, "Esta versão foi preterida na resolução de um conflito e não pode ser corrigida.")
    }

    /** Marca as correções concorrentes e registra o conflito. A nova correção já deve ter sido gravada com `divergent_correction = true`. */
    fun flagDivergence(
        entity: String, table: String, baseId: UUID, competing: List<UUID>, newId: UUID, addressId: UUID,
        clientUserId: UUID, syncOperationId: UUID?,
    ) {
        if (competing.isEmpty()) return
        jdbc.sql("UPDATE $table SET divergent_correction = true WHERE id IN (:ids) AND divergent_correction = false").param("ids", competing).update()
        val serverUser = jdbc.sql("SELECT created_by FROM $table WHERE id = :id").param("id", competing.first()).query(UUID::class.java).optional().orElse(null)
        recorder.ifAvailable?.recordDivergentCorrection(entity, baseId, competing + newId, addressId, clientUserId, serverUser, syncOperationId)
    }
}

/** Resolução de correção divergente (S3 `CHOOSE_VERSION`): preteri as versões não escolhidas, nunca apaga. */
abstract class TableDivergentResolver(override val entity: String, private val table: String, private val jdbc: JdbcClient) : DivergentCorrectionResolver {
    override fun chooseVersion(conflictId: UUID, chosenVersionId: UUID, competingRecordIds: List<UUID>) {
        val others = competingRecordIds.filter { it != chosenVersionId }
        if (others.isNotEmpty()) {
            jdbc.sql("UPDATE $table SET rejected_by_conflict_id = :c WHERE id IN (:ids)").param("c", conflictId).param("ids", others).update()
        }
        jdbc.sql("UPDATE $table SET divergent_correction = false WHERE id = :id").param("id", chosenVersionId).update()
    }
}

/** Preparação do `payload` de uma operação de push (contratos §9.2) para o mesmo caminho de escrita da web. */
object SyncPayload {
    /** Cópia do payload com `id`, `eventAt` e `recordedAt` da operação quando o payload não os traz. */
    fun prepare(command: com.carlosamaral.petlives.shared.integration.SyncOperationCommand): tools.jackson.databind.node.ObjectNode {
        val payload = command.payload
        if (!payload.isObject) throw Problems.validation("payload", "INVALID_FORMAT", "O payload deve ser um objeto.")
        val copy = (payload as tools.jackson.databind.node.ObjectNode).deepCopy()
        copy.put("id", command.id.toString())
        if (!copy.has("eventAt") && command.eventAt != null) copy.put("eventAt", command.eventAt.toString())
        if (!copy.has("recordedAt")) copy.put("recordedAt", command.recordedAt.toString())
        return copy
    }

    /** `payload.previousVersionId`: presente = correção. */
    fun previousVersionId(body: JsonNode): UUID? {
        val errors = com.carlosamaral.petlives.shared.domain.FieldErrors()
        val id = JsonIn(body, errors).uuid("previousVersionId")
        errors.throwIfAny()
        return id
    }

    /** Resultado do push a partir do resultado da escrita (id existente com o mesmo conteúdo = DUPLICATE). */
    fun result(outcome: WriteOutcome, version: Long, alerts: List<Any> = emptyList()) =
        com.carlosamaral.petlives.shared.integration.SyncApplyResult(
            if (outcome == WriteOutcome.CREATED) com.carlosamaral.petlives.shared.integration.SyncStatus.APPLIED else com.carlosamaral.petlives.shared.integration.SyncStatus.DUPLICATE,
            version, alerts = alerts,
        )

    fun rejectDelete(): Nothing = throw ProblemException(ProblemType.IMMUTABLE_RECORD, "Registros clínicos são imutáveis e não podem ser excluídos.")
}

/** Parâmetro de data `AAAA-MM-DD` de uma listagem; 400 `validation-error` se malformado. */
fun parseDateParam(name: String, raw: String?): LocalDate? {
    if (raw.isNullOrBlank()) return null
    return try { LocalDate.parse(raw.trim()) } catch (e: java.time.format.DateTimeParseException) {
        throw Problems.validation(name, "INVALID_FORMAT", "Use o formato AAAA-MM-DD.")
    }
}

/** Corpo da correção: `correctionReason` 5..500 (contratos §7). */
fun JsonIn.correctionReason(): String? = str("correctionReason", required = true, min = 5, max = 500)
