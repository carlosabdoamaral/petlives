package com.carlosamaral.petlives.catalog.application

import com.carlosamaral.petlives.catalog.domain.CatalogRules
import com.carlosamaral.petlives.shared.persistence.FieldSpec
import com.carlosamaral.petlives.shared.persistence.FieldType
import java.math.BigDecimal

enum class Kind { SCALAR, JSON, INT_ARRAY }

/** Campo de catálogo: [spec] descreve nome JSON, coluna e validação; [kind] indica JSONB e INTEGER[] (tratados à parte). */
class CatField(val spec: FieldSpec, val kind: Kind = Kind.SCALAR) {
    val name get() = spec.name
    val column get() = spec.column
}

/**
 * Descritor de um catálogo editável (K1–K6). Um descritor gera listagem, criação, edição, retirada e validação
 * sem código por catálogo.
 *
 * @property versioned catálogos clínicos com `rule_version`: PATCH cria nova linha
 * @property validatable tem `validated`, `validated_by`, `validated_at` e `source`
 * @property codeScopeColumn coluna que escopa a unicidade do `code` (raça e cor: por espécie)
 * @property speciesFilterColumn coluna usada pelo filtro `speciesId`
 */
class CatalogDescriptor(
    val slug: String,
    val table: String,
    val suggestionCode: String,
    val versioned: Boolean,
    val validatable: Boolean,
    val fields: List<CatField>,
    val searchColumns: List<String> = listOf("name"),
    val codeScopeColumn: String? = null,
    val speciesFilterColumn: String? = "species_id",
    val hasDoses: Boolean = false,
) {
    val scalarFields get() = fields.filter { it.kind == Kind.SCALAR }
}

private fun n(v: Int) = BigDecimal(v)
private fun str(name: String, column: String, max: Int, required: Boolean = false, patchable: Boolean = true, allowed: Set<String>? = null) =
    CatField(FieldSpec(name, column, FieldType.STRING, required = required, nullable = !required, max = n(max), allowed = allowed, patchable = patchable))
private fun enum(name: String, column: String, allowed: Set<String>, required: Boolean = false) =
    CatField(FieldSpec(name, column, FieldType.ENUM, required = required, nullable = !required, allowed = allowed))
private fun int(name: String, column: String, required: Boolean = false, default: Any? = null, min: Int? = 0) =
    CatField(FieldSpec(name, column, FieldType.INTEGER, required = required, nullable = !required, min = min?.let { n(it) }, default = default))
private fun bool(name: String, column: String, default: Boolean) =
    CatField(FieldSpec(name, column, FieldType.BOOLEAN, nullable = false, default = default))
private fun dec(name: String, column: String, required: Boolean = false, min: BigDecimal? = null) =
    CatField(FieldSpec(name, column, FieldType.DECIMAL, required = required, nullable = !required, min = min))
private fun uuid(name: String, column: String, required: Boolean = false, patchable: Boolean = true) =
    CatField(FieldSpec(name, column, FieldType.UUID, required = required, nullable = !required, patchable = patchable))
private fun json(name: String, column: String, required: Boolean = false) =
    CatField(FieldSpec(name, column, FieldType.STRING, required = required, nullable = !required), Kind.JSON)

private val source = str("source", "source", 300, required = true)
private val ageGroups = setOf("NEONATE", "YOUNG", "ADULT")

