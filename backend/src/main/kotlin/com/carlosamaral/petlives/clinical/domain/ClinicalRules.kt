package com.carlosamaral.petlives.clinical.domain

import com.carlosamaral.petlives.shared.domain.FieldError
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import tools.jackson.databind.JsonNode

/*
 * Regras clínicas puras (sem Spring, sem banco). Nenhum valor clínico mora aqui (regra de ouro 6):
 * limites, faixas, escalas e referências de hidratação chegam como parâmetros lidos do catálogo.
 */

enum class AgeGroup { NEONATE, YOUNG, ADULT }

object AgeGroups {
    /**
     * `NEONATE`: idade ≤ `neonateMaxDays`; `YOUNG`: ≤ `youngMaxDays`; senão `ADULT`. Sem data de nascimento ou sem
     * limites na espécie (aves): `ADULT` (decisoes-veterinarias VET-02).
     */
    fun of(birthDate: LocalDate?, on: LocalDate, neonateMaxDays: Int?, youngMaxDays: Int?): AgeGroup {
        if (birthDate == null) return AgeGroup.ADULT
        val days = ChronoUnit.DAYS.between(birthDate, on)
        return when {
            neonateMaxDays != null && days <= neonateMaxDays -> AgeGroup.NEONATE
            youngMaxDays != null && days <= youngMaxDays -> AgeGroup.YOUNG
            else -> AgeGroup.ADULT
        }
    }
}

/** Faixa de idade (em dias) de um grupo etário, para as bandas de referência das séries (H2). `null` = sem limite. */
data class AgeBand(val group: AgeGroup, val fromDays: Int?, val toDays: Int?)

object AgeBands {
    /**
     * Grupos etários como intervalos de idade, pelos mesmos limites de [AgeGroups.of]: neonato até `neonateMaxDays`, filhote até
     * `youngMaxDays`, adulto depois. Sem limites na espécie (aves) só existe o grupo adulto, sem corte de idade.
     */
    fun of(neonateMaxDays: Int?, youngMaxDays: Int?): List<AgeBand> {
        val bands = ArrayList<AgeBand>()
        var next = 0
        if (neonateMaxDays != null) { bands += AgeBand(AgeGroup.NEONATE, 0, neonateMaxDays); next = neonateMaxDays + 1 }
        if (youngMaxDays != null) { bands += AgeBand(AgeGroup.YOUNG, next, youngMaxDays); next = youngMaxDays + 1 }
        bands += AgeBand(AgeGroup.ADULT, if (neonateMaxDays == null && youngMaxDays == null) null else next, null)
        return bands
    }
}

/** Limites de porte da espécie (`species.size_class_rule`); mínimo inclusivo, máximo exclusivo. */
data class SizeClassRule(val smallMaxKg: BigDecimal?, val mediumMinKg: BigDecimal?, val mediumMaxKg: BigDecimal?, val largeMinKg: BigDecimal?) {
    companion object {
        fun parse(node: JsonNode?): SizeClassRule? {
            if (node == null || node.isNull || !node.isObject) return null
            fun kg(size: String, key: String): BigDecimal? = node.get(size)?.get(key)?.takeIf { it.isNumber }?.decimalValue()
            return SizeClassRule(kg("SMALL", "maxKg"), kg("MEDIUM", "minKg"), kg("MEDIUM", "maxKg"), kg("LARGE", "minKg"))
        }
    }
}

object SizeClasses {
    const val SMALL = "SMALL"
    const val MEDIUM = "MEDIUM"
    const val LARGE = "LARGE"

    /** Sem peso: `MEDIUM` (padrão da semente). */
    fun classify(weightKg: BigDecimal?, rule: SizeClassRule): String = when {
        weightKg == null -> MEDIUM
        rule.smallMaxKg != null && weightKg < rule.smallMaxKg -> SMALL
        rule.largeMinKg != null && weightKg >= rule.largeMinKg -> LARGE
        else -> MEDIUM
    }

