package com.carlosamaral.petlives.catalog.application

import com.carlosamaral.petlives.catalog.adapter.persistence.CatalogRepository
import org.springframework.jdbc.core.simple.JdbcClient
import org.springframework.stereotype.Service
import tools.jackson.databind.ObjectMapper

/**
 * `CatalogBundle` (W3 e Y1): só linhas `active`, todas as seções do contrato §9.1. As oito seções editáveis reutilizam
 * [CatalogService.toDtos]; as demais são projeções de colunas (só leitura via `GET /catalogs`).
 */
@Service
class CatalogBundleService(
    private val repo: CatalogRepository,
    private val catalogs: CatalogService,
    private val jdbc: JdbcClient,
    private val mapper: ObjectMapper,
) {
    private class Section(val key: String, val table: String, val columns: List<String>, val json: Set<String> = emptySet(), val order: String = "a.code, a.id", val extra: Map<String, Any?> = emptyMap())

    private val sections = listOf(
        Section("bcsScales", "bcs_scale", listOf("id", "code", "species_id", "aptitude", "name", "min_score", "max_score", "step", "ideal_min", "ideal_max", "low_warning", "low_critical", "high_warning", "high_critical", "rule_version", "validated")),
        Section("gestationReferences", "gestation_reference", listOf("id", "code", "species_id", "breed_id", "mean_days", "min_days", "max_days", "alert_days_before", "overdue_after_days", "postpartum_days", "lactation_max_days", "rule_version", "validated")),
        Section("bodyMeasurementTypes", "body_measurement_type", listOf("id", "code", "species_id", "name", "unit", "validated")),
        Section("weightFormulas", "weight_formula", listOf("id", "code", "species_id", "expression", "unit", "applicability", "expected_error_percent", "rule_version", "validated")),
        Section("breedPredispositions", "breed_predisposition", listOf("id", "code", "breed_id", "condition", "related_quantity", "alert_rule_code", "validated")),
        Section("anamnesisTemplates", "anamnesis_template", listOf("id", "code", "species_id", "sections", "rule_version", "validated"), json = setOf("sections")),
        Section("environmentChecklistItems", "environment_checklist_item", listOf("id", "code", "group_label", "label", "critical", "display_order"), order = "a.display_order, a.code, a.id"),
        Section("clinicalSettings", "clinical_setting", listOf("code", "value", "rule_version", "validated"), json = setOf("value"), order = "a.code"),
        Section("dismissReasons", "dismiss_reason", listOf("id", "code", "label", "requires_note", "display_order"), order = "a.display_order, a.code, a.id"),
        Section("hydrationReferences", "hydration_reference", listOf("id", "code", "min_percent", "max_percent", "signs", "rule", "rule_version", "validated"), json = setOf("rule")),
        // `completeness_field` não tem espécie: speciesId sai nulo (contrato §9.1).
        Section("completenessFields", "completeness_field", listOf("id", "code", "entity", "field_path", "label", "weight"), extra = mapOf("speciesId" to null)),
    )

    fun currentVersion(): Long = repo.currentVersion()

    fun build(): Map<String, Any?> {
        val bundle = LinkedHashMap<String, Any?>()
        bundle["version"] = repo.currentVersion()
        bundle["upToDate"] = false
        fun editable(key: String, d: CatalogDescriptor) { bundle[key] = catalogs.toDtos(d, repo.listActive(d)) }
        editable("species", CatalogDescriptors.species)
        editable("breeds", CatalogDescriptors.breeds)
        editable("coatColors", CatalogDescriptors.coatColors)
        editable("vaccines", CatalogDescriptors.vaccines)
        editable("foods", CatalogDescriptors.foods)
        editable("referenceRanges", CatalogDescriptors.referenceRanges)
        editable("hardLimits", CatalogDescriptors.hardLimits)
        editable("alertRules", CatalogDescriptors.alertRules)
        for (s in sections) bundle[s.key] = rows(s)
        return bundle
    }

    private fun camel(column: String): String {
        val parts = column.split('_')
        return parts.first() + parts.drop(1).joinToString("") { it.replaceFirstChar(Char::uppercaseChar) }
    }

    private fun rows(s: Section): List<Map<String, Any?>> {
        val select = s.columns.joinToString(", ") { if (it in s.json) "CAST(a.$it AS text) AS $it" else "a.$it" }
        return jdbc.sql("SELECT $select FROM ${s.table} a WHERE a.deleted_at IS NULL AND a.active ORDER BY ${s.order}").query { rs, _ ->
            val row = LinkedHashMap<String, Any?>()
            for (c in s.columns) {
                val raw = rs.getObject(c)
                row[camel(c)] = if (c in s.json) (raw as String?)?.let { mapper.readTree(it) } else raw
            }
            row.putAll(s.extra)
            row as Map<String, Any?>
        }.list()
    }
}
