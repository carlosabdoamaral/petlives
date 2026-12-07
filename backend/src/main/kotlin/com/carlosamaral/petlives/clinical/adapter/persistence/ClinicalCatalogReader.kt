package com.carlosamaral.petlives.clinical.adapter.persistence

import com.carlosamaral.petlives.clinical.domain.BcsScaleRow
import com.carlosamaral.petlives.clinical.domain.HardLimitRow
import com.carlosamaral.petlives.clinical.domain.HydrationRef
import com.carlosamaral.petlives.clinical.domain.RangeRow
import com.carlosamaral.petlives.clinical.domain.SizeClassRule
import com.carlosamaral.petlives.shared.persistence.localDateOrNull
import com.carlosamaral.petlives.shared.persistence.sql
import com.carlosamaral.petlives.shared.persistence.uuid
import com.carlosamaral.petlives.shared.persistence.uuidOrNull
import java.math.BigDecimal
import java.time.Instant
import java.time.LocalDate
import java.util.UUID
import org.springframework.jdbc.core.simple.JdbcClient
import org.springframework.stereotype.Component
import tools.jackson.databind.JsonNode
import tools.jackson.databind.ObjectMapper

/** Animal com espécie e raça, o contexto que as regras clínicas precisam (porte, grupo etário, braquicefalia). */
data class AnimalCtx(
    val id: UUID,
    val addressId: UUID,
    val speciesId: UUID,
    val speciesCode: String,
    val speciesName: String,
    val speciesPlural: String?,
    val birthDate: LocalDate?,
    val breedId: UUID?,
    val brachycephalic: Boolean,
    val breedWeightMin: BigDecimal?,
    val breedWeightMax: BigDecimal?,
    val breedValidated: Boolean,
    val neonateMaxDays: Int?,
    val youngMaxDays: Int?,
    val usesSizeClass: Boolean,
    val sizeClassBasis: String?,
    val sizeClassRule: SizeClassRule?,
    val bcsScaleCode: String?,
) {
    val speciesLabel: String get() = (speciesPlural ?: speciesName).lowercase()
}

data class TemplateRow(val id: UUID, val code: String, val ruleVersion: Int, val speciesId: UUID?, val sections: JsonNode)

/** Leitura dos catálogos clínicos usados na gravação (limites, faixas, escalas, modelos). Só leitura. */
@Component
class ClinicalCatalogReader(private val jdbc: JdbcClient, private val mapper: ObjectMapper) {

    fun animal(animalId: UUID): AnimalCtx? =
        jdbc.sql(
            """
            SELECT a.id, a.address_id, a.species_id, a.birth_date, a.breed_id, sp.code, sp.name, sp.name_plural, sp.neonate_max_days,
                   sp.young_max_days, sp.uses_size_class, CAST(sp.size_class_rule AS text) AS size_class_rule, sp.bcs_scale_code,
                   COALESCE(b.brachycephalic, false) AS brachy, b.adult_weight_min_kg, b.adult_weight_max_kg, COALESCE(b.validated, false) AS breed_validated
            FROM animal a JOIN species sp ON sp.id = a.species_id LEFT JOIN breed b ON b.id = a.breed_id
            WHERE a.id = :id AND a.deleted_at IS NULL
            """.trimIndent(),
        ).param("id", animalId).query { rs, _ ->
            val ruleJson = rs.getString("size_class_rule")?.let { mapper.readTree(it) }
            AnimalCtx(
                rs.uuid("id"), rs.uuid("address_id"), rs.uuid("species_id"), rs.getString("code"), rs.getString("name"), rs.getString("name_plural"),
                rs.localDateOrNull("birth_date"), rs.uuidOrNull("breed_id"), rs.getBoolean("brachy"),
                rs.getBigDecimal("adult_weight_min_kg"), rs.getBigDecimal("adult_weight_max_kg"), rs.getBoolean("breed_validated"),
                rs.getObject("neonate_max_days") as Int?, rs.getObject("young_max_days") as Int?,
                rs.getBoolean("uses_size_class"), ruleJson?.get("basis")?.stringValue(), SizeClassRule.parse(ruleJson), rs.getString("bcs_scale_code"),
            )
        }.optional().orElse(null)