    /** Peso adulto de referência da raça: média de mínimo e máximo (ou o que existir). */
    fun breedAdultWeight(min: BigDecimal?, max: BigDecimal?): BigDecimal? = when {
        min != null && max != null -> (min + max).divide(BigDecimal(2), 3, RoundingMode.HALF_UP)
        else -> min ?: max
    }
}

/** Faixa de referência candidata (linha de `reference_range`). */
data class RangeRow(
    val id: java.util.UUID, val code: String, val ageGroup: String, val sizeClass: String?, val temperatureRoute: String?,
    val min: BigDecimal?, val max: BigDecimal?, val unit: String, val validated: Boolean,
)

object RangePicker {
    /** Entre as linhas de um grupo etário, a do porte pedido; senão a sem porte (padrão). */
    fun pick(rows: List<RangeRow>, sizeClass: String?): RangeRow? =
        rows.firstOrNull { sizeClass != null && it.sizeClass == sizeClass } ?: rows.firstOrNull { it.sizeClass == null }

    /** Ordem de busca de grupo etário: `YOUNG` cai para `ADULT`; `NEONATE` sem faixa não tem referência. */
    fun ageGroupsToTry(ageGroup: AgeGroup): List<AgeGroup> = when (ageGroup) {
        AgeGroup.NEONATE -> listOf(AgeGroup.NEONATE)
        AgeGroup.YOUNG -> listOf(AgeGroup.YOUNG, AgeGroup.ADULT)
        AgeGroup.ADULT -> listOf(AgeGroup.ADULT)
    }
}

object ReferenceRules {
    /** Limites inclusivos; lado ausente é aberto. */
    fun status(value: BigDecimal, min: BigDecimal?, max: BigDecimal?): String = when {
        min != null && value < min -> "BELOW"
        max != null && value > max -> "ABOVE"
        else -> "WITHIN"
    }
}

/** Limite rígido (`hard_limit`), já com a precedência espécie > global aplicada. */
data class HardLimitRow(
    val code: String, val min: BigDecimal?, val minExclusive: Boolean, val max: BigDecimal?, val unit: String, val divisors: List<Int>,
    /** Grandeza do limite (`WEIGHT`, `TEMPERATURE`...); define a precisão e a regra da sugestão (REV-04). */
    val quantity: String? = null,
)

object HardLimitRules {
    fun violates(value: BigDecimal, limit: HardLimitRow): Boolean {
        limit.min?.let { if (if (limit.minExclusive) value <= it else value < it) return true }
        limit.max?.let { if (value > it) return true }
        return false
    }

    /** Casas decimais da sugestão por grandeza (REV-04): peso 3; temperatura e TPC 1; FC e FR inteiras. Demais: 1. */
    fun precision(quantity: String?): Int = when (quantity) {
        "WEIGHT" -> 3
        "HEART_RATE", "RESPIRATORY_RATE" -> 0
        else -> 1
    }

    /** Peso: a sugestão precisa ficar a até 30% da pesagem anterior (REV-04). */
    private val WEIGHT_TOLERANCE = BigDecimal("0.30")

    /**
     * Sugestão de digitação (REV-04). Candidatos = `value / d` para cada divisor do catálogo, na precisão da grandeza, que caem no limite.
     * - Peso: só sugere com pesagem anterior ([previousValue]); escolhe o candidato mais próximo dela, dentro de ±30%. Sem pesagem anterior, `null`.
     * - Demais grandezas: o primeiro candidato (ordem dos divisores).
     */
    fun suggestion(value: BigDecimal, limit: HardLimitRow, previousValue: BigDecimal? = null): BigDecimal? {
        val scale = precision(limit.quantity)
        val candidates = limit.divisors.filter { it != 0 }
            .map { value.divide(BigDecimal(it), scale, RoundingMode.HALF_UP) }
            .filter { !violates(it, limit) }
        if (candidates.isEmpty()) return null
        if (limit.quantity != "WEIGHT") return candidates.first()
        if (previousValue == null || previousValue.signum() <= 0) return null
        val best = candidates.minByOrNull { (it - previousValue).abs() } ?: return null
        return if ((best - previousValue).abs().divide(previousValue, 6, RoundingMode.HALF_UP) <= WEIGHT_TOLERANCE) best else null
    }

