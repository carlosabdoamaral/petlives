package com.carlosamaral.petlives.nutrition.adapter.persistence

import com.carlosamaral.petlives.shared.clinicalcommon.ClinicalMeta
import com.carlosamaral.petlives.shared.clinicalcommon.ClinicalSql
import com.carlosamaral.petlives.shared.clinicalcommon.clinicalMeta
import com.carlosamaral.petlives.shared.persistence.decimalOrNull
import com.carlosamaral.petlives.shared.persistence.instant
import com.carlosamaral.petlives.shared.persistence.localDateOrNull
import com.carlosamaral.petlives.shared.persistence.sql
import com.carlosamaral.petlives.shared.persistence.uuid
import com.carlosamaral.petlives.shared.persistence.uuidOrNull
import com.carlosamaral.petlives.shared.security.ScopeService
import java.math.BigDecimal
import java.sql.ResultSet
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.util.UUID
import org.springframework.jdbc.core.simple.JdbcClient
import org.springframework.stereotype.Component

class PlanRow(val id: UUID, val version: Long, val serverSeq: Long, val animalId: UUID, val addressId: UUID, val status: String, val currentVersionId: UUID?)

class VersionRow(
    val id: UUID, val planId: UUID, val versionNumber: Int, val validFrom: LocalDate, val validTo: LocalDate?, val nextValidFrom: LocalDate?, val goal: String,
    val instructions: String?, val prescribedBy: UUID, val prescribedAt: Instant, val changeReason: String?, val version: Long, val serverSeq: Long,
    val meta: ClinicalMeta,
)

class ItemRow(
    val id: UUID, val planVersionId: UUID, val foodId: UUID, val foodName: String, val quantity: BigDecimal, val unit: String, val times: List<LocalTime>,
    val notes: String?, val version: Long, val serverSeq: Long,
)

/** Item do plano com o período efetivo da sua versão: o necessário para calcular ocorrências. */
class ItemContext(
    val itemId: UUID, val versionId: UUID, val planId: UUID, val animalId: UUID, val addressId: UUID, val foodId: UUID, val foodName: String,
    val quantity: BigDecimal, val unit: String, val times: List<LocalTime>, val validFrom: LocalDate, val validTo: LocalDate?, val nextValidFrom: LocalDate?,
)

class ExecRow(
    val id: UUID, val version: Long, val serverSeq: Long, val planItemId: UUID, val planVersionId: UUID, val animalId: UUID, val addressId: UUID,
    val scheduledAt: Instant, val status: String, val actualQuantity: BigDecimal?, val notDoneReason: String?, val previousVersionId: UUID?,
    val correctionReason: String?, val divergent: Boolean, val rejectedByConflictId: UUID?, val corrected: Boolean, val meta: ClinicalMeta,
)

class PlanInsert(val id: UUID, val userId: UUID, val sourceDevice: String, val animalId: UUID, val addressId: UUID)

class VersionInsert(
    val id: UUID, val userId: UUID, val sourceDevice: String, val planId: UUID, val versionNumber: Int, val validFrom: LocalDate, val validTo: LocalDate?,
    val goal: String, val instructions: String?, val prescribedBy: UUID, val prescribedAt: Instant, val recordedAt: Instant, val recordedOffline: Boolean,
    val changeReason: String?,
)

class ItemInsert(
    val id: UUID, val userId: UUID, val sourceDevice: String, val planVersionId: UUID, val foodId: UUID, val quantity: BigDecimal, val unit: String,
    val times: List<LocalTime>, val notes: String?,
)

class ExecInsert(
    val id: UUID, val userId: UUID, val sourceDevice: String, val eventAt: Instant, val recordedAt: Instant, val recordedOffline: Boolean,
    val previousVersionId: UUID?, val correctionReason: String?, val divergent: Boolean, val planItemId: UUID, val planVersionId: UUID, val animalId: UUID,
    val addressId: UUID, val scheduledAt: Instant, val status: String, val actualQuantity: BigDecimal?, val notDoneReason: String?,
)

