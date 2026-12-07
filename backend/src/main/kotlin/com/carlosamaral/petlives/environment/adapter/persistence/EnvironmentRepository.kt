package com.carlosamaral.petlives.environment.adapter.persistence

import com.carlosamaral.petlives.environment.application.ChecklistItemRefDto
import com.carlosamaral.petlives.environment.domain.EnvironmentIndexConfig
import com.carlosamaral.petlives.environment.domain.IndexBand
import com.carlosamaral.petlives.shared.clinicalcommon.ClinicalMeta
import com.carlosamaral.petlives.shared.clinicalcommon.ClinicalSql
import com.carlosamaral.petlives.shared.clinicalcommon.clinicalMeta
import com.carlosamaral.petlives.shared.domain.Page
import com.carlosamaral.petlives.shared.domain.PageRequest
import com.carlosamaral.petlives.shared.persistence.KeysetPaginator
import com.carlosamaral.petlives.shared.persistence.SortSpec
import com.carlosamaral.petlives.shared.persistence.instant
import com.carlosamaral.petlives.shared.persistence.sql
import com.carlosamaral.petlives.shared.persistence.uuid
import com.carlosamaral.petlives.shared.persistence.uuidOrNull
import com.carlosamaral.petlives.shared.security.ScopeService
import java.math.BigDecimal
import java.time.Instant
import java.util.UUID
import org.springframework.jdbc.core.simple.JdbcClient
import org.springframework.stereotype.Component
import tools.jackson.databind.ObjectMapper

class EnvRow(
    val id: UUID, val version: Long, val serverSeq: Long, val addressId: UUID, val addressName: String, val companyId: UUID,
    val overallNote: String?, val indexScore: BigDecimal?, val indexBand: String?, val previousVersionId: UUID?,
    val correctionReason: String?, val divergent: Boolean, val rejectedByConflictId: UUID?, val corrected: Boolean, val meta: ClinicalMeta,
)

class EnvItemRow(val assessmentId: UUID, val checklist: ChecklistItemRefDto, val rating: String, val note: String?)

