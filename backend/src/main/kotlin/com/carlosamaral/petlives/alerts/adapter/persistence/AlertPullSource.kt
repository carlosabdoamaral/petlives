package com.carlosamaral.petlives.alerts.adapter.persistence

import com.carlosamaral.petlives.shared.integration.SyncChangeRow
import com.carlosamaral.petlives.shared.integration.SyncOp
import com.carlosamaral.petlives.shared.integration.SyncPullSource
import com.carlosamaral.petlives.shared.persistence.uuid
import com.carlosamaral.petlives.shared.security.ScopeService
import java.util.UUID
import org.springframework.jdbc.core.simple.JdbcClient
import org.springframework.stereotype.Component

/** Pull Y3 da entidade `alert` (VET, OBSERVER; TUTOR nunca recebe alertas). Só linhas já visíveis (ADR-012). */
@Component
class AlertPullSource(private val jdbc: JdbcClient, private val repo: AlertRepository, private val scope: ScopeService) : SyncPullSource {
    override val entity: String = "alert"

    private data class Head(val id: UUID, val seq: Long, val version: Long)

    override fun changesSince(cursor: Long, limit: Int): List<SyncChangeRow> {
        val user = scope.current()
        if (user.isTutor) return emptyList()
        val animal = scope.animalFilter("an")
        val address = scope.addressFilter("al.address_id")
        val heads = jdbc.sql(
            """
            SELECT al.id, al.server_seq, al.version FROM alert al LEFT JOIN animal an ON an.id = al.animal_id
            WHERE al.server_seq > :cursor AND al.server_txid < pg_snapshot_xmin(pg_current_snapshot())
              AND ((an.id IS NOT NULL AND an.deleted_at IS NULL AND ${animal.sql}) OR (al.animal_id IS NULL AND ${address.sql}))
            ORDER BY al.server_seq LIMIT :limit
            """.trimIndent(),
        ).param("cursor", cursor).param("limit", limit).params(animal.params + address.params)
            .query { rs, _ -> Head(rs.uuid("id"), rs.getLong("server_seq"), rs.getLong("version")) }.list()
        val dtos = repo.dtosByIds(heads.map { it.id }, user.isObserver).associateBy { it.id }
        return heads.mapNotNull { h -> dtos[h.id]?.let { SyncChangeRow("alert", h.id, SyncOp.UPSERT, h.seq, h.version, it) } }
    }
}