    /** Fragmento SQL da versão vigente de `measurement` (não é anterior de outra e não foi preterida; modelo-dados §2.2). */
    private val vigente = "NOT EXISTS (SELECT 1 FROM measurement c WHERE c.previous_version_id = m.id) AND m.rejected_by_conflict_id IS NULL"

    /** Último peso vigente até o instante; sem nenhum até lá, o mais recente de todos. */
    fun latestWeight(animalId: UUID, at: Instant): BigDecimal? {
        val upTo = jdbc.sql(
            "SELECT m.numeric_value FROM measurement m WHERE m.animal_id = :a AND m.type = 'WEIGHT' AND m.numeric_value IS NOT NULL AND m.event_at <= :at AND $vigente ORDER BY m.event_at DESC, m.id DESC LIMIT 1",
        ).param("a", animalId).param("at", at.sql()).query(BigDecimal::class.java).optional().orElse(null)
        if (upTo != null) return upTo
        return jdbc.sql(
            "SELECT m.numeric_value FROM measurement m WHERE m.animal_id = :a AND m.type = 'WEIGHT' AND m.numeric_value IS NOT NULL AND $vigente ORDER BY m.event_at DESC, m.id DESC LIMIT 1",
        ).param("a", animalId).query(BigDecimal::class.java).optional().orElse(null)
    }

    /**
     * Pesagem vigente anterior (`event_at` até o instante dado, sem a própria aferição em correção): base da sugestão de digitação do
     * limite rígido de peso (REV-04). Sem pesagem anterior, `null` (nunca olha para pesagens posteriores).
     */
    fun previousWeight(animalId: UUID, at: Instant, excludingId: UUID?): BigDecimal? =
        jdbc.sql(
            "SELECT m.numeric_value FROM measurement m WHERE m.animal_id = :a AND m.type = 'WEIGHT' AND m.numeric_value IS NOT NULL AND m.event_at <= :at " +
                "AND (CAST(:ex AS uuid) IS NULL OR m.id <> :ex) AND $vigente ORDER BY m.event_at DESC, m.id DESC LIMIT 1",
        ).param("a", animalId).param("at", at.sql()).param("ex", excludingId).query(BigDecimal::class.java).optional().orElse(null)

    /** Limite rígido ativo: a linha da espécie substitui a global da mesma grandeza (VET-03). */
    fun hardLimit(speciesId: UUID, quantity: String): HardLimitRow? =
        jdbc.sql(
            """
            SELECT code, min_value, min_exclusive, max_value, unit, suggestion_divisors FROM hard_limit
            WHERE quantity = :q AND active AND (species_id = :s OR species_id IS NULL) ORDER BY species_id NULLS LAST LIMIT 1
            """.trimIndent(),
        ).param("q", quantity).param("s", speciesId).query { rs, _ ->
            val divisors = (rs.getArray("suggestion_divisors")?.array as? Array<*>)?.map { (it as Number).toInt() } ?: listOf(10)
            HardLimitRow(rs.getString("code"), rs.getBigDecimal("min_value"), rs.getBoolean("min_exclusive"), rs.getBigDecimal("max_value"), rs.getString("unit"), divisors, quantity)
        }.optional().orElse(null)

    private fun rangeRow(rs: java.sql.ResultSet) = RangeRow(
        rs.uuid("id"), rs.getString("code"), rs.getString("age_group"), rs.getString("size_class"), rs.getString("temperature_route"),
        rs.getBigDecimal("min_value"), rs.getBigDecimal("max_value"), rs.getString("unit"), rs.getBoolean("validated"),
    )

    private val rangeColumns = "id, code, age_group, size_class, temperature_route, min_value, max_value, unit, validated"

    fun ranges(speciesId: UUID, quantity: String, ageGroup: String): List<RangeRow> =
        jdbc.sql("SELECT $rangeColumns FROM reference_range WHERE species_id = :s AND quantity = :q AND age_group = :g AND active ORDER BY code")
            .param("s", speciesId).param("q", quantity).param("g", ageGroup).query { rs, _ -> rangeRow(rs) }.list()

    fun rangesByIds(ids: Collection<UUID>): Map<UUID, RangeRow> =
        if (ids.isEmpty()) emptyMap()
        else jdbc.sql("SELECT $rangeColumns FROM reference_range WHERE id IN (:ids)").param("ids", ids.toSet()).query { rs, _ -> rangeRow(rs) }.list().associateBy { it.id }