@Component
class EnvironmentRepository(
    private val jdbc: JdbcClient,
    private val paginator: KeysetPaginator,
    private val scope: ScopeService,
    private val mapper: ObjectMapper,
) {
    private val select = """
        e.id, e.version, e.server_seq, e.address_id, ad.name AS address_name, ad.company_id, e.overall_note, e.index_score, e.index_band,
        e.previous_version_id, e.correction_reason, e.divergent_correction, e.rejected_by_conflict_id,
        EXISTS (SELECT 1 FROM environment_assessment c WHERE c.previous_version_id = e.id AND c.rejected_by_conflict_id IS NULL) AS corrected,
        e.created_by, e.event_at, e.recorded_at, e.created_at, e.source_device, e.recorded_offline
    """.trimIndent()

    private val joins = "FROM environment_assessment e JOIN address ad ON ad.id = e.address_id"

    private fun map(rs: java.sql.ResultSet) = EnvRow(
        rs.uuid("id"), rs.getLong("version"), rs.getLong("server_seq"), rs.uuid("address_id"), rs.getString("address_name"), rs.uuid("company_id"),
        rs.getString("overall_note"), rs.getBigDecimal("index_score"), rs.getString("index_band"), rs.uuidOrNull("previous_version_id"),
        rs.getString("correction_reason"), rs.getBoolean("divergent_correction"), rs.uuidOrNull("rejected_by_conflict_id"),
        rs.getBoolean("corrected"), rs.clinicalMeta(),
    )

    private val sorts = listOf(SortSpec("-eventAt", "e.event_at", desc = true, sqlType = "timestamptz"))

    /** M2: versões vigentes no escopo de endereços. */
    fun page(addressId: UUID?, from: Instant?, toExclusive: Instant?, request: PageRequest): Page<EnvRow> {
        val scoped = scope.addressFilter("e.address_id")
        val where = StringBuilder("WHERE e.deleted_at IS NULL AND ${scoped.sql} AND ${ClinicalSql.current("e", "environment_assessment")}")
        val params = LinkedHashMap<String, Any?>(scoped.params)
        addressId?.let { where.append(" AND e.address_id = :addressId"); params["addressId"] = it }
        from?.let { where.append(" AND e.event_at >= :from"); params["from"] = it.sql() }
        toExclusive?.let { where.append(" AND e.event_at < :to"); params["to"] = it.sql() }
        return paginator.page(select, "$joins $where", params, sorts, request, idExpr = "e.id") { rs, _ -> map(rs) }
    }

    /** M3 e correções: qualquer versão, no escopo. */
    fun find(id: UUID): EnvRow? {
        val scoped = scope.addressFilter("e.address_id")
        return jdbc.sql("SELECT $select $joins WHERE e.id = :id AND ${scoped.sql}").param("id", id).params(scoped.params)
            .query { rs, _ -> map(rs) }.optional().orElse(null)
    }

    fun findUnscoped(id: UUID): EnvRow? =
        jdbc.sql("SELECT $select $joins WHERE e.id = :id").param("id", id).query { rs, _ -> map(rs) }.optional().orElse(null)

    /** Pull (ADR-012): linhas do escopo com `server_seq` maior que o cursor, em transações já encerradas. */
    fun changesSince(cursor: Long, limit: Int): List<EnvRow> {
        val scoped = scope.addressFilter("e.address_id")
        return jdbc.sql("SELECT $select $joins WHERE e.server_seq > :cursor AND e.${ClinicalSql.PULL_SAFE} AND ${scoped.sql} ORDER BY e.server_seq LIMIT :limit")
            .param("cursor", cursor).param("limit", limit).params(scoped.params).query { rs, _ -> map(rs) }.list()
    }

    fun items(assessmentIds: Collection<UUID>): Map<UUID, List<EnvItemRow>> =
        if (assessmentIds.isEmpty()) emptyMap()
        else jdbc.sql(
            """
            SELECT i.assessment_id, i.rating, i.note, c.id AS c_id, c.code, c.group_label, c.label, c.critical
            FROM environment_assessment_item i JOIN environment_checklist_item c ON c.id = i.checklist_item_id
            WHERE i.assessment_id IN (:ids) ORDER BY c.display_order, c.id
            """.trimIndent(),
        ).param("ids", assessmentIds.toSet()).query { rs, _ ->
            EnvItemRow(rs.uuid("assessment_id"), ChecklistItemRefDto(rs.uuid("c_id"), rs.getString("code"), rs.getString("group_label"), rs.getString("label"), rs.getBoolean("critical")),
                rs.getString("rating"), rs.getString("note"))
        }.list().groupBy { it.assessmentId }

    /** Itens ativos do checklist por id: id → (código). */
    fun activeChecklist(ids: Collection<UUID>): Map<UUID, String> =
        if (ids.isEmpty()) emptyMap()
        else jdbc.sql("SELECT id, code FROM environment_checklist_item WHERE id IN (:ids) AND active AND deleted_at IS NULL").param("ids", ids.toSet())
            .query { rs, _ -> rs.uuid("id") to rs.getString("code") }.list().toMap()

    /** Escala e índice de `clinical_setting` (nunca fixos no código). `null` se a configuração não existe. */
    fun indexConfig(): EnvironmentIndexConfig? {
        fun setting(code: String): String? =
            jdbc.sql("SELECT CAST(value AS text) FROM clinical_setting WHERE code = :c AND active").param("c", code).query(String::class.java).optional().orElse(null)
        val scale = setting("ENVIRONMENT_SCALE")?.let { mapper.readTree(it) } ?: return null
        val index = setting("ENVIRONMENT_INDEX")?.let { mapper.readTree(it) } ?: return null
        val points = scale.associate { it.get("value").stringValue() to it.get("points")?.takeUnless { p -> p.isNull }?.intValue() }
        val bands = (index.get("bands") ?: return null).map { IndexBand(it.get("min").decimalValue(), it.get("label").stringValue()) }
        val minimum = index.get("minimumItemsForIndex")?.intValue() ?: return null
        return EnvironmentIndexConfig(points, bands, minimum)
    }

    fun insertHeader(
        id: UUID, userId: UUID, device: String, eventAt: Instant, recordedAt: Instant, offline: Boolean, previousVersionId: UUID?,
        correctionReason: String?, divergent: Boolean, addressId: UUID, overallNote: String?, indexScore: BigDecimal?, indexBand: String?,
    ) {
        jdbc.sql(
            """
            INSERT INTO environment_assessment (id, created_by, updated_by, source_device, event_at, recorded_at, recorded_offline, previous_version_id,
                correction_reason, divergent_correction, address_id, overall_note, index_score, index_band)
            VALUES (:id, :u, :u, :dev, :eventAt, :recordedAt, :offline, :prev, :reason, :div, :address, :note, :score, :band)
            """.trimIndent(),
        ).param("id", id).param("u", userId).param("dev", device).param("eventAt", eventAt.sql()).param("recordedAt", recordedAt.sql())
            .param("offline", offline).param("prev", previousVersionId).param("reason", correctionReason).param("div", divergent)
            .param("address", addressId).param("note", overallNote).param("score", indexScore).param("band", indexBand).update()
    }

    fun insertItem(assessmentId: UUID, userId: UUID, device: String, checklistItemId: UUID, rating: String, note: String?) {
        jdbc.sql(
            "INSERT INTO environment_assessment_item (id, created_by, updated_by, source_device, assessment_id, checklist_item_id, rating, note) " +
                "VALUES (:id, :u, :u, :dev, :a, :c, :r, :n)",
        ).param("id", com.carlosamaral.petlives.shared.domain.Uuid7.generate()).param("u", userId).param("dev", device).param("a", assessmentId)
            .param("c", checklistItemId).param("r", rating).param("n", note).update()
    }
}
