package com.carlosamaral.petlives.catalog.domain

import com.carlosamaral.petlives.shared.domain.FieldError
import java.math.BigDecimal

/** Regras puras de validação dos catálogos editáveis (contratos §5.3). */
object CatalogRules {
    val QUANTITIES: Set<String> = setOf(
        "TEMPERATURE", "HEART_RATE", "RESPIRATORY_RATE", "RESPIRATORY_PATTERN", "SYSTOLIC_BP", "DIASTOLIC_BP", "MEAN_BP", "CRT", "WEIGHT", "BCS",
        "HYDRATION_PERCENT", "BODY_MEASUREMENT", "AMBIENT_TEMPERATURE", "ENVIRONMENT_INDEX", "ENVIRONMENT_ITEM",
    )

    /** Unidade SI de cada grandeza (regra de ouro 8). Grandezas ausentes aceitam qualquer unidade. */
    val SI_UNIT: Map<String, String> = mapOf(
        "TEMPERATURE" to "degC", "AMBIENT_TEMPERATURE" to "degC", "HEART_RATE" to "bpm", "RESPIRATORY_RATE" to "mpm",
        "SYSTOLIC_BP" to "mmHg", "DIASTOLIC_BP" to "mmHg", "MEAN_BP" to "mmHg", "CRT" to "s", "WEIGHT" to "kg",
        "BODY_MEASUREMENT" to "cm", "HYDRATION_PERCENT" to "percent",
    )

    /** Chaves aceitas em `alert_rule.params` (vocabulário de modelo-dados §3.4). */
    val ALERT_PARAM_KEYS: Set<String> = setOf(
        "operator", "threshold", "above", "below", "comparison", "ageGroups", "temperatureRoutes", "breedFlag", "excludeSpecies", "scaleCode",
        "useMeanOfReadings", "discardFirstReading", "downgradeToOnContext", "priority", "kind", "window", "all", "anyOf", "anyItemCodes", "value",
        "windowDays", "compareTo", "minMeasurements", "sameMethodOnly", "excludeMethods", "excludeAgeGroups", "excludeDaysAfterParturition",
        "lossPercent", "event", "daysBeforeSource", "defaultDaysBefore", "daysAfter", "daysAfterSource", "hoursAfterScheduled",
        "supersedes", "recommendedReadings",
    )

    private val code = Regex("^[A-Za-z0-9][A-Za-z0-9._-]{1,59}$")

    fun validateCode(value: String): FieldError? =
        if (code.matches(value)) null else FieldError("code", "INVALID_FORMAT", "Use 2 a 60 caracteres: letras, números, ponto, hífen ou sublinhado.")

    fun validateMinMax(min: BigDecimal?, max: BigDecimal?): FieldError? =
        if (min != null && max != null && min > max) FieldError("minValue", "OUT_OF_RANGE", "O mínimo não pode ser maior que o máximo.") else null

    fun validateQuantity(quantity: String?, field: String = "quantity"): FieldError? =
        if (quantity != null && quantity !in QUANTITIES) FieldError(field, "INVALID_VALUE", "Grandeza inválida.") else null

    fun validateUnit(quantity: String?, unit: String?): FieldError? {
        val expected = quantity?.let { SI_UNIT[it] } ?: return null
        return if (unit != null && unit != expected) FieldError("unit", "INVALID_VALUE", "A unidade da grandeza $quantity deve ser $expected (SI).") else null
    }

    fun unknownParamKeys(keys: Collection<String>): List<FieldError> =
        keys.filter { it !in ALERT_PARAM_KEYS }.map { FieldError("params.$it", "UNKNOWN_FIELD", "Chave desconhecida em params.") }
}