@Component
class NutritionRepository(private val jdbc: JdbcClient, private val scope: ScopeService) {

    // ------------------------------------------------------------------ plano

    private val planSelect = "p.id, p.version, p.server_seq, p.animal_id, p.address_id, p.status, p.current_version_id"
    private val planJoins = "FROM feeding_plan p JOIN animal a ON a.id = p.animal_id"

    private fun plan(rs: ResultSet) = PlanRow(
        rs.uuid("id"), rs.getLong("version"), rs.getLong("server_seq"), rs.uuid("animal_id"), rs.uuid("address_id"), rs.getString("status"), rs.uuidOrNull("current_version_id"),
    )

    fun findPlan(id: UUID): PlanRow? {
        val scoped = scope.animalFilter("a")
        return jdbc.sql("SELECT $planSelect $planJoins WHERE p.id = :id AND a.deleted_at IS NULL AND ${scoped.sql}").param("id", id).params(scoped.params)
            .query { rs, _ -> plan(rs) }.optional().orElse(null)
    }

    fun findPlanUnscoped(id: UUID): PlanRow? =
        jdbc.sql("SELECT $planSelect $planJoins WHERE p.id = :id").param("id", id).query { rs, _ -> plan(rs) }.optional().orElse(null)

    /** Planos do animal, mais recentes primeiro (o chamador já validou o escopo do animal). */
    fun plansOfAnimal(animalId: UUID): List<PlanRow> =
        jdbc.sql("SELECT $planSelect $planJoins WHERE p.animal_id = :a ORDER BY p.created_at DESC, p.id DESC").param("a", animalId).query { rs, _ -> plan(rs) }.list()

    fun activePlanOf(animalId: UUID): PlanRow? =
        jdbc.sql("SELECT $planSelect $planJoins WHERE p.animal_id = :a AND p.status = 'ACTIVE'").param("a", animalId).query { rs, _ -> plan(rs) }.optional().orElse(null)

    fun insertPlan(p: PlanInsert) {
        jdbc.sql("INSERT INTO feeding_plan (id, created_by, updated_by, source_device, animal_id, address_id, status) VALUES (:id, :u, :u, :dev, :animal, :address, 'ACTIVE')")
            .param("id", p.id).param("u", p.userId).param("dev", p.sourceDevice).param("animal", p.animalId).param("address", p.addressId).update()
    }

    fun setCurrentVersion(planId: UUID, versionId: UUID, userId: UUID) {
        jdbc.sql("UPDATE feeding_plan SET current_version_id = :v, updated_by = :u WHERE id = :id").param("v", versionId).param("u", userId).param("id", planId).update()
    }

    fun endPlan(planId: UUID, userId: UUID) {
        jdbc.sql("UPDATE feeding_plan SET status = 'ENDED', updated_by = :u WHERE id = :id").param("u", userId).param("id", planId).update()
    }

    // ------------------------------------------------------------------ versões e itens

    private val versionSelect = """
        v.id, v.plan_id, v.version_number, v.valid_from, v.valid_to, v.goal, v.instructions, v.prescribed_by, v.prescribed_at, v.change_reason, v.version, v.server_seq,
        (SELECT n.valid_from FROM feeding_plan_version n WHERE n.plan_id = v.plan_id AND n.version_number = v.version_number + 1) AS next_valid_from,
        v.created_by, v.prescribed_at AS event_at, v.recorded_at, v.created_at, v.source_device, v.recorded_offline
    """.trimIndent()

    private fun version(rs: ResultSet) = VersionRow(
        rs.uuid("id"), rs.uuid("plan_id"), rs.getInt("version_number"), rs.localDateOrNull("valid_from")!!, rs.localDateOrNull("valid_to"), rs.localDateOrNull("next_valid_from"),
        rs.getString("goal"), rs.getString("instructions"), rs.uuid("prescribed_by"), rs.instant("prescribed_at"), rs.getString("change_reason"),
        rs.getLong("version"), rs.getLong("server_seq"), rs.clinicalMeta(),
    )