    /** `FieldError` `HARD_LIMIT` (contratos §7.1) ou `null` se o valor está dentro do limite. */
    fun check(field: String, value: BigDecimal, limit: HardLimitRow, speciesLabel: String, previousValue: BigDecimal? = null): FieldError? {
        if (!violates(value, limit)) return null
        val range = when {
            limit.min != null && limit.max != null -> "aceito de ${Pt.number(limit.min)} a ${Pt.number(limit.max)}${Pt.unit(limit.unit)}"
            limit.max != null -> "aceito até ${Pt.number(limit.max)}${Pt.unit(limit.unit)}"
            else -> "aceito a partir de ${Pt.number(limit.min!!)}${Pt.unit(limit.unit)}"
        }
        val message = "Valor impossível para $speciesLabel ($range). Verifique a digitação."
        return FieldError(field, "HARD_LIMIT", message, value, limit.min, limit.max, limit.unit, suggestion(value, limit, previousValue))
    }
}

/** Formatação pt-BR de números e unidades SI. */
object Pt {
    fun number(value: BigDecimal): String = value.stripTrailingZeros().toPlainString().replace('.', ',')

    /** Unidade com espaço à frente (`" °C"`), ou vazio quando a unidade não tem rótulo (escore). */
    fun unit(unit: String): String = when (unit) {
        "degC" -> " °C"
        "percent" -> "%"
        "score" -> ""
        else -> " $unit"
    }
}

/** Um valor numérico do registro que a validação confronta com um limite rígido. */
data class LimitedValue(val quantity: String, val value: BigDecimal, val field: String)

object MeasurementRules {
    val TYPES = setOf("TEMPERATURE", "HEART_RATE", "RESPIRATORY_RATE", "BLOOD_PRESSURE", "CRT", "WEIGHT", "BCS", "HYDRATION", "BODY_MEASUREMENT")
    val CONTEXTS = setOf("REST", "POST_EXERCISE", "RESTRAINT_STRESS", "HOT_ENVIRONMENT", "POST_TRANSPORT")

    val SI_UNIT = mapOf(
        "TEMPERATURE" to "degC", "HEART_RATE" to "bpm", "RESPIRATORY_RATE" to "mpm", "BLOOD_PRESSURE" to "mmHg", "CRT" to "s",
        "WEIGHT" to "kg", "BCS" to "score", "HYDRATION" to "percent", "BODY_MEASUREMENT" to "cm",
    )

    val METHODS: Map<String, Set<String>> = mapOf(
        "TEMPERATURE" to setOf("RECTAL", "CLOACAL", "AURICULAR", "OTHER"),
        "HEART_RATE" to setOf("AUSCULTATION", "PULSE_PALPATION", "MONITOR"),
        "RESPIRATORY_RATE" to setOf("OBSERVATION", "AUSCULTATION"),
        "BLOOD_PRESSURE" to setOf("DOPPLER", "OSCILLOMETRIC"),
        "WEIGHT" to setOf("SCALE", "WEIGHT_TAPE", "VISUAL_ESTIMATE", "FORMULA"),
    )

    /** `method` é obrigatório nestes tipos (via de aferição e método de pesagem). */
    val METHOD_REQUIRED = setOf("TEMPERATURE", "WEIGHT")

    /** Vias de temperatura comparáveis com a faixa de referência (retal; cloacal em aves). */
    val COMPARABLE_ROUTES = setOf("RECTAL", "CLOACAL")

