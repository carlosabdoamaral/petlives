package com.carlosamaral.petlives.catalog.application

import com.carlosamaral.petlives.catalog.adapter.persistence.CatalogRepository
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
import com.carlosamaral.petlives.shared.domain.Uuid7
import com.carlosamaral.petlives.shared.persistence.KeysetPaginator
import com.carlosamaral.petlives.shared.persistence.SortSpec
import com.carlosamaral.petlives.shared.persistence.instant
import com.carlosamaral.petlives.shared.persistence.instantOrNull
import com.carlosamaral.petlives.shared.persistence.uuid
import com.carlosamaral.petlives.shared.persistence.uuidOrNull
import com.carlosamaral.petlives.shared.security.ScopeService
import com.carlosamaral.petlives.shared.web.SourceDeviceResolver
import java.time.Instant
import java.util.UUID
import org.springframework.jdbc.core.simple.JdbcClient
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import tools.jackson.databind.JsonNode
import tools.jackson.databind.ObjectMapper
import tools.jackson.databind.node.ObjectNode

data class CatalogSuggestionDto(
    val id: UUID, val catalog: String, val targetId: UUID?, val payload: JsonNode, val justification: String, val status: String,
    val suggestedBy: AuthorRef?, val createdAt: Instant, val reviewedBy: AuthorRef?, val reviewedAt: Instant?, val reviewNote: String?,
)