    private fun scaleRow(rs: java.sql.ResultSet) = BcsScaleRow(
        rs.uuid("id"), rs.getString("code"), rs.getBigDecimal("min_score"), rs.getBigDecimal("max_score"), rs.getBigDecimal("step"),
        rs.getBigDecimal("ideal_min"), rs.getBigDecimal("ideal_max"), rs.getBoolean("validated"),
    )

    private val scaleColumns = "id, code, min_score, max_score, step, ideal_min, ideal_max, validated"

    /** Escala ativa pelo código, da espécie dada. */
    fun bcsScale(code: String, speciesId: UUID): BcsScaleRow? =
        jdbc.sql("SELECT $scaleColumns FROM bcs_scale WHERE code = :c AND species_id = :s AND active").param("c", code).param("s", speciesId)
            .query { rs, _ -> scaleRow(rs) }.optional().orElse(null)

    fun bcsScalesByCodes(codes: Collection<String>): Map<String, BcsScaleRow> =
        if (codes.isEmpty()) emptyMap()
        else jdbc.sql("SELECT $scaleColumns FROM bcs_scale WHERE code IN (:codes) AND active").param("codes", codes.toSet()).query { rs, _ -> scaleRow(rs) }.list().associateBy { it.code }

    fun hydrationRefs(): List<HydrationRef> =
        jdbc.sql("SELECT code, min_percent, max_percent, CAST(rule AS text) AS rule FROM hydration_reference WHERE active ORDER BY min_percent")
            .query { rs, _ -> HydrationRef(rs.getString("code"), rs.getBigDecimal("min_percent"), rs.getBigDecimal("max_percent"), rs.getString("rule")?.let { mapper.readTree(it) }) }.list()

    fun template(id: UUID): TemplateRow? =
        jdbc.sql("SELECT id, code, rule_version, species_id, CAST(sections AS text) AS sections FROM anamnesis_template WHERE id = :id")
            .param("id", id).query { rs, _ -> TemplateRow(rs.uuid("id"), rs.getString("code"), rs.getInt("rule_version"), rs.uuidOrNull("species_id"), mapper.readTree(rs.getString("sections"))) }
            .optional().orElse(null)

    fun templates(ids: Collection<UUID>): Map<UUID, TemplateRow> =
        if (ids.isEmpty()) emptyMap()
        else jdbc.sql("SELECT id, code, rule_version, species_id, CAST(sections AS text) AS sections FROM anamnesis_template WHERE id IN (:ids)").param("ids", ids.toSet())
            .query { rs, _ -> TemplateRow(rs.uuid("id"), rs.getString("code"), rs.getInt("rule_version"), rs.uuidOrNull("species_id"), mapper.readTree(rs.getString("sections"))) }
            .list().associateBy { it.id }

    fun weightFormulaExists(code: String, speciesId: UUID): Boolean =
        jdbc.sql("SELECT EXISTS (SELECT 1 FROM weight_formula WHERE code = :c AND species_id = :s AND active)").param("c", code).param("s", speciesId).query(Boolean::class.java).single()

    /** Espécie do tipo de medida corporal ativo, ou `null` se não existe. */
    fun bodyMeasurementTypeSpecies(id: UUID): UUID? =
        jdbc.sql("SELECT species_id FROM body_measurement_type WHERE id = :id AND active").param("id", id).query { rs, _ -> rs.uuid("species_id") }.optional().orElse(null)

    /** Peso adulto e validação da raça de cada animal (para reconstruir `reference` de pesagens). */
    fun breedWeights(animalIds: Collection<UUID>): Map<UUID, Triple<BigDecimal?, BigDecimal?, Boolean>> =
        if (animalIds.isEmpty()) emptyMap()
        else jdbc.sql("SELECT a.id, b.adult_weight_min_kg, b.adult_weight_max_kg, COALESCE(b.validated, false) AS v FROM animal a LEFT JOIN breed b ON b.id = a.breed_id WHERE a.id IN (:ids)")
            .param("ids", animalIds.toSet()).query { rs, _ -> rs.uuid("id") to Triple(rs.getBigDecimal("adult_weight_min_kg"), rs.getBigDecimal("adult_weight_max_kg"), rs.getBoolean("v")) }.list().toMap()
}