    val DETAIL_KEYS: Map<String, Set<String>> = mapOf(
        "TEMPERATURE" to setOf("ambientTemperatureC"),
        "HEART_RATE" to setOf("rhythm", "countSeconds", "rawCount"),
        "RESPIRATORY_RATE" to setOf("respiratoryPattern", "respiratoryNoise", "countSeconds", "rawCount"),
        "BLOOD_PRESSURE" to setOf("readings", "diastolic", "mean", "site", "limb", "cuffSizeCm", "position", "classification"),
        "CRT" to emptySet(),
        "WEIGHT" to setOf("weightFormulaCode", "inputs"),
        "BCS" to setOf("bcsScaleCode", "scaleMax"),
        "HYDRATION" to setOf("skinTurgor", "mucousMembranes", "crtSeconds", "enophthalmos", "suggestedPercent", "hydrationReferenceCode", "deficitMl"),
        "BODY_MEASUREMENT" to emptySet(),
    )

    private val ENUM_DETAILS: Map<String, Set<String>> = mapOf(
        "rhythm" to setOf("REGULAR", "IRREGULAR"),
        "respiratoryPattern" to setOf("NORMAL", "TACHYPNEA", "DYSPNEA", "ABDOMINAL", "OPEN_MOUTH", "PANTING"),
        "respiratoryNoise" to setOf("NONE", "STRIDOR", "STERTOR", "WHEEZE", "CRACKLES"),
        "site" to setOf("LIMB", "TAIL"),
        "skinTurgor" to setOf("NORMAL", "DECREASED", "MARKEDLY_DECREASED"),
        "mucousMembranes" to setOf("MOIST", "TACKY", "DRY"),
    )

    /** Média sistólica das leituras descartando a 1ª quando há ao menos 2 (modelo-dados §3.5, vet-clinical-rules). */
    fun meanSystolic(systolics: List<BigDecimal>, discardFirst: Boolean = true): BigDecimal? {
        val used = if (discardFirst && systolics.size >= 2) systolics.drop(1) else systolics
        if (used.isEmpty()) return null
        return used.fold(BigDecimal.ZERO) { a, b -> a + b }.divide(BigDecimal(used.size), 3, RoundingMode.HALF_UP)
    }

    /**
     * Validação de formato (HTTP 400): unidade SI, método do tipo, chaves e valores de `details`.
     * Não valida limites rígidos nem referências (isso depende do catálogo).
     */
    fun validateFormat(type: String, numericValue: BigDecimal?, unit: String?, method: String?, details: JsonNode?): List<FieldError> {
        val errors = ArrayList<FieldError>()
        val si = SI_UNIT[type] ?: return listOf(FieldError("type", "INVALID_VALUE", "Tipo de aferição inválido."))
        if (unit == null) errors += FieldError("unit", "REQUIRED", "Informe a unidade ($si).")
        else if (unit != si) errors += FieldError("unit", "INVALID_VALUE", "A unidade de $type deve ser $si (SI).", unit)

        val methods = METHODS[type]
        if (methods == null) {
            if (method != null) errors += FieldError("method", "NOT_ALLOWED", "Este tipo de aferição não tem método.", method)
        } else if (method == null) {
            if (type in METHOD_REQUIRED) errors += FieldError("method", "REQUIRED", "Informe o método (${methods.joinToString(", ")}).")
        } else if (method !in methods) {
            errors += FieldError("method", "INVALID_VALUE", "Método inválido. Aceitos: ${methods.joinToString(", ")}.", method)
        }

        if (type != "BLOOD_PRESSURE" && numericValue == null) errors += FieldError("numericValue", "REQUIRED", "Informe o valor.")

        val allowed = DETAIL_KEYS.getValue(type)
        val d = details
        if (d != null && !d.isObject) {
            errors += FieldError("details", "INVALID_FORMAT", "Deve ser um objeto.")
            return errors
        }
        d?.propertyNames()?.forEach { if (it !in allowed) errors += FieldError("details.$it", "UNKNOWN_FIELD", "Campo desconhecido para $type.") }
        d?.let { node ->
            for ((key, values) in ENUM_DETAILS) {
                val v = node.get(key) ?: continue
                if (key !in allowed || v.isNull) continue
                if (!v.isString || v.stringValue() !in values) errors += FieldError("details.$key", "INVALID_VALUE", "Valor inválido. Aceitos: ${values.joinToString(", ")}.")
            }
            node.get("ambientTemperatureC")?.let { if (!it.isNull && !it.isNumber) errors += FieldError("details.ambientTemperatureC", "INVALID_FORMAT", "Deve ser um número.") }
            node.get("crtSeconds")?.let { if (!it.isNull && !it.isNumber) errors += FieldError("details.crtSeconds", "INVALID_FORMAT", "Deve ser um número.") }
        }
        when (type) {
            "BLOOD_PRESSURE" -> errors += validateBloodPressure(d)
            // REV-02: nenhum sinal é obrigatório ("não avaliado" = chave ausente ou nula); só o tipo é validado.
            "HYDRATION" -> d?.get("enophthalmos")?.let { if (!it.isNull && !it.isBoolean) errors += FieldError("details.enophthalmos", "INVALID_FORMAT", "Deve ser verdadeiro ou falso.") }
            "WEIGHT" -> if (method == "FORMULA") {
                if (d?.get("weightFormulaCode")?.isString != true) errors += FieldError("details.weightFormulaCode", "REQUIRED", "Informe a fórmula usada.")
                val inputs = d?.get("inputs")
                for (k in listOf("HEART_GIRTH", "BODY_LENGTH")) {
                    if (inputs == null || !inputs.has(k) || !inputs.get(k).isNumber) errors += FieldError("details.inputs.$k", "REQUIRED", "Informe a medida usada na fórmula.")
                }
            }
        }
        return errors
    }

