package com.carlosamaral.petlives.catalog.adapter.persistence

import com.carlosamaral.petlives.catalog.application.CatalogDescriptor
import com.carlosamaral.petlives.catalog.application.CatField
import com.carlosamaral.petlives.catalog.application.Kind
import com.carlosamaral.petlives.shared.domain.Page
import com.carlosamaral.petlives.shared.domain.PageRequest
import com.carlosamaral.petlives.shared.domain.SourceDevice
import com.carlosamaral.petlives.shared.persistence.KeysetPaginator
import com.carlosamaral.petlives.shared.persistence.LwwPatcher
import com.carlosamaral.petlives.shared.persistence.SortSpec
import com.carlosamaral.petlives.shared.persistence.escapeLike
import com.carlosamaral.petlives.shared.persistence.instant
import com.carlosamaral.petlives.shared.persistence.instantOrNull
import com.carlosamaral.petlives.shared.persistence.uuid
import com.carlosamaral.petlives.shared.persistence.uuidOrNull
import java.time.Instant
import java.util.UUID
import org.springframework.jdbc.core.simple.JdbcClient
import org.springframework.stereotype.Component
import tools.jackson.databind.JsonNode
import tools.jackson.databind.ObjectMapper

/** Linha de catálogo: colunas de servidor + valores por nome JSON do campo. */
class CatalogRecord(
    val id: UUID, val code: String, val active: Boolean, val version: Long, val ruleVersion: Int?, val retiredAt: Instant?,
    val validated: Boolean, val validatedBy: UUID?, val validatedAt: Instant?, val values: Map<String, Any?>, val createdAt: Instant,
)

data class CatalogFilter(val q: String?, val speciesId: UUID?, val active: Boolean?, val validated: Boolean?, val includeRetired: Boolean)

data class DoseRow(val id: UUID, val code: String, val doseNumber: Int, val label: String, val ageWeeks: Int?, val intervalDaysFromPrevious: Int?)

