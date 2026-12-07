package com.carlosamaral.petlives.sync.application

import com.carlosamaral.petlives.shared.audit.AuditAction
import com.carlosamaral.petlives.shared.audit.AuditWriter
import com.carlosamaral.petlives.shared.audit.AuthorRefs
import com.carlosamaral.petlives.shared.domain.AuthorRef
import com.carlosamaral.petlives.shared.domain.FieldErrors
import com.carlosamaral.petlives.shared.domain.Page
import com.carlosamaral.petlives.shared.domain.PageRequest
import com.carlosamaral.petlives.shared.domain.ProblemException
import com.carlosamaral.petlives.shared.domain.ProblemType
import com.carlosamaral.petlives.shared.domain.Problems
import com.carlosamaral.petlives.shared.integration.DivergentCorrectionResolver
import com.carlosamaral.petlives.shared.integration.OpenConflictQuery
import com.carlosamaral.petlives.shared.integration.OpenFieldConflict
import com.carlosamaral.petlives.shared.integration.SyncChangeRow
import com.carlosamaral.petlives.shared.integration.SyncOp
import com.carlosamaral.petlives.shared.integration.SyncPullSource
import com.carlosamaral.petlives.shared.persistence.CadastroRow
import com.carlosamaral.petlives.shared.persistence.instantOrNull
import com.carlosamaral.petlives.shared.persistence.uuid
import com.carlosamaral.petlives.shared.persistence.uuidOrNull
import com.carlosamaral.petlives.shared.security.CurrentUser
import com.carlosamaral.petlives.shared.security.ScopeService
import com.carlosamaral.petlives.shared.web.SourceDeviceResolver
import com.carlosamaral.petlives.sync.adapter.persistence.ConflictFilter
import com.carlosamaral.petlives.sync.adapter.persistence.ConflictRow
import com.carlosamaral.petlives.sync.adapter.persistence.SyncConflictRepository
import com.carlosamaral.petlives.sync.domain.FieldLabels
import com.carlosamaral.petlives.sync.domain.SyncEntities
import com.carlosamaral.petlives.sync.domain.toJson
import java.time.Instant
import java.util.UUID
import org.springframework.jdbc.core.simple.JdbcClient
import org.springframework.stereotype.Component
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import tools.jackson.databind.JsonNode
import tools.jackson.databind.ObjectMapper

data class CompetingVersionDto(val id: UUID, val data: Any?, val author: AuthorRef?, val recordedAt: Instant?, val correctionReason: String?)

/** `SyncConflictDto` (contratos §8.3). */
data class SyncConflictDto(
    val id: UUID, val kind: String, val entity: String, val entityId: UUID, val entityLabel: String,
    val field: String?, val fieldLabel: String?,
    val serverValue: Any?, val clientValue: Any?, val currentValue: Any?,
    val competingVersions: List<CompetingVersionDto>?,
    val clientAuthor: AuthorRef, val serverAuthor: AuthorRef?, val detectedAt: Instant, val sourceDevice: String,
    val state: String, val resolution: String?, val resolvedValue: Any?, val resolvedBy: AuthorRef?, val resolvedAt: Instant?,
)

/**
 * Escrita de um cadastro na resolução de conflitos (S3). Implementada pelo dono do cadastro (aqui, as entidades do registry):
 * usa o PATCH normal da entidade, com a mesma validação, e nunca a edita por SQL.
 */
interface ConflictEntityWriter {
    val entity: String

    /** Linha atual (inclusive excluída), ou nulo. */
    fun load(id: UUID): CadastroRow?

    /** Rótulo para a lista de conflitos ("Pipoca"), sem dado pessoal quando o registro é de pessoa. */
    fun label(id: UUID): String?

    /** PATCH normal com `baseVersion` atual: nova versão, `field_versions` e auditoria da entidade. */
    fun applyFields(id: UUID, fields: Map<String, JsonNode>)

    /** `deleted_at = NULL` (EDIT_AFTER_DELETE → USE_CLIENT). */
    fun restore(id: UUID)
}

