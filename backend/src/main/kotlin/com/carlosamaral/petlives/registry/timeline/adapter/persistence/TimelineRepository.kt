package com.carlosamaral.petlives.registry.timeline.adapter.persistence

import com.carlosamaral.petlives.shared.clinicalcommon.ClinicalSql
import com.carlosamaral.petlives.shared.domain.Page
import com.carlosamaral.petlives.shared.domain.PageRequest
import com.carlosamaral.petlives.shared.persistence.KeysetPaginator
import com.carlosamaral.petlives.shared.persistence.SortSpec
import com.carlosamaral.petlives.shared.persistence.instant
import com.carlosamaral.petlives.shared.persistence.sql
import com.carlosamaral.petlives.shared.persistence.uuid
import com.carlosamaral.petlives.shared.persistence.uuidOrNull
import java.math.BigDecimal
import java.time.Instant
import java.util.UUID
import org.springframework.jdbc.core.simple.JdbcClient
import org.springframework.stereotype.Component

/** Linha de `animal_timeline_v` (modelo-dados §4). */
class TimelineRow(
    val kind: String, val recordId: UUID, val eventAt: Instant, val recordedAt: Instant, val receivedAt: Instant,
    val authorId: UUID?, val sourceDevice: String, val recordedOffline: Boolean,
)

/** Ponto bruto de uma série: versão vigente de uma aferição numérica. */
class SeriesRow(
    val id: UUID, val eventAt: Instant, val value: BigDecimal, val method: String?, val referenceStatus: String, val corrected: Boolean,
)

@Component
class TimelineRepository(private val jdbc: JdbcClient, private val paginator: KeysetPaginator) {

    private val sorts = listOf(SortSpec("-eventAt", "t.event_at", desc = true, sqlType = "timestamptz"))

    /** Página da linha do tempo por `(event_at DESC, record_id DESC)`. O chamador já validou o escopo do animal (S-TUTOR). */
    fun page(animalId: UUID, kinds: Collection<String>, from: Instant?, toExclusive: Instant?, request: PageRequest): Page<TimelineRow> {
        val where = StringBuilder("WHERE t.animal_id = :animalId")
        val params = LinkedHashMap<String, Any?>()
        params["animalId"] = animalId
        if (kinds.isNotEmpty()) { where.append(" AND t.kind IN (:kinds)"); params["kinds"] = kinds }
        from?.let { where.append(" AND t.event_at >= :from"); params["from"] = it.sql() }
        toExclusive?.let { where.append(" AND t.event_at < :to"); params["to"] = it.sql() }
        return paginator.page(
            "t.kind, t.record_id, t.event_at, t.recorded_at, t.created_at, t.author_id, t.source_device, t.recorded_offline",
            "FROM animal_timeline_v t $where", params, sorts, request.copy(sort = null), idExpr = "t.record_id",
        ) { rs, _ ->
            TimelineRow(
                rs.getString("kind"), rs.uuid("record_id"), rs.instant("event_at"), rs.instant("recorded_at"), rs.instant("created_at"),
                rs.uuidOrNull("author_id"), rs.getString("source_device"), rs.getBoolean("recorded_offline"),
            )
        }
    }

    /** Ids das versões anteriores (toda a cadeia `previous_version_id`) dos registros dados, sem os próprios [ids]. */
    fun ancestorIds(table: String, ids: Collection<UUID>): Set<UUID> {
        require(table in CHAIN_TABLES) { "tabela sem cadeia de versões" }
        if (ids.isEmpty()) return emptySet()
        val found = jdbc.sql(
            "WITH RECURSIVE chain(id, previous_version_id) AS (" +
                "SELECT id, previous_version_id FROM $table WHERE id IN (:ids) " +
                "UNION SELECT t.id, t.previous_version_id FROM $table t JOIN chain c ON t.id = c.previous_version_id) SELECT id FROM chain",
        ).param("ids", ids.toSet()).query { rs, _ -> rs.uuid("id") }.list().toSet()
        return found - ids.toSet()
    }

    /** Versões vigentes do animal com valor numérico do tipo, em ordem cronológica. */
    fun series(animalId: UUID, type: String, from: Instant?, toExclusive: Instant?): List<SeriesRow> {
        val where = StringBuilder("m.animal_id = :a AND m.type = :t AND m.numeric_value IS NOT NULL AND ${ClinicalSql.current("m", "measurement")}")
        val params = LinkedHashMap<String, Any?>()
        params["a"] = animalId; params["t"] = type
        from?.let { where.append(" AND m.event_at >= :from"); params["from"] = it.sql() }
        toExclusive?.let { where.append(" AND m.event_at < :to"); params["to"] = it.sql() }
        return jdbc.sql(
            "SELECT m.id, m.event_at, m.numeric_value, m.method, m.reference_status, (m.previous_version_id IS NOT NULL) AS corrected " +
                "FROM measurement m WHERE $where ORDER BY m.event_at, m.id",
        ).params(params).query { rs, _ ->
            SeriesRow(rs.uuid("id"), rs.instant("event_at"), rs.getBigDecimal("numeric_value"), rs.getString("method"), rs.getString("reference_status"), rs.getBoolean("corrected"))
        }.list()
    }

    private companion object {
        val CHAIN_TABLES = setOf("measurement", "anamnesis", "vaccination", "reproductive_event", "feeding_execution")
    }
}