    fun versionsOf(planIds: Collection<UUID>): List<VersionRow> =
        if (planIds.isEmpty()) emptyList()
        else jdbc.sql("SELECT $versionSelect FROM feeding_plan_version v WHERE v.plan_id IN (:ids) ORDER BY v.plan_id, v.version_number").param("ids", planIds.toSet())
            .query { rs, _ -> version(rs) }.list()

    fun versionsByIds(ids: Collection<UUID>): List<VersionRow> =
        if (ids.isEmpty()) emptyList()
        else jdbc.sql("SELECT $versionSelect FROM feeding_plan_version v WHERE v.id IN (:ids)").param("ids", ids.toSet()).query { rs, _ -> version(rs) }.list()

    fun versionById(id: UUID): VersionRow? =
        jdbc.sql("SELECT $versionSelect FROM feeding_plan_version v WHERE v.id = :id").param("id", id).query { rs, _ -> version(rs) }.optional().orElse(null)

    fun maxVersionNumber(planId: UUID): Int =
        jdbc.sql("SELECT COALESCE(max(version_number), 0) FROM feeding_plan_version WHERE plan_id = :p").param("p", planId).query(Int::class.java).single()

    private val itemSelect = """
        i.id, i.plan_version_id, i.food_id, f.name AS food_name, i.quantity, i.unit, array_to_string(i.schedule_times, ',') AS times_csv, i.notes, i.version, i.server_seq
    """.trimIndent()

    private fun item(rs: ResultSet) = ItemRow(
        rs.uuid("id"), rs.uuid("plan_version_id"), rs.uuid("food_id"), rs.getString("food_name"), rs.decimalOrNull("quantity")!!, rs.getString("unit"),
        times(rs.getString("times_csv")), rs.getString("notes"), rs.getLong("version"), rs.getLong("server_seq"),
    )

    private fun times(csv: String): List<LocalTime> = csv.split(',').filter { it.isNotBlank() }.map { LocalTime.parse(it.trim()) }.sorted()

    fun itemsOf(versionIds: Collection<UUID>): List<ItemRow> =
        if (versionIds.isEmpty()) emptyList()
        else jdbc.sql("SELECT $itemSelect FROM feeding_plan_item i JOIN food f ON f.id = i.food_id WHERE i.plan_version_id IN (:ids) ORDER BY i.created_at, i.id")
            .param("ids", versionIds.toSet()).query { rs, _ -> item(rs) }.list()

    fun insertVersion(v: VersionInsert) {
        jdbc.sql(
            """
            INSERT INTO feeding_plan_version (id, created_by, updated_by, source_device, plan_id, version_number, valid_from, valid_to, goal, instructions,
                prescribed_by, prescribed_at, recorded_at, recorded_offline, change_reason)
            VALUES (:id, :u, :u, :dev, :plan, :n, :from, :to, :goal, :instr, :by, :at, :rec, :offline, :reason)
            """.trimIndent(),
        ).param("id", v.id).param("u", v.userId).param("dev", v.sourceDevice).param("plan", v.planId).param("n", v.versionNumber).param("from", v.validFrom)
            .param("to", v.validTo).param("goal", v.goal).param("instr", v.instructions).param("by", v.prescribedBy).param("at", v.prescribedAt.sql())
            .param("rec", v.recordedAt.sql()).param("offline", v.recordedOffline).param("reason", v.changeReason).update()
    }

    fun insertItem(i: ItemInsert) {
        val csv = "{" + i.times.sorted().joinToString(",") { it.toString() } + "}"
        jdbc.sql(
            """
            INSERT INTO feeding_plan_item (id, created_by, updated_by, source_device, plan_version_id, food_id, quantity, unit, schedule_times, notes)
            VALUES (:id, :u, :u, :dev, :version, :food, :qty, :unit, CAST(:times AS time[]), :notes)
            """.trimIndent(),
        ).param("id", i.id).param("u", i.userId).param("dev", i.sourceDevice).param("version", i.planVersionId).param("food", i.foodId).param("qty", i.quantity)
            .param("unit", i.unit).param("times", csv).param("notes", i.notes).update()
    }