@Service
class SyncConflictService(
    private val repo: SyncConflictRepository,
    private val authors: AuthorRefs,
    private val jdbc: JdbcClient,
    private val mapper: ObjectMapper,
    private val scope: ScopeService,
    private val audit: AuditWriter,
    private val devices: SourceDeviceResolver,
    private val writerBeans: List<ConflictEntityWriter>,
    private val resolverBeans: List<DivergentCorrectionResolver>,
) : OpenConflictQuery {

    private val writers get() = writerBeans.associateBy { it.entity }

    // ---------------------------------------------------------------- S1, S2

    fun list(filter: ConflictFilter, request: PageRequest): Page<SyncConflictDto> {
        val page = repo.page(filter, scope.current(), request)
        return Page(toDtos(page.items), page.nextCursor, page.totalCount)
    }

    fun get(id: UUID): SyncConflictDto =
        toDtos(listOf(repo.find(id, repo.visibility(scope.current())) ?: throw Problems.notFound("Conflito não encontrado."))).single()

    fun toDtos(rows: List<ConflictRow>): List<SyncConflictDto> {
        if (rows.isEmpty()) return emptyList()
        val people = authors.byIds(rows.flatMap { listOfNotNull(it.clientUserId, it.serverUserId, it.resolvedBy) }, false)
        return rows.map { c ->
            val writer = writers[c.entity]
            val current: Any? = if (c.kind == "FIELD" && c.field != null) writer?.load(c.entityId)?.values?.get(c.field)?.let { mapper.valueToTree<JsonNode>(it) } else null
            SyncConflictDto(
                c.id, c.kind, c.entity, c.entityId, label(c, writer), c.field, FieldLabels.of(c.field),
                c.serverValue, c.clientValue, current, if (c.kind == "DIVERGENT_CORRECTION") competing(c) else null,
                people[c.clientUserId] ?: AuthorRef(c.clientUserId, null, null), c.serverUserId?.let { people[it] }, c.detectedAt, c.sourceDevice,
                c.state, c.resolution, c.resolvedValue, c.resolvedBy?.let { people[it] }, c.resolvedAt,
            )
        }
    }

    private fun label(c: ConflictRow, writer: ConflictEntityWriter?): String {
        val name = writer?.label(c.entityId)
        return if (name != null) "$name (${c.entity})" else c.entity
    }

    private fun competing(c: ConflictRow): List<CompetingVersionDto> {
        val table = SyncEntities.tables[c.entity]?.takeIf { it in SyncEntities.clinical }
        val exists = table != null && jdbc.sql("SELECT to_regclass(:t) IS NOT NULL").param("t", table).query(Boolean::class.java).single()
        if (!exists || c.competing.isEmpty()) return c.competing.map { CompetingVersionDto(it, null, null, null, null) }
        class Raw(val id: UUID, val data: JsonNode, val by: UUID?, val at: Instant?, val reason: String?)
        val raws = jdbc.sql("SELECT t.id, CAST(to_jsonb(t) AS text) AS data, t.created_by, t.recorded_at, t.correction_reason FROM $table t WHERE t.id IN (:ids)")
            .param("ids", c.competing).query { rs, _ ->
                Raw(rs.uuid("id"), mapper.readTree(rs.getString("data")), rs.uuidOrNull("created_by"), rs.instantOrNull("recorded_at"), rs.getString("correction_reason"))
            }.list().associateBy { it.id }
        val people = authors.byIds(raws.values.mapNotNull { it.by }, false)
        return c.competing.map { id -> raws[id]?.let { CompetingVersionDto(id, it.data, it.by?.let { b -> people[b] }, it.at, it.reason) } ?: CompetingVersionDto(id, null, null, null, null) }
    }

    // ---------------------------------------------------------------- S3

    @Transactional
    fun resolve(id: UUID, body: JsonNode): SyncConflictDto {
        val actor = scope.current()
        val errors = FieldErrors()
        if (!body.isObject) errors.add("body", "INVALID_FORMAT", "O corpo deve ser um objeto JSON.")
        else body.propertyNames().filter { it !in setOf("resolution", "customValue", "chosenVersionId") }.forEach { errors.add(it, "UNKNOWN_FIELD", "Campo desconhecido.") }
        val resolution = body.get("resolution")?.takeIf { it.isString }?.stringValue()
        if (resolution !in setOf("KEEP_SERVER", "USE_CLIENT", "CUSTOM", "CHOOSE_VERSION")) errors.add("resolution", "INVALID_VALUE", "Use KEEP_SERVER, USE_CLIENT, CUSTOM ou CHOOSE_VERSION.")
        errors.throwIfAny()

        val c = repo.find(id, repo.visibility(actor), forUpdate = true) ?: throw Problems.notFound("Conflito não encontrado.")
        if (c.state != "OPEN") throw ProblemException(ProblemType.CONFLICT_ALREADY_RESOLVED, "Este conflito já foi resolvido.")

        val allowed = when (c.kind) {
            "FIELD" -> setOf("KEEP_SERVER", "USE_CLIENT", "CUSTOM")
            "EDIT_AFTER_DELETE" -> setOf("KEEP_SERVER", "USE_CLIENT")
            else -> setOf("CHOOSE_VERSION")
        }
        if (resolution !in allowed) throw Problems.validation("resolution", "INVALID_VALUE", "Resolução inválida para este tipo de conflito. Aceitas: ${allowed.joinToString(", ")}.")

        val resolved: JsonNode? = when (c.kind) {
            "FIELD" -> resolveField(c, resolution!!, body)
            "EDIT_AFTER_DELETE" -> resolveEditAfterDelete(c, resolution!!)
            else -> resolveDivergent(c, body)
        }
        val device = devices.resolve(actor.profile)
        if (!repo.markResolved(c.id, resolution!!, resolved, actor.id, device)) {
            throw ProblemException(ProblemType.CONFLICT_ALREADY_RESOLVED, "Este conflito já foi resolvido.")
        }
        audit.record(
            AuditAction.CONFLICT_RESOLVE, "sync_conflict", c.id, addressId = c.addressId,
            metadata = mapOf("resolution" to resolution, "conflictKind" to c.kind, "entity" to c.entity, "entityId" to c.entityId, "field" to c.field),
        )
        return get(id)
    }

    private fun writerFor(c: ConflictRow): ConflictEntityWriter =
        writers[c.entity] ?: throw Problems.validation("resolution", "NOT_SUPPORTED", "Não há resolução automática para a entidade ${c.entity}.")

    private fun resolveField(c: ConflictRow, resolution: String, body: JsonNode): JsonNode? {
        val writer = writerFor(c)
        val field = c.field!!
        return when (resolution) {
            "KEEP_SERVER" -> mapper.toJson(writer.load(c.entityId)?.values?.get(field))
            "USE_CLIENT" -> (c.clientValue ?: mapper.nullNode()).also { writer.applyFields(c.entityId, mapOf(field to it)) }
            else -> {
                if (!body.has("customValue")) throw Problems.validation("customValue", "REQUIRED", "Informe o valor final (customValue).")
                body.get("customValue").also { writer.applyFields(c.entityId, mapOf(field to it)) }
            }
        }
    }

    private fun resolveEditAfterDelete(c: ConflictRow, resolution: String): JsonNode? {
        if (resolution == "KEEP_SERVER") return mapper.createObjectNode().put("deleted", true)
        val writer = writerFor(c)
        writer.restore(c.entityId)
        val fields = LinkedHashMap<String, JsonNode>()
        c.clientValue?.takeIf { it.isObject }?.properties()?.forEach { fields[it.key] = it.value }
        if (fields.isNotEmpty()) writer.applyFields(c.entityId, fields)
        return c.clientValue
    }

    private fun resolveDivergent(c: ConflictRow, body: JsonNode): JsonNode {
        val chosen = body.get("chosenVersionId")?.takeIf { it.isString }?.stringValue()?.let { runCatching { UUID.fromString(it) }.getOrNull() }
            ?: throw Problems.validation("chosenVersionId", "REQUIRED", "Informe a versão escolhida (chosenVersionId).")
        if (chosen !in c.competing) throw Problems.validation("chosenVersionId", "INVALID_VALUE", "A versão escolhida não está entre as concorrentes.")
        val resolver = resolverBeans.firstOrNull { it.entity == c.entity }
            ?: throw Problems.validation("resolution", "NOT_SUPPORTED", "Não há resolução de correções para a entidade ${c.entity}.")
        resolver.chooseVersion(c.id, chosen, c.competing)
        return mapper.valueToTree(chosen.toString())
    }

    // ---------------------------------------------------------------- OpenConflictQuery (identity, registry)

    override fun openCount(user: CurrentUser): Int = repo.openCount(user)
    override fun openFieldConflicts(user: CurrentUser, entity: String, entityId: UUID): List<OpenFieldConflict> = repo.openFieldConflicts(user, entity, entityId)
}

/** Y3: conflitos do veterinário (`sync_conflict`) no pull. ADMIN não usa o app. */
@Component
class SyncConflictPullSource(private val repo: SyncConflictRepository, private val service: SyncConflictService, private val scope: ScopeService) : SyncPullSource {
    override val entity = "sync_conflict"
    override fun changesSince(cursor: Long, limit: Int): List<SyncChangeRow> {
        val rows = repo.changesSince(scope.current(), cursor, limit)
        val dtos = service.toDtos(rows).associateBy { it.id }
        return rows.map { SyncChangeRow(entity, it.id, SyncOp.UPSERT, it.serverSeq, it.version, dtos[it.id]) }
    }
}