    private fun validateBloodPressure(d: JsonNode?): List<FieldError> {
        val errors = ArrayList<FieldError>()
        val readings = d?.get("readings")
        if (readings == null || !readings.isArray || readings.size() == 0) {
            errors += FieldError("details.readings", "REQUIRED", "Informe ao menos uma leitura de pressão.")
        } else {
            readings.forEachIndexed { i, r ->
                if (!r.isObject || r.get("systolic")?.isNumber != true) errors += FieldError("details.readings[$i].systolic", "REQUIRED", "Informe a pressão sistólica.")
                for (k in listOf("diastolic", "mean")) r.get(k)?.let { if (!it.isNull && !it.isNumber) errors += FieldError("details.readings[$i].$k", "INVALID_FORMAT", "Deve ser um número.") }
            }
        }
        if (d?.get("site")?.isString != true) errors += FieldError("details.site", "REQUIRED", "Informe o local da medida (LIMB ou TAIL).")
        return errors
    }

    /** Valores que a aferição alimenta e que têm limite rígido (modelo-dados §3.5, "Grandezas alimentadas"). */
    fun limitedValues(type: String, numericValue: BigDecimal?, details: JsonNode?): List<LimitedValue> {
        val out = ArrayList<LimitedValue>()
        fun num(node: JsonNode?): BigDecimal? = node?.takeIf { it.isNumber }?.decimalValue()
        when (type) {
            "TEMPERATURE" -> {
                numericValue?.let { out += LimitedValue("TEMPERATURE", it, "numericValue") }
                num(details?.get("ambientTemperatureC"))?.let { out += LimitedValue("AMBIENT_TEMPERATURE", it, "details.ambientTemperatureC") }
            }
            "HEART_RATE" -> numericValue?.let { out += LimitedValue("HEART_RATE", it, "numericValue") }
            "RESPIRATORY_RATE" -> numericValue?.let { out += LimitedValue("RESPIRATORY_RATE", it, "numericValue") }
            "CRT" -> numericValue?.let { out += LimitedValue("CRT", it, "numericValue") }
            "WEIGHT" -> numericValue?.let { out += LimitedValue("WEIGHT", it, "numericValue") }
            "BODY_MEASUREMENT" -> numericValue?.let { out += LimitedValue("BODY_MEASUREMENT", it, "numericValue") }
            "HYDRATION" -> {
                numericValue?.let { out += LimitedValue("HYDRATION_PERCENT", it, "numericValue") }
                num(details?.get("crtSeconds"))?.let { out += LimitedValue("CRT", it, "details.crtSeconds") }
            }
            "BLOOD_PRESSURE" -> {
                details?.get("readings")?.forEachIndexed { i, r ->
                    num(r.get("systolic"))?.let { out += LimitedValue("SYSTOLIC_BP", it, "details.readings[$i].systolic") }
                    num(r.get("diastolic"))?.let { out += LimitedValue("DIASTOLIC_BP", it, "details.readings[$i].diastolic") }
                    num(r.get("mean"))?.let { out += LimitedValue("MEAN_BP", it, "details.readings[$i].mean") }
                }
                num(details?.get("diastolic"))?.let { out += LimitedValue("DIASTOLIC_BP", it, "details.diastolic") }
                num(details?.get("mean"))?.let { out += LimitedValue("MEAN_BP", it, "details.mean") }
            }
        }
        return out
    }

