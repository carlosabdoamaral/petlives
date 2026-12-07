package com.carlosamaral.petlives.shared.audit

import com.carlosamaral.petlives.shared.domain.AuthorRef
import com.carlosamaral.petlives.shared.domain.Page
import com.carlosamaral.petlives.shared.domain.PageRequest
import com.carlosamaral.petlives.shared.domain.Profile
import com.carlosamaral.petlives.shared.persistence.KeysetPaginator
import com.carlosamaral.petlives.shared.persistence.SortSpec
import com.carlosamaral.petlives.shared.persistence.instant
import com.carlosamaral.petlives.shared.persistence.uuidOrNull
import java.time.Instant
import java.util.UUID
import org.springframework.stereotype.Component
import tools.jackson.databind.JsonNode
import tools.jackson.databind.ObjectMapper

/** `AuditLogEntryDto` (contratos §5.5). Valores de PII nunca aparecem: `changes` já é gravado mascarado. */
data class AuditLogEntryDto(
    val id: Long,
    val occurredAt: Instant,
    val actor: AuthorRef?,
    val sourceDevice: String,
    val correlationId: String?,
    val action: String,
    val entity: String?,
    val entityId: UUID?,
    val addressId: UUID?,
    val changes: JsonNode?,
    val metadata: JsonNode?,
)

/** Leitura paginada de `audit_log` (histórico de cadastros N11 e, no futuro, auditoria L1). */
@Component
class AuditReader(private val paginator: KeysetPaginator, private val mapper: ObjectMapper) {

    fun history(entity: String, entityId: UUID, request: PageRequest): Page<AuditLogEntryDto> =
        paginator.page(
            select = """
                a.id, a.occurred_at, a.actor_user_id, a.actor_profile, u.name AS actor_name, a.source_device, a.correlation_id,
                a.action, a.entity, a.entity_id, a.address_id, CAST(a.changes AS text) AS changes_json, CAST(a.metadata AS text) AS metadata_json
            """.trimIndent(),
            from = "FROM audit_log a LEFT JOIN app_user u ON u.id = a.actor_user_id WHERE a.entity = :entity AND a.entity_id = :entityId",
            params = mapOf("entity" to entity, "entityId" to entityId),
            sorts = listOf(
                SortSpec("-occurredAt", "a.occurred_at", desc = true, sqlType = "timestamptz"),
            ),
            request = request.copy(sort = null),
            idExpr = "a.id",
            idType = "bigint",
            mapper = { rs, _ ->
                val profile = rs.getString("actor_profile")?.let { Profile.valueOf(it) }
                val actorId = rs.uuidOrNull("actor_user_id")
                AuditLogEntryDto(
                    id = rs.getLong("id"),
                    occurredAt = rs.instant("occurred_at"),
                    actor = actorId?.let { AuthorRef(it, rs.getString("actor_name"), profile) },
                    sourceDevice = rs.getString("source_device"),
                    correlationId = rs.getString("correlation_id"),
                    action = rs.getString("action"),
                    entity = rs.getString("entity"),
                    entityId = rs.uuidOrNull("entity_id"),
                    addressId = rs.uuidOrNull("address_id"),
                    changes = rs.getString("changes_json")?.let { mapper.readTree(it) },
                    metadata = rs.getString("metadata_json")?.let { mapper.readTree(it) },
                )
            },
        )
}