    /** Alimentos ativos entre [ids] (id → nome). */
    fun activeFoods(ids: Collection<UUID>): Map<UUID, String> =
        if (ids.isEmpty()) emptyMap()
        else jdbc.sql("SELECT id, name FROM food WHERE id IN (:ids) AND active AND deleted_at IS NULL").param("ids", ids.toSet())
            .query { rs, _ -> rs.uuid("id") to rs.getString("name") }.list().toMap()

    // ------------------------------------------------------------------ contexto de ocorrências

    private val contextSelect = """
        i.id AS item_id, v.id AS version_id, v.plan_id, p.animal_id, a.address_id, i.food_id, f.name AS food_name, i.quantity, i.unit,
        array_to_string(i.schedule_times, ',') AS times_csv, v.valid_from, v.valid_to,
        (SELECT n.valid_from FROM feeding_plan_version n WHERE n.plan_id = v.plan_id AND n.version_number = v.version_number + 1) AS next_valid_from
    """.trimIndent()

    private val contextFrom = """
        FROM feeding_plan_item i JOIN feeding_plan_version v ON v.id = i.plan_version_id JOIN feeding_plan p ON p.id = v.plan_id
        JOIN animal a ON a.id = p.animal_id JOIN food f ON f.id = i.food_id
    """.trimIndent()

    private fun context(rs: ResultSet) = ItemContext(
        rs.uuid("item_id"), rs.uuid("version_id"), rs.uuid("plan_id"), rs.uuid("animal_id"), rs.uuid("address_id"), rs.uuid("food_id"), rs.getString("food_name"),
        rs.decimalOrNull("quantity")!!, rs.getString("unit"), times(rs.getString("times_csv")), rs.localDateOrNull("valid_from")!!, rs.localDateOrNull("valid_to"),
        rs.localDateOrNull("next_valid_from"),
    )

    fun itemContext(itemId: UUID): ItemContext? =
        jdbc.sql("SELECT $contextSelect $contextFrom WHERE i.id = :id").param("id", itemId).query { rs, _ -> context(rs) }.optional().orElse(null)

    /** Itens de um plano (todas as versões). */
    fun itemContextsOfPlan(planId: UUID): List<ItemContext> =
        jdbc.sql("SELECT $contextSelect $contextFrom WHERE p.id = :p ORDER BY v.version_number, i.created_at, i.id").param("p", planId).query { rs, _ -> context(rs) }.list()

    /** Itens cujo período efetivo pode tocar [from]..[to] e cujo animal está no escopo do usuário (animal ativo). */
    fun itemContextsInScope(animalId: UUID?, addressId: UUID?, speciesId: UUID?, from: LocalDate, to: LocalDate, companyId: UUID? = null): List<ItemContext> {
        val scoped = scope.animalFilter("a")
        val where = StringBuilder("WHERE a.deleted_at IS NULL AND a.status = 'ACTIVE' AND ${scoped.sql} AND v.valid_from <= :to AND (v.valid_to IS NULL OR v.valid_to >= :from)")
        val params = LinkedHashMap<String, Any?>(scoped.params)
        params["from"] = from; params["to"] = to
        animalId?.let { where.append(" AND a.id = :animalId"); params["animalId"] = it }
        addressId?.let { where.append(" AND a.address_id = :addressId"); params["addressId"] = it }
        speciesId?.let { where.append(" AND a.species_id = :speciesId"); params["speciesId"] = it }
        companyId?.let { where.append(" AND a.address_id IN (SELECT ad.id FROM address ad WHERE ad.company_id = :companyId)"); params["companyId"] = it }
        return jdbc.sql("SELECT $contextSelect $contextFrom $where ORDER BY i.id").params(params).query { rs, _ -> context(rs) }.list()
    }

    /** Itens de toda a base (job de alertas, roda como sistema). */
    fun itemContextsAll(from: LocalDate, to: LocalDate): List<ItemContext> =
        jdbc.sql(
            "SELECT $contextSelect $contextFrom WHERE a.deleted_at IS NULL AND a.status = 'ACTIVE' AND v.valid_from <= :to AND (v.valid_to IS NULL OR v.valid_to >= :from) ORDER BY i.id",
        ).param("from", from).param("to", to).query { rs, _ -> context(rs) }.list()