    /** `numericValue` com no máximo 3 casas decimais (coluna NUMERIC(10,3)). */
    fun normalize(value: BigDecimal): BigDecimal = value.setScale(3, RoundingMode.HALF_UP)
}

/** Escala de ECC da espécie (`bcs_scale`). */
data class BcsScaleRow(
    val id: java.util.UUID, val code: String, val min: BigDecimal, val max: BigDecimal, val step: BigDecimal,
    val idealMin: BigDecimal, val idealMax: BigDecimal, val validated: Boolean,
)

object BcsRules {
    /** Fora de `min..max` → `OUT_OF_RANGE` (422, limite da escala); fora do passo → `INVALID_VALUE` (400). */
    fun outOfRange(value: BigDecimal, scale: BcsScaleRow): Boolean = value < scale.min || value > scale.max

    fun offStep(value: BigDecimal, scale: BcsScaleRow): Boolean =
        scale.step.signum() > 0 && (value - scale.min).remainder(scale.step).signum() != 0
}

/** Faixa de hidratação (`hydration_reference`) com a regra de sinais da semente. */
data class HydrationRef(val code: String, val minPercent: BigDecimal, val maxPercent: BigDecimal?, val rule: JsonNode?)

data class HydrationSigns(val skinTurgor: String?, val mucousMembranes: String?, val enophthalmos: Boolean?, val crtSeconds: BigDecimal?)

object HydrationRules {
    /**
     * Sugere a faixa pelos sinais (VET-25, REV-03). Todos os critérios da regra precisam ser atendidos e só valem sinais avaliados:
     * sinal ausente ("não avaliado") nunca casa; faixa com critério de TPC (`crtMinSeconds` ou `crtMaxSeconds`) exige TPC medido.
     * A faixa de choque (`rule` nulo) nunca é sugerida. Entre as que casam vence a mais grave; se nada casar, não há sugestão.
     */
    fun suggest(signs: HydrationSigns, refs: List<HydrationRef>): HydrationRef? =
        refs.filter { it.rule != null && it.rule.isObject && matches(signs, it.rule) }.maxByOrNull { it.minPercent }

    private fun matches(s: HydrationSigns, rule: JsonNode): Boolean {
        rule.get("mucousMembranes")?.let { if (s.mucousMembranes == null || s.mucousMembranes != it.stringValue()) return false }
        rule.get("skinTurgor")?.let { if (s.skinTurgor == null || s.skinTurgor != it.stringValue()) return false }
        rule.get("enophthalmos")?.let { if (s.enophthalmos == null || s.enophthalmos != it.booleanValue()) return false }
        val crt = s.crtSeconds
        rule.get("crtMaxSeconds")?.let { if (crt == null || crt > it.decimalValue()) return false }
        rule.get("crtMinSeconds")?.let { if (crt == null || crt < it.decimalValue()) return false }
        return true
    }

    /** Percentual sugerido (REV-03): 0 na faixa que começa em 0 (sem desidratação detectável); nas demais, o ponto médio da faixa. */
    fun suggestedPercent(ref: HydrationRef): BigDecimal = when {
        ref.minPercent.signum() == 0 -> BigDecimal.ZERO
        ref.maxPercent == null -> ref.minPercent
        else -> (ref.minPercent + ref.maxPercent).divide(BigDecimal(2), 1, RoundingMode.HALF_UP)
    }

