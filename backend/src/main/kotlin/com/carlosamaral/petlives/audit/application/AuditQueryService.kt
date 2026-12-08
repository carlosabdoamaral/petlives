package com.carlosamaral.petlives.audit.application

import com.carlosamaral.petlives.shared.audit.AuditAction
import com.carlosamaral.petlives.shared.audit.AuditLogEntryDto
import com.carlosamaral.petlives.shared.domain.AuthorRef
import com.carlosamaral.petlives.shared.domain.Page
import com.carlosamaral.petlives.shared.domain.PageRequest
import com.carlosamaral.petlives.shared.domain.Problems
import com.carlosamaral.petlives.shared.domain.Profile
import com.carlosamaral.petlives.shared.persistence.KeysetPaginator
import com.carlosamaral.petlives.shared.persistence.SortSpec
import com.carlosamaral.petlives.shared.persistence.instant
import com.carlosamaral.petlives.shared.persistence.sql
import com.carlosamaral.petlives.shared.persistence.uuidOrNull
import java.time.Instant
import java.util.UUID
import org.springframework.stereotype.Service
import tools.jackson.databind.ObjectMapper

data class AuditFilter(
    val entity: String?, val entityId: UUID?, val actorUserId: UUID?, val action: String?, val addressId: UUID?, val from: Instant?, val to: Instant?,
)

/**
 * L1: consulta de `audit_log` (só ADMIN, escopo global). Os valores pessoais já são gravados mascarados
 * (`{"changed": true}`), então esta leitura nunca os expõe.
 */
@Service
class AuditQueryService(private val paginator: KeysetPaginator, private val mapper: ObjectMapper) {

    private val sorts = listOf(
        SortSpec("-occurredAt", "a.occurred_at", desc = true, sqlType = "timestamptz"),
        SortSpec("occurredAt", "a.occurred_at", sqlType = "timestamptz"),
    )

    fun search(filter: AuditFilter, request: PageRequest): Page<AuditLogEntryDto> {
        filter.action?.let { a ->
            if (AuditAction.entries.none { it.name == a }) throw Problems.validation("action", "INVALID_VALUE", "Ação inválida. Aceitas: ${AuditAction.entries.joinToString(", ")}.")
        }
        val where = StringBuilder("WHERE TRUE")
        val params = LinkedHashMap<String, Any?>()
        filter.entity?.let { where.append(" AND a.entity = :entity"); params["entity"] = it }
        filter.entityId?.let { where.append(" AND a.entity_id = :entityId"); params["entityId"] = it }
        filter.actorUserId?.let { where.append(" AND a.actor_user_id = :actor"); params["actor"] = it }
        filter.action?.let { where.append(" AND a.action = :action"); params["action"] = it }
        filter.addressId?.let { where.append(" AND a.address_id = :addressId"); params["addressId"] = it }
        filter.from?.let { where.append(" AND a.occurred_at >= :from"); params["from"] = it.sql() }
        filter.to?.let { where.append(" AND a.occurred_at <= :to"); params["to"] = it.sql() }
        return paginator.page(
            select = """
                a.id, a.occurred_at, a.actor_user_id, a.actor_profile, u.name AS actor_name, a.source_device, a.correlation_id,
                a.action, a.entity, a.entity_id, a.address_id, CAST(a.changes AS text) AS changes_json, CAST(a.metadata AS text) AS metadata_json
            """.trimIndent(),
            from = "FROM audit_log a LEFT JOIN app_user u ON u.id = a.actor_user_id $where",
            params = params,
            sorts = sorts,
            request = request,
            idExpr = "a.id",
            idType = "bigint",
            mapper = { rs, _ ->
                val actorId = rs.uuidOrNull("actor_user_id")
                AuditLogEntryDto(
                    id = rs.getLong("id"),
                    occurredAt = rs.instant("occurred_at"),
                    actor = actorId?.let { AuthorRef(it, rs.getString("actor_name"), rs.getString("actor_profile")?.let { p -> Profile.valueOf(p) }) },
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
}