    // ------------------------------------------------------------------ execuções

    private val execSelect = """
        e.id, e.version, e.server_seq, e.plan_item_id, e.plan_version_id, e.animal_id, e.address_id, e.scheduled_at, e.status, e.actual_quantity, e.not_done_reason,
        e.previous_version_id, e.correction_reason, e.divergent_correction, e.rejected_by_conflict_id,
        EXISTS (SELECT 1 FROM feeding_execution c WHERE c.previous_version_id = e.id AND c.rejected_by_conflict_id IS NULL) AS corrected,
        e.created_by, e.event_at, e.recorded_at, e.created_at, e.source_device, e.recorded_offline
    """.trimIndent()

    private val execJoins = "FROM feeding_execution e JOIN animal a ON a.id = e.animal_id"

    private fun exec(rs: ResultSet) = ExecRow(
        rs.uuid("id"), rs.getLong("version"), rs.getLong("server_seq"), rs.uuid("plan_item_id"), rs.uuid("plan_version_id"), rs.uuid("animal_id"), rs.uuid("address_id"),
        rs.instant("scheduled_at"), rs.getString("status"), rs.decimalOrNull("actual_quantity"), rs.getString("not_done_reason"), rs.uuidOrNull("previous_version_id"),
        rs.getString("correction_reason"), rs.getBoolean("divergent_correction"), rs.uuidOrNull("rejected_by_conflict_id"), rs.getBoolean("corrected"), rs.clinicalMeta(),
    )

    fun findExecution(id: UUID): ExecRow? {
        val scoped = scope.animalFilter("a")
        return jdbc.sql("SELECT $execSelect $execJoins WHERE e.id = :id AND a.deleted_at IS NULL AND ${scoped.sql}").param("id", id).params(scoped.params)
            .query { rs, _ -> exec(rs) }.optional().orElse(null)
    }

    fun findExecutionUnscoped(id: UUID): ExecRow? =
        jdbc.sql("SELECT $execSelect $execJoins WHERE e.id = :id").param("id", id).query { rs, _ -> exec(rs) }.optional().orElse(null)

    /** Execuções por id (qualquer versão), sem escopo: o chamador já validou o acesso (linha do tempo). */
    fun executionsByIds(ids: Collection<UUID>): List<ExecRow> =
        if (ids.isEmpty()) emptyList()
        else jdbc.sql("SELECT $execSelect $execJoins WHERE e.id IN (:ids)").param("ids", ids.toSet()).query { rs, _ -> exec(rs) }.list()

    /** Itens (com alimento) por id: nome do alimento, quantidade e unidade previstos de cada execução. */
    fun itemsByIds(ids: Collection<UUID>): List<ItemRow> =
        if (ids.isEmpty()) emptyList()
        else jdbc.sql("SELECT $itemSelect FROM feeding_plan_item i JOIN food f ON f.id = i.food_id WHERE i.id IN (:ids)").param("ids", ids.toSet())
            .query { rs, _ -> item(rs) }.list()

    /** Marcação original da ocorrência (a que ocupa o índice único do horário). */
    fun originalExecution(planItemId: UUID, scheduledAt: Instant): ExecRow? =
        jdbc.sql("SELECT $execSelect $execJoins WHERE e.plan_item_id = :i AND e.scheduled_at = :s AND e.previous_version_id IS NULL")
            .param("i", planItemId).param("s", scheduledAt.sql()).query { rs, _ -> exec(rs) }.optional().orElse(null)

    /** Versões vigentes das execuções dos itens em [from, to): uma por ocorrência (em divergência, a mais recente). */
    fun currentExecutions(itemIds: Collection<UUID>, from: Instant, toExclusive: Instant): Map<Pair<UUID, Instant>, ExecRow> {
        if (itemIds.isEmpty()) return emptyMap()
        val rows = jdbc.sql(
            "SELECT $execSelect $execJoins WHERE e.plan_item_id IN (:ids) AND e.scheduled_at >= :from AND e.scheduled_at < :to AND ${ClinicalSql.current("e", "feeding_execution")} " +
                "ORDER BY e.created_at, e.id",
        ).param("ids", itemIds.toSet()).param("from", from.sql()).param("to", toExclusive.sql()).query { rs, _ -> exec(rs) }.list()
        return rows.associateBy { it.planItemId to it.scheduledAt }
    }