    /** Déficit (mL) = peso (kg) × % × 10 (informativo); sem percentual positivo não há déficit (REV-03). */
    fun deficitMl(weightKg: BigDecimal?, percent: BigDecimal?): BigDecimal? =
        if (weightKg == null || percent == null || percent.signum() <= 0) null else (weightKg * percent * BigDecimal(10)).setScale(0, RoundingMode.HALF_UP)
}

/** Validação de `answers` contra as `sections` do modelo de anamnese (contratos §7.1 E5). */
object AnamnesisRules {
    private val TYPES = setOf("TEXT", "SELECT", "MULTISELECT", "NUMBER", "BOOLEAN")

    fun validate(sections: JsonNode, answers: JsonNode): List<FieldError> {
        val errors = ArrayList<FieldError>()
        if (!answers.isObject) return listOf(FieldError("answers", "INVALID_FORMAT", "Deve ser um objeto { seção: { campo: valor } }."))
        val known = HashMap<String, JsonNode>()
        sections.forEach { s -> known[s.get("code").stringValue()] = s }
        for (sectionCode in answers.propertyNames()) {
            val section = known[sectionCode]
            val sectionAnswers = answers.get(sectionCode)
            if (section == null) { errors += FieldError("answers.$sectionCode", "UNKNOWN_FIELD", "Seção desconhecida no modelo."); continue }
            if (!sectionAnswers.isObject) { errors += FieldError("answers.$sectionCode", "INVALID_FORMAT", "Deve ser um objeto."); continue }
            val fields = section.get("fields").associateBy { it.get("code").stringValue() }
            for (fieldCode in sectionAnswers.propertyNames()) {
                val def = fields[fieldCode]
                if (def == null) { errors += FieldError("answers.$sectionCode.$fieldCode", "UNKNOWN_FIELD", "Campo desconhecido no modelo."); continue }
                errors += validateField("answers.$sectionCode.$fieldCode", def, sectionAnswers.get(fieldCode))
            }
        }
        known.values.forEach { section ->
            val sectionAnswers = answers.get(section.get("code").stringValue())
            section.get("fields").forEach { def ->
                if (def.get("required")?.booleanValue() == true) {
                    val v = sectionAnswers?.get(def.get("code").stringValue())
                    if (v == null || v.isNull || (v.isString && v.stringValue().isBlank())) {
                        errors += FieldError("answers.${section.get("code").stringValue()}.${def.get("code").stringValue()}", "REQUIRED", "Campo obrigatório.")
                    }
                }
            }
        }
        return errors
    }

    private fun validateField(path: String, def: JsonNode, value: JsonNode): List<FieldError> {
        if (value.isNull) return emptyList()
        val type = def.get("type")?.stringValue()
        val options = def.get("options")?.map { it.stringValue() } ?: emptyList()
        fun bad(code: String, msg: String) = listOf(FieldError(path, code, msg))
        return when (type) {
            "TEXT" -> if (value.isString) emptyList() else bad("INVALID_FORMAT", "Deve ser um texto.")
            "NUMBER" -> if (value.isNumber) emptyList() else bad("INVALID_FORMAT", "Deve ser um número.")
            "BOOLEAN" -> if (value.isBoolean) emptyList() else bad("INVALID_FORMAT", "Deve ser verdadeiro ou falso.")
            "SELECT" -> when {
                !value.isString -> bad("INVALID_FORMAT", "Deve ser uma das opções.")
                value.stringValue() !in options -> bad("INVALID_OPTION", "Opção inválida.")
                else -> emptyList()
            }
            "MULTISELECT" -> when {
                !value.isArray -> bad("INVALID_FORMAT", "Deve ser uma lista de opções.")
                value.any { !it.isString || it.stringValue() !in options } -> bad("INVALID_OPTION", "Há opção inválida na lista.")
                else -> emptyList()
            }
            else -> if (type in TYPES) emptyList() else bad("INVALID_FORMAT", "Tipo de campo desconhecido no modelo.")
        }
    }
}