/** K7, K8 e W4: o veterinário sugere; o administrador revisa e, ao aceitar, aplica o `payload` como K3 (criar) ou K4 (editar). */
@Service
class SuggestionService(
    private val jdbc: JdbcClient,
    private val paginator: KeysetPaginator,
    private val repo: CatalogRepository,
    private val catalogs: CatalogService,
    private val authors: AuthorRefs,
    private val audit: AuditWriter,
    private val scope: ScopeService,
    private val devices: SourceDeviceResolver,
    private val mapper: ObjectMapper,
) {
    private val columns = "a.id, a.catalog, a.target_id, CAST(a.payload AS text) AS payload, a.justification, a.status, a.created_by, a.created_at, a.reviewed_by, a.reviewed_at, a.review_note"
    private val sorts = listOf(SortSpec("-createdAt", "a.created_at", desc = true, sqlType = "timestamptz"))

    private class Row(
        val id: UUID, val descriptor: CatalogDescriptor, val targetId: UUID?, val payload: JsonNode, val justification: String, val status: String,
        val createdBy: UUID?, val createdAt: Instant, val reviewedBy: UUID?, val reviewedAt: Instant?, val reviewNote: String?,
    )

    private fun row(rs: java.sql.ResultSet) = Row(
        rs.uuid("id"), CatalogDescriptors.lookup(rs.getString("catalog"))!!, rs.uuidOrNull("target_id"), mapper.readTree(rs.getString("payload")),
        rs.getString("justification"), rs.getString("status"), rs.uuidOrNull("created_by"), rs.instant("created_at"), rs.uuidOrNull("reviewed_by"),
        rs.instantOrNull("reviewed_at"), rs.getString("review_note"),
    )

    private fun dtos(rows: List<Row>): List<CatalogSuggestionDto> {
        val people = authors.byIds(rows.flatMap { listOfNotNull(it.createdBy, it.reviewedBy) }, redactTutors = false)
        return rows.map {
            CatalogSuggestionDto(
                it.id, it.descriptor.slug, it.targetId, it.payload, it.justification, it.status, it.createdBy?.let { u -> people[u] }, it.createdAt,
                it.reviewedBy?.let { u -> people[u] }, it.reviewedAt, it.reviewNote,
            )
        }
    }

    // ---------------------------------------------------------------- K7

    fun list(status: String?, catalog: String?, request: PageRequest): Page<CatalogSuggestionDto> {
        val wanted = (status ?: "PENDING").uppercase()
        if (wanted !in setOf("PENDING", "ACCEPTED", "REJECTED")) throw Problems.validation("status", "INVALID_VALUE", "Use PENDING, ACCEPTED ou REJECTED.")
        val params = LinkedHashMap<String, Any?>(mapOf("status" to wanted))
        var where = "WHERE a.deleted_at IS NULL AND a.status = :status"
        if (catalog != null) {
            val d = CatalogDescriptors.lookup(catalog) ?: throw Problems.validation("catalog", "INVALID_VALUE", "Catálogo desconhecido.")
            where += " AND a.catalog = :catalog"; params["catalog"] = d.suggestionCode
        }
        val page = paginator.page(columns, "FROM catalog_suggestion a $where", params, sorts, request) { rs, _ -> row(rs) }
        return Page(dtos(page.items), page.nextCursor, page.totalCount)
    }

    private fun find(id: UUID, forUpdate: Boolean = false): Row? =
        jdbc.sql("SELECT $columns FROM catalog_suggestion a WHERE a.id = :id AND a.deleted_at IS NULL" + if (forUpdate) " FOR UPDATE" else "")
            .param("id", id).query { rs, _ -> row(rs) }.optional().orElse(null)

    // ---------------------------------------------------------------- W4

    @Transactional
    fun create(body: JsonNode): CatalogSuggestionDto {
        val errors = FieldErrors()
        if (!body.isObject) errors.add("body", "INVALID_FORMAT", "O corpo deve ser um objeto JSON.")
        else body.propertyNames().filter { it !in setOf("catalog", "targetId", "payload", "justification") }.forEach { errors.add(it, "UNKNOWN_FIELD", "Campo desconhecido.") }
        val d = body.get("catalog")?.takeIf { it.isString }?.stringValue()?.let { CatalogDescriptors.lookup(it) }
        if (d == null) errors.add("catalog", "INVALID_VALUE", "Catálogo inválido.")
        var targetId: UUID? = null
        body.get("targetId")?.takeIf { !it.isNull }?.let {
            try { targetId = UUID.fromString(it.stringValue()) } catch (e: Exception) { errors.add("targetId", "INVALID_FORMAT", "Identificador (UUID) inválido.") }
        }
        val payload = body.get("payload")
        if (payload == null || !payload.isObject) errors.add("payload", "INVALID_FORMAT", "O payload deve ser um objeto JSON.")
        val justification = body.get("justification")?.takeIf { it.isString }?.stringValue()?.trim()
        if (justification.isNullOrEmpty()) errors.add("justification", "REQUIRED", "Informe a justificativa.")
        else if (justification.length > 1000) errors.add("justification", "INVALID_FORMAT", "Máximo de 1000 caracteres.")
        errors.throwIfAny()
        if (targetId != null && !repo.exists(d!!.table, targetId)) throw Problems.validation("targetId", "NOT_FOUND", "Registro do catálogo não encontrado.")

        val actor = scope.current()
        val id = Uuid7.generate()
        jdbc.sql(
            "INSERT INTO catalog_suggestion (id, created_by, updated_by, source_device, catalog, target_id, payload, justification, status) " +
                "VALUES (:id, :by, :by, :d, :c, :t, CAST(:p AS jsonb), :j, 'PENDING')",
        ).param("id", id).param("by", actor.id).param("d", devices.resolve(actor.profile).name).param("c", d!!.suggestionCode).param("t", targetId)
            .param("p", mapper.writeValueAsString(payload)).param("j", justification).update()
        audit.record(AuditAction.CREATE, "catalog_suggestion", id, metadata = mapOf("catalog" to d.suggestionCode, "targetId" to targetId))
        return dtos(listOf(find(id)!!)).single()
    }

    // ---------------------------------------------------------------- K8

    @Transactional
    fun review(id: UUID, body: JsonNode): CatalogSuggestionDto {
        val errors = FieldErrors()
        if (!body.isObject) errors.add("body", "INVALID_FORMAT", "O corpo deve ser um objeto JSON.")
        else body.propertyNames().filter { it != "decision" && it != "reviewNote" }.forEach { errors.add(it, "UNKNOWN_FIELD", "Campo desconhecido.") }
        val decision = body.get("decision")?.takeIf { it.isString }?.stringValue()
        if (decision != "ACCEPT" && decision != "REJECT") errors.add("decision", "INVALID_VALUE", "Use ACCEPT ou REJECT.")
        val note = body.get("reviewNote")?.takeIf { it.isString }?.stringValue()?.trim()?.ifEmpty { null }
        if (decision == "REJECT" && note == null) errors.add("reviewNote", "REQUIRED", "Informe o motivo da rejeição.")
        if (note != null && note.length > 1000) errors.add("reviewNote", "INVALID_FORMAT", "Máximo de 1000 caracteres.")
        errors.throwIfAny()

        val current = find(id, forUpdate = true) ?: throw Problems.notFound("Sugestão não encontrada.")
        if (current.status != "PENDING") throw ProblemException(ProblemType.SUGGESTION_ALREADY_REVIEWED, "Esta sugestão já foi revisada.")

        if (decision == "ACCEPT") {
            val payload = current.payload.deepCopy() as ObjectNode
            if (current.targetId == null) catalogs.create(current.descriptor, payload)
            else {
                val target = repo.find(current.descriptor, current.targetId) ?: throw Problems.validation("targetId", "NOT_FOUND", "O registro alvo não existe mais.")
                payload.put("baseVersion", target.version)
                catalogs.patch(current.descriptor, current.targetId, payload)
            }
        }
        val actor = scope.current()
        jdbc.sql("UPDATE catalog_suggestion SET status = :s, reviewed_by = :by, reviewed_at = now(), review_note = :n, updated_by = :by, source_device = :d WHERE id = :id")
            .param("s", if (decision == "ACCEPT") "ACCEPTED" else "REJECTED").param("by", actor.id).param("n", note)
            .param("d", devices.resolve(actor.profile).name).param("id", id).update()
        audit.record(AuditAction.UPDATE, "catalog_suggestion", id, metadata = mapOf("decision" to decision, "catalog" to current.descriptor.suggestionCode))
        return dtos(listOf(find(id)!!)).single()
    }
}