/** SQL genérico dos catálogos editáveis, dirigido por [CatalogDescriptor]. */
@Component
class CatalogRepository(
    private val jdbc: JdbcClient,
    private val paginator: KeysetPaginator,
    private val lww: LwwPatcher,
    private val mapper: ObjectMapper,
) {
    private val sorts = listOf(
        SortSpec("code", "lower(a.code)"),
        SortSpec("-createdAt", "a.created_at", desc = true, sqlType = "timestamptz"),
    )

    private fun selectList(d: CatalogDescriptor): String {
        val server = buildList {
            add("a.id"); add("a.code"); add("a.active"); add("a.version"); add("a.created_at")
            if (d.versioned) { add("a.rule_version"); add("a.retired_at") }
            if (d.validatable) { add("a.validated"); add("a.validated_by"); add("a.validated_at") }
        }
        val fields = d.fields.map { if (it.kind == Kind.SCALAR) "a.${it.column}" else "CAST(a.${it.column} AS text) AS ${it.column}" }
        return (server + fields).joinToString(", ")
    }

    private fun map(d: CatalogDescriptor, rs: java.sql.ResultSet): CatalogRecord {
        val raw = lww.readValues(rs, d.fields.map { it.spec })
        val values = LinkedHashMap<String, Any?>()
        for (f in d.fields) values[f.name] = convert(f, raw[f.name])
        return CatalogRecord(
            rs.uuid("id"), rs.getString("code"), rs.getBoolean("active"), rs.getLong("version"),
            if (d.versioned) rs.getInt("rule_version") else null, if (d.versioned) rs.instantOrNull("retired_at") else null,
            if (d.validatable) rs.getBoolean("validated") else false, if (d.validatable) rs.uuidOrNull("validated_by") else null,
            if (d.validatable) rs.instantOrNull("validated_at") else null, values, rs.instant("created_at"),
        )
    }

    fun convert(f: CatField, value: Any?): Any? = when {
        value == null -> null
        f.kind == Kind.JSON -> mapper.readTree(value as String)
        f.kind == Kind.INT_ARRAY -> (value as String).trim('{', '}').split(',').filter { it.isNotBlank() }.map { it.trim().toInt() }
        else -> value
    }

    fun page(d: CatalogDescriptor, filter: CatalogFilter, request: PageRequest): Page<CatalogRecord> {
        val where = StringBuilder("WHERE a.deleted_at IS NULL")
        val params = LinkedHashMap<String, Any?>()
        filter.q?.takeIf { it.isNotBlank() }?.let {
            val cols = (listOf("code") + d.searchColumns).joinToString(" OR ") { c -> "lower(CAST(a.$c AS text)) LIKE :q ESCAPE '\\'" }
            where.append(" AND ($cols)")
            params["q"] = "%" + escapeLike(it.trim().lowercase()) + "%"
        }
        if (filter.speciesId != null && d.speciesFilterColumn != null) { where.append(" AND a.${d.speciesFilterColumn} = :speciesId"); params["speciesId"] = filter.speciesId }
        if (filter.active != null) { where.append(" AND a.active = :active"); params["active"] = filter.active }
        else if (d.versioned && !filter.includeRetired) where.append(" AND a.active")
        if (filter.validated != null && d.validatable) { where.append(" AND a.validated = :validated"); params["validated"] = filter.validated }
        return paginator.page(selectList(d), "FROM ${d.table} a $where", params, sorts, request) { rs, _ -> map(d, rs) }
    }

    fun listActive(d: CatalogDescriptor): List<CatalogRecord> =
        jdbc.sql("SELECT ${selectList(d)} FROM ${d.table} a WHERE a.deleted_at IS NULL AND a.active ORDER BY lower(a.code), a.id").query { rs, _ -> map(d, rs) }.list()

    fun find(d: CatalogDescriptor, id: UUID, forUpdate: Boolean = false): CatalogRecord? =
        jdbc.sql("SELECT ${selectList(d)} FROM ${d.table} a WHERE a.id = :id AND a.deleted_at IS NULL" + if (forUpdate) " FOR UPDATE" else "")
            .param("id", id).query { rs, _ -> map(d, rs) }.optional().orElse(null)

    fun idExists(d: CatalogDescriptor, id: UUID): Boolean =
        jdbc.sql("SELECT EXISTS (SELECT 1 FROM ${d.table} WHERE id = :id)").param("id", id).query(Boolean::class.java).single()

    fun codeTaken(d: CatalogDescriptor, code: String, scopeValue: UUID?): Boolean {
        val scope = if (d.codeScopeColumn != null) " AND ${d.codeScopeColumn} = :scope" else ""
        val q = jdbc.sql("SELECT EXISTS (SELECT 1 FROM ${d.table} WHERE lower(code) = lower(:code)$scope)").param("code", code)
        return (if (d.codeScopeColumn != null) q.param("scope", scopeValue) else q).query(Boolean::class.java).single()
    }

    fun exists(table: String, id: UUID): Boolean =
        jdbc.sql("SELECT EXISTS (SELECT 1 FROM $table WHERE id = :id)").param("id", id).query(Boolean::class.java).single()

    private fun bind(f: CatField, value: Any?): Pair<String, Any?> = when (f.kind) {
        Kind.SCALAR -> ":p_${f.column}" to value
        Kind.JSON -> "CAST(:p_${f.column} AS jsonb)" to (value as JsonNode?)?.let { mapper.writeValueAsString(it) }
        Kind.INT_ARRAY -> "CAST(:p_${f.column} AS integer[])" to (value as List<*>?)?.joinToString(",", "{", "}")
    }

    fun insert(d: CatalogDescriptor, id: UUID, code: String, values: Map<String, Any?>, ruleVersion: Int?, userId: UUID?, device: SourceDevice) {
        val cols = arrayListOf("id", "code", "created_by", "updated_by", "source_device")
        val exprs = arrayListOf(":id", ":code", ":by", ":by", ":device")
        val params = LinkedHashMap<String, Any?>(mapOf("id" to id, "code" to code, "by" to userId, "device" to device.name))
        if (d.versioned && ruleVersion != null) { cols += "rule_version"; exprs += ":ruleVersion"; params["ruleVersion"] = ruleVersion }
        for (f in d.fields) {
            if (!values.containsKey(f.name)) continue
            val (expr, v) = bind(f, values[f.name])
            cols += f.column; exprs += expr; params["p_${f.column}"] = v
        }
        jdbc.sql("INSERT INTO ${d.table} (${cols.joinToString(", ")}) VALUES (${exprs.joinToString(", ")})").params(params).update()
    }

    fun update(d: CatalogDescriptor, id: UUID, changes: Map<String, Any?>, userId: UUID?, device: SourceDevice) {
        val sets = arrayListOf("updated_by = :by", "source_device = :device")
        val params = LinkedHashMap<String, Any?>(mapOf("id" to id, "by" to userId, "device" to device.name))
        for (f in d.fields) {
            if (!changes.containsKey(f.name)) continue
            val (expr, v) = bind(f, changes[f.name])
            sets += "${f.column} = $expr"; params["p_${f.column}"] = v
        }
        jdbc.sql("UPDATE ${d.table} SET ${sets.joinToString(", ")} WHERE id = :id").params(params).update()
    }

    /** `active=false` (e `retired_at` nos versionados); nunca apaga (K5). */
    fun retire(d: CatalogDescriptor, id: UUID, userId: UUID?, device: SourceDevice) {
        val retired = if (d.versioned) ", retired_at = COALESCE(retired_at, now())" else ""
        jdbc.sql("UPDATE ${d.table} SET active = false$retired, updated_by = :by, source_device = :device WHERE id = :id")
            .param("by", userId).param("device", device.name).param("id", id).update()
    }

    fun markValidated(d: CatalogDescriptor, id: UUID, userId: UUID?, device: SourceDevice) {
        jdbc.sql("UPDATE ${d.table} SET validated = true, validated_by = :by, validated_at = now(), updated_by = :by, source_device = :device WHERE id = :id")
            .param("by", userId).param("device", device.name).param("id", id).update()
    }

    // ---------------------------------------------------------------- doses de vacina

    fun doses(vaccineIds: Collection<UUID>): Map<UUID, List<DoseRow>> =
        if (vaccineIds.isEmpty()) emptyMap()
        else jdbc.sql(
            "SELECT vaccine_id, id, code, dose_number, label, age_weeks, interval_days_from_previous FROM vaccine_dose_protocol " +
                "WHERE vaccine_id IN (:ids) AND active AND deleted_at IS NULL ORDER BY dose_number",
        ).param("ids", vaccineIds.toSet()).query { rs, _ ->
            rs.uuid("vaccine_id") to DoseRow(
                rs.uuid("id"), rs.getString("code"), rs.getInt("dose_number"), rs.getString("label"),
                rs.getInt("age_weeks").takeUnless { rs.wasNull() }, rs.getInt("interval_days_from_previous").takeUnless { rs.wasNull() },
            )
        }.list().groupBy({ it.first }, { it.second })

    /** Substitui as doses inteiras: desativa todas e reativa/atualiza por `code` (ou insere). */
    fun replaceDoses(vaccineId: UUID, doses: List<DoseRow>, userId: UUID?, device: SourceDevice) {
        jdbc.sql("UPDATE vaccine_dose_protocol SET active = false, updated_by = :by, source_device = :d WHERE vaccine_id = :v AND active")
            .param("by", userId).param("d", device.name).param("v", vaccineId).update()
        for (dose in doses) {
            val updated = jdbc.sql(
                "UPDATE vaccine_dose_protocol SET active = true, dose_number = :n, label = :l, age_weeks = :a, interval_days_from_previous = :i, deleted_at = NULL, updated_by = :by, source_device = :d " +
                    "WHERE vaccine_id = :v AND code = :c",
            ).param("n", dose.doseNumber).param("l", dose.label).param("a", dose.ageWeeks).param("i", dose.intervalDaysFromPrevious)
                .param("by", userId).param("d", device.name).param("v", vaccineId).param("c", dose.code).update()
            if (updated == 0) {
                jdbc.sql(
                    "INSERT INTO vaccine_dose_protocol (id, created_by, updated_by, source_device, code, vaccine_id, dose_number, label, age_weeks, interval_days_from_previous) " +
                        "VALUES (:id, :by, :by, :d, :c, :v, :n, :l, :a, :i)",
                ).param("id", dose.id).param("by", userId).param("d", device.name).param("c", dose.code).param("v", vaccineId)
                    .param("n", dose.doseNumber).param("l", dose.label).param("a", dose.ageWeeks).param("i", dose.intervalDaysFromPrevious).update()
            }
        }
    }

    fun doseCodeTaken(code: String, exceptVaccine: UUID?): Boolean =
        jdbc.sql("SELECT EXISTS (SELECT 1 FROM vaccine_dose_protocol WHERE code = :c AND (CAST(:v AS uuid) IS NULL OR vaccine_id <> CAST(:v AS uuid)))")
            .param("c", code).param("v", exceptVaccine?.toString()).query(Boolean::class.java).single()

    fun currentVersion(): Long =
        jdbc.sql("SELECT current_version FROM catalog_version WHERE id = 1").query(Long::class.java).single()
}