    fun insertExecution(e: ExecInsert) {
        jdbc.sql(
            """
            INSERT INTO feeding_execution (id, created_by, updated_by, source_device, event_at, recorded_at, recorded_offline, previous_version_id, correction_reason,
                divergent_correction, plan_item_id, plan_version_id, animal_id, address_id, scheduled_at, status, actual_quantity, not_done_reason)
            VALUES (:id, :u, :u, :dev, :eventAt, :recordedAt, :offline, :prev, :reason, :div, :item, :version, :animal, :address, :scheduled, :status, :qty, :notDone)
            """.trimIndent(),
        ).param("id", e.id).param("u", e.userId).param("dev", e.sourceDevice).param("eventAt", e.eventAt.sql()).param("recordedAt", e.recordedAt.sql())
            .param("offline", e.recordedOffline).param("prev", e.previousVersionId).param("reason", e.correctionReason).param("div", e.divergent)
            .param("item", e.planItemId).param("version", e.planVersionId).param("animal", e.animalId).param("address", e.addressId)
            .param("scheduled", e.scheduledAt.sql()).param("status", e.status).param("qty", e.actualQuantity).param("notDone", e.notDoneReason).update()
    }

    // ------------------------------------------------------------------ pull (sync)

    fun planChanges(cursor: Long, limit: Int): List<PlanRow> {
        val scoped = scope.animalFilter("a")
        return jdbc.sql("SELECT $planSelect $planJoins WHERE p.server_seq > :cursor AND p.${ClinicalSql.PULL_SAFE} AND ${scoped.sql} ORDER BY p.server_seq LIMIT :limit")
            .param("cursor", cursor).param("limit", limit).params(scoped.params).query { rs, _ -> plan(rs) }.list()
    }

    fun versionChanges(cursor: Long, limit: Int): List<VersionRow> {
        val scoped = scope.animalFilter("a")
        return jdbc.sql(
            "SELECT $versionSelect FROM feeding_plan_version v JOIN feeding_plan p ON p.id = v.plan_id JOIN animal a ON a.id = p.animal_id " +
                "WHERE v.server_seq > :cursor AND v.${ClinicalSql.PULL_SAFE} AND ${scoped.sql} ORDER BY v.server_seq LIMIT :limit",
        ).param("cursor", cursor).param("limit", limit).params(scoped.params).query { rs, _ -> version(rs) }.list()
    }

    fun itemChanges(cursor: Long, limit: Int): List<ItemRow> {
        val scoped = scope.animalFilter("a")
        return jdbc.sql(
            "SELECT $itemSelect FROM feeding_plan_item i JOIN food f ON f.id = i.food_id JOIN feeding_plan_version v ON v.id = i.plan_version_id " +
                "JOIN feeding_plan p ON p.id = v.plan_id JOIN animal a ON a.id = p.animal_id " +
                "WHERE i.server_seq > :cursor AND i.${ClinicalSql.PULL_SAFE} AND ${scoped.sql} ORDER BY i.server_seq LIMIT :limit",
        ).param("cursor", cursor).param("limit", limit).params(scoped.params).query { rs, _ -> item(rs) }.list()
    }

    fun executionChanges(cursor: Long, limit: Int): List<ExecRow> {
        val scoped = scope.animalFilter("a")
        return jdbc.sql("SELECT $execSelect $execJoins WHERE e.server_seq > :cursor AND e.${ClinicalSql.PULL_SAFE} AND ${scoped.sql} ORDER BY e.server_seq LIMIT :limit")
            .param("cursor", cursor).param("limit", limit).params(scoped.params).query { rs, _ -> exec(rs) }.list()
    }
}