object CatalogDescriptors {
    val species = CatalogDescriptor(
        "species", "species", "SPECIES", versioned = false, validatable = true, speciesFilterColumn = null,
        fields = listOf(
            str("name", "name", 80, required = true), str("namePlural", "name_plural", 80), str("scientificName", "scientific_name", 120),
            str("bcsScaleCode", "bcs_scale_code", 60), int("neonateMaxDays", "neonate_max_days"), int("youngMaxDays", "young_max_days"),
            bool("usesSizeClass", "uses_size_class", false), json("sizeClassRule", "size_class_rule"),
            int("vaccineAlertLeadDays", "vaccine_alert_lead_days"), bool("bpAlertsEnabled", "bp_alerts_enabled", false),
            int("displayOrder", "display_order", default = 0), source,
        ),
    )
    val breeds = CatalogDescriptor(
        "breeds", "breed", "BREED", versioned = false, validatable = true, codeScopeColumn = "species_id",
        fields = listOf(
            uuid("speciesId", "species_id", required = true, patchable = false), str("name", "name", 100, required = true),
            bool("brachycephalic", "brachycephalic", false), dec("adultWeightMinKg", "adult_weight_min_kg", min = BigDecimal.ZERO),
            dec("adultWeightMaxKg", "adult_weight_max_kg", min = BigDecimal.ZERO), source,
        ),
    )
    val coatColors = CatalogDescriptor(
        "coat-colors", "coat_color", "COAT_COLOR", versioned = false, validatable = false, codeScopeColumn = "species_id",
        fields = listOf(uuid("speciesId", "species_id", required = true, patchable = false), str("name", "name", 80, required = true)),
    )
    val vaccines = CatalogDescriptor(
        "vaccines", "vaccine", "VACCINE", versioned = false, validatable = true, hasDoses = true,
        fields = listOf(
            str("name", "name", 200, required = true), uuid("speciesId", "species_id", required = true, patchable = false),
            bool("core", "core", false), bool("generatesSchedule", "generates_schedule", true), int("boosterIntervalDays", "booster_interval_days"),
            str("withdrawalNote", "withdrawal_note", 500), str("notes", "notes", 4000), source,
        ),
    )
    val foods = CatalogDescriptor(
        "foods", "food", "FOOD", versioned = false, validatable = false,
        fields = listOf(
            str("name", "name", 150, required = true),
            enum("category", "category", setOf("DRY_FOOD", "WET_FOOD", "THERAPEUTIC", "FORAGE", "CONCENTRATE", "SUPPLEMENT", "OTHER")),
            enum("defaultUnit", "default_unit", setOf("g", "kg", "mL"), required = true), uuid("speciesId", "species_id"),
        ),
    )
    val referenceRanges = CatalogDescriptor(
        "reference-ranges", "reference_range", "REFERENCE_RANGE", versioned = true, validatable = true, searchColumns = listOf("quantity"),
        fields = listOf(
            uuid("speciesId", "species_id", required = true), enum("ageGroup", "age_group", ageGroups, required = true),
            enum("sizeClass", "size_class", setOf("SMALL", "MEDIUM", "LARGE")), enum("temperatureRoute", "temperature_route", setOf("RECTAL", "CLOACAL")),
            enum("quantity", "quantity", CatalogRules.QUANTITIES, required = true), dec("minValue", "min_value"), dec("maxValue", "max_value"),
            str("unit", "unit", 10, required = true), source,
        ),
    )
    val hardLimits = CatalogDescriptor(
        "hard-limits", "hard_limit", "HARD_LIMIT", versioned = true, validatable = true, searchColumns = listOf("quantity"),
        fields = listOf(
            uuid("speciesId", "species_id"), enum("quantity", "quantity", CatalogRules.QUANTITIES, required = true), dec("minValue", "min_value"),
            bool("minExclusive", "min_exclusive", false), dec("maxValue", "max_value"), str("unit", "unit", 10, required = true),
            CatField(FieldSpec("suggestionDivisors", "suggestion_divisors", FieldType.STRING, nullable = false, default = listOf(10)), Kind.INT_ARRAY), source,
        ),
    )
    val alertRules = CatalogDescriptor(
        "alert-rules", "alert_rule", "ALERT_RULE", versioned = true, validatable = true, searchColumns = listOf("name", "description"),
        fields = listOf(
            str("name", "name", 150, required = true), enum("type", "type", setOf("RANGE", "TREND", "SCHEDULE"), required = true),
            enum("severity", "severity", setOf("INFO", "WARNING", "CRITICAL"), required = true), uuid("speciesId", "species_id"),
            enum("quantity", "quantity", CatalogRules.QUANTITIES), json("params", "params", required = true), str("description", "description", 500, required = true), source,
        ),
    )

    val all = listOf(species, breeds, coatColors, vaccines, foods, referenceRanges, hardLimits, alertRules)
    private val bySlug = all.associateBy { it.slug }
    private val bySuggestion = all.associateBy { it.suggestionCode }

    fun bySlug(slug: String): CatalogDescriptor? = bySlug[slug]

    /** Aceita o slug da rota (`alert-rules`) ou o código da sugestão (`ALERT_RULE`), sem diferenciar maiúsculas. */
    fun lookup(name: String): CatalogDescriptor? = bySlug[name.lowercase()] ?: bySuggestion[name.uppercase()]
}
