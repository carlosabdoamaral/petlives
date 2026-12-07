package com.carlosamaral.petlives.alerts.domain

import java.math.BigDecimal
import java.math.RoundingMode
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import java.util.UUID
import tools.jackson.databind.JsonNode

/*
 * Avaliadores do motor de alertas (puros, sem Spring nem banco). Os limiares, as listas de grupos etários, as vias, os
 * contextos e a prioridade vêm do `alert_rule.params` lido do banco (regra de ouro 6): nenhum valor clínico mora aqui.
 */

enum class Severity(val rank: Int) { INFO(1), WARNING(2), CRITICAL(3) }

/** Linha ativa de `alert_rule`. */
data class RuleDef(
    val id: UUID, val code: String, val version: Int, val type: String, val severity: Severity, val speciesId: UUID?,
    val quantity: String?, val params: JsonNode, val description: String, val validated: Boolean,
) {
    /** `NUMERIC` (padrão), `COMPOSITE` ou `CATEGORICAL` (`params.kind`, ADR-018). */
    val kind: String get() = params.get("kind")?.takeIf { it.isString }?.stringValue() ?: "NUMERIC"
    val priorityHigh: Boolean get() = params.get("priority")?.stringValue() == "HIGH"

    /** Códigos das regras que esta substitui quando as duas disparam para o mesmo sujeito ou atendimento (REV-11). */
    val supersedes: List<String> get() = Params.strings(params.get("supersedes")) ?: emptyList()
}

object Params {
    fun strings(node: JsonNode?): List<String>? =
        if (node == null || node.isNull || !node.isArray) null else node.map { it.stringValue() }

    fun decimal(node: JsonNode?): BigDecimal? = node?.takeIf { it.isNumber }?.decimalValue()
    fun int(node: JsonNode?): Int? = node?.takeIf { it.isNumber }?.intValue()
    fun bool(node: JsonNode?): Boolean? = node?.takeIf { it.isBoolean }?.booleanValue()
}

object Operators {
    fun test(operator: String?, value: BigDecimal, threshold: BigDecimal): Boolean = when (operator) {
        ">" -> value > threshold
        ">=" -> value >= threshold
        "<" -> value < threshold
        "<=" -> value <= threshold
        "==" -> value.compareTo(threshold) == 0
        else -> false
    }
}

/** Fatos de uma aferição gravada, lidos da tabela `measurement` e do cadastro do animal. */
data class MeasurementFact(
    val measurementId: UUID,
    val animalId: UUID,
    val speciesId: UUID,
    val speciesCode: String,
    val brachycephalic: Boolean,
    val ageGroup: String,
    val referenceStatus: String,
    val type: String,
    val method: String?,
    val context: String,
    val numericValue: BigDecimal?,
    val details: JsonNode?,
    val bcsScaleCode: String?,
) {
    /** Valor da grandeza alimentada por esta aferição (modelo-dados §3.5), ou `null` quando ela não a alimenta. */
    fun valueOf(quantity: String, params: JsonNode? = null): BigDecimal? = when (quantity) {
        "TEMPERATURE" -> numericValue.takeIf { type == "TEMPERATURE" }
        "HEART_RATE" -> numericValue.takeIf { type == "HEART_RATE" }
        "RESPIRATORY_RATE" -> numericValue.takeIf { type == "RESPIRATORY_RATE" }
        "WEIGHT" -> numericValue.takeIf { type == "WEIGHT" }
        "BCS" -> numericValue.takeIf { type == "BCS" }
        "HYDRATION_PERCENT" -> numericValue.takeIf { type == "HYDRATION" }
        "BODY_MEASUREMENT" -> numericValue.takeIf { type == "BODY_MEASUREMENT" }
        // REV-18: o alerta de TPC vem só da aferição CRT; o TPC da hidratação não entra aqui (ver [hydrationCrt]).
        "CRT" -> numericValue.takeIf { type == "CRT" }
        "SYSTOLIC_BP" -> if (type != "BLOOD_PRESSURE") null else systolic(params)
        "DIASTOLIC_BP" -> if (type != "BLOOD_PRESSURE") null else bpField("diastolic")
        "MEAN_BP" -> if (type != "BLOOD_PRESSURE") null else bpField("mean")
        else -> null
    }

    /**
     * TPC informado na hidratação (`details.crtSeconds`). Não gera alerta de TPC (REV-18); só alimenta a composta COLICA-EQU-01
     * quando o atendimento não tem aferição CRT.
     */
    fun hydrationCrt(): BigDecimal? = if (type == "HYDRATION") Params.decimal(details?.get("crtSeconds")) else null

    /** Grandezas que esta aferição alimenta (inclui o TPC da hidratação, que só vale para a composta). */
    fun fedQuantities(): List<String> =
        FED.filter { valueOf(it) != null || (it == "CRT" && hydrationCrt() != null) }

    /** Leituras sistólicas efetivamente usadas na média (depois de descartar a 1ª, se a regra manda); `null` fora da pressão ou sem leituras. */
    fun systolicReadingsUsed(params: JsonNode?): Int? {
        if (type != "BLOOD_PRESSURE") return null
        val readings = details?.get("readings")?.mapNotNull { Params.decimal(it.get("systolic")) } ?: emptyList()
        if (readings.isEmpty()) return null
        val discardFirst = Params.bool(params?.get("discardFirstReading")) ?: false
        return if (discardFirst && readings.size >= 2) readings.size - 1 else readings.size
    }

    private companion object {
        val FED = listOf(
            "TEMPERATURE", "HEART_RATE", "RESPIRATORY_RATE", "WEIGHT", "BCS", "HYDRATION_PERCENT", "BODY_MEASUREMENT", "CRT", "SYSTOLIC_BP", "DIASTOLIC_BP", "MEAN_BP",
        )
    }

    private fun systolic(params: JsonNode?): BigDecimal? {
        val readings = details?.get("readings")?.mapNotNull { Params.decimal(it.get("systolic")) } ?: emptyList()
        if (readings.isEmpty()) return numericValue
        val useMean = Params.bool(params?.get("useMeanOfReadings")) ?: true
        val discardFirst = Params.bool(params?.get("discardFirstReading")) ?: false
        if (!useMean) return readings.last()
        val used = if (discardFirst && readings.size >= 2) readings.drop(1) else readings
        return used.fold(BigDecimal.ZERO) { a, b -> a + b }.divide(BigDecimal(used.size), 3, RoundingMode.HALF_UP)
    }

    private fun bpField(key: String): BigDecimal? {
        val values = details?.get("readings")?.mapNotNull { Params.decimal(it.get(key)) } ?: emptyList()
        if (values.isNotEmpty()) return values.fold(BigDecimal.ZERO) { a, b -> a + b }.divide(BigDecimal(values.size), 3, RoundingMode.HALF_UP)
        return Params.decimal(details?.get(key))
    }
}

/** Disparo de uma regra de faixa ou categórica para uma aferição. */
data class RangeHit(
    val rule: RuleDef,
    val groupKey: String,
    val observed: BigDecimal?,
    val effective: Severity,
    val downgraded: Boolean,
    /** Texto do valor categórico (rótulo do campo e do valor) quando a regra é `CATEGORICAL`. */
    val categorical: Pair<String, String>? = null,
)

object RangeEvaluator {

    /** Avalia as regras `RANGE` não compostas contra a aferição; devolve todos os disparos (antes da substituição). */
    fun evaluate(rules: List<RuleDef>, fact: MeasurementFact): List<RangeHit> = rules.mapNotNull { evaluateOne(it, fact) }

    fun evaluateOne(rule: RuleDef, fact: MeasurementFact): RangeHit? {
        if (rule.type != "RANGE" || rule.kind == "COMPOSITE") return null
        if (rule.speciesId != null && rule.speciesId != fact.speciesId) return null
        if (Params.strings(rule.params.get("excludeSpecies"))?.contains(fact.speciesCode) == true) return null
        Params.strings(rule.params.get("ageGroups"))?.let { if (fact.ageGroup !in it) return null }
        if (rule.params.get("breedFlag")?.stringValue() == "brachycephalic" && !fact.brachycephalic) return null
        val quantity = rule.quantity ?: return null

        var categorical: Pair<String, String>? = null
        var observed: BigDecimal? = null
        if (rule.kind == "CATEGORICAL") {
            if (quantity != "RESPIRATORY_PATTERN" || fact.type != "RESPIRATORY_RATE") return null
            categorical = categoricalMatch(rule.params, fact.details) ?: return null
        } else {
            val value = fact.valueOf(quantity, rule.params) ?: return null
            observed = value
            if (quantity == "TEMPERATURE") {
                // Via auricular/outra: nenhuma regra de temperatura dispara (VET-04).
                if (fact.referenceStatus == "NOT_COMPARABLE") return null
                Params.strings(rule.params.get("temperatureRoutes"))?.let { if (fact.method !in it) return null }
            }
            rule.params.get("scaleCode")?.stringValue()?.let { if (it != fact.bcsScaleCode) return null }
            when (rule.params.get("comparison")?.stringValue()) {
                "ABOVE_REFERENCE" -> if (fact.referenceStatus != "ABOVE") return null
                "BELOW_REFERENCE" -> if (fact.referenceStatus != "BELOW") return null
                else -> {
                    val threshold = Params.decimal(rule.params.get("threshold")) ?: return null
                    if (!Operators.test(rule.params.get("operator")?.stringValue(), value, threshold)) return null
                    Params.decimal(rule.params.get("below"))?.let { if (value >= it) return null }
                    Params.decimal(rule.params.get("above"))?.let { if (value <= it) return null }
                }
            }
        }
        val (effective, downgraded) = effectiveSeverity(rule, fact.context)
        return RangeHit(rule, quantity, observed, effective, downgraded, categorical)
    }

    /** Rebaixamento por contexto da aferição (VET-02): só diminui, nunca eleva. */
    fun effectiveSeverity(rule: RuleDef, context: String): Pair<Severity, Boolean> {
        val down = rule.params.get("downgradeToOnContext")
        if (down != null && down.isObject) {
            val contexts = Params.strings(down.get("contexts")) ?: emptyList()
            val target = down.get("severity")?.stringValue()?.let { s -> Severity.entries.firstOrNull { it.name == s } }
            if (target != null && context in contexts && target.rank < rule.severity.rank) return target to true
        }
        return rule.severity to false
    }

    private fun categoricalMatch(params: JsonNode, details: JsonNode?): Pair<String, String>? {
        val anyOf = params.get("anyOf") ?: return null
        for (cond in anyOf) {
            val field = cond.get("field")?.stringValue() ?: continue
            val actual = details?.get(field)?.takeIf { it.isString }?.stringValue() ?: continue
            if (Params.strings(cond.get("values"))?.contains(actual) == true) return field to actual
        }
        return null
    }
}

object Substitution {
    /**
     * Substituição (ADR-018): por grupo (grandeza), só o disparo de maior severidade EFETIVA; no empate vence
     * `priority=HIGH` (regras de raça); persistindo o empate, o menor código (determinístico).
     */
    fun pick(hits: List<RangeHit>): List<RangeHit> =
        hits.groupBy { it.groupKey }.values.map { group ->
            group.sortedWith(
                compareByDescending<RangeHit> { it.effective.rank }
                    .thenByDescending { it.rule.priorityHigh }
                    .thenBy { it.rule.code },
            ).first()
        }.sortedBy { it.rule.code }
}

/** Regras `COMPOSITE` de atendimento (ex.: cólica equina: FC > 60 e TPC ≥ 3 s no mesmo atendimento). */
object CompositeEvaluator {
    fun isClinical(rule: RuleDef): Boolean = rule.kind == "COMPOSITE" && rule.params.get("all")?.isArray == true

    /** @param values último valor vigente de cada grandeza no atendimento */
    fun matches(rule: RuleDef, speciesId: UUID, ageGroup: String, values: Map<String, BigDecimal>): Boolean {
        if (!isClinical(rule)) return false
        if (rule.speciesId != null && rule.speciesId != speciesId) return false
        Params.strings(rule.params.get("ageGroups"))?.let { if (ageGroup !in it) return false }
        return rule.params.get("all").all { cond ->
            val q = cond.get("quantity")?.stringValue() ?: return false
            val threshold = Params.decimal(cond.get("threshold")) ?: return false
            val v = values[q] ?: return false
            Operators.test(cond.get("operator")?.stringValue(), v, threshold)
        }
    }

    fun quantities(rule: RuleDef): List<String> = rule.params.get("all")?.mapNotNull { it.get("quantity")?.stringValue() } ?: emptyList()
}

/** Regras de ambiente: índice (COMPOSITE com limiar) e itens críticos (CATEGORICAL). */
object EnvironmentEvaluator {
    fun indexHit(rule: RuleDef, indexScore: BigDecimal?): Boolean {
        if (rule.quantity != "ENVIRONMENT_INDEX" || indexScore == null) return false
        val threshold = Params.decimal(rule.params.get("threshold")) ?: return false
        return Operators.test(rule.params.get("operator")?.stringValue(), indexScore, threshold)
    }

    /** Códigos de item que a regra considera e cujo conceito é o `value` da regra (ex.: INADEQUATE). */
    fun itemHits(rule: RuleDef, ratings: Map<String, String>): List<String> {
        if (rule.quantity != "ENVIRONMENT_ITEM") return emptyList()
        val codes = Params.strings(rule.params.get("anyItemCodes")) ?: return emptyList()
        val value = rule.params.get("value")?.stringValue() ?: return emptyList()
        return codes.filter { ratings[it] == value }
    }
}

data class WeightPoint(val id: UUID, val value: BigDecimal, val method: String?, val at: Instant)

data class TrendHit(val lossPercent: BigDecimal, val baseline: WeightPoint, val elapsedDays: Long)

object TrendEvaluator {
    /**
     * Perda de peso (VET-05): compara o peso novo com o MAIOR peso da janela, exige `minMeasurements` pesagens,
     * só do mesmo método quando `sameMethodOnly`, nunca estimativa visual (`excludeMethods`) nem grupos excluídos.
     * `daysSinceParturition` (quando a regra tem `excludeDaysAfterParturition`) vem do módulo de reprodução; nulo = ignorar.
     * `lastParturitionAt` = último parto ou aborto vigente até a nova pesagem (REV-06): pesagem anterior a ele nunca é base
     * para uma pesagem posterior a ele (a perda do periparto é fisiológica).
     */
    fun evaluate(
        params: JsonNode, newPoint: WeightPoint, ageGroup: String, history: List<WeightPoint>, daysSinceParturition: Long? = null,
        lastParturitionAt: Instant? = null,
    ): TrendHit? {
        val excludedMethods = Params.strings(params.get("excludeMethods")) ?: emptyList()
        if (newPoint.method in excludedMethods) return null
        if (ageGroup in (Params.strings(params.get("excludeAgeGroups")) ?: emptyList())) return null
        Params.int(params.get("excludeDaysAfterParturition"))?.let { if (daysSinceParturition != null && daysSinceParturition <= it) return null }
        val windowDays = Params.int(params.get("windowDays")) ?: return null
        val lossPercent = Params.decimal(params.get("lossPercent")) ?: return null
        val sameMethod = Params.bool(params.get("sameMethodOnly")) ?: false
        val minMeasurements = Params.int(params.get("minMeasurements")) ?: 2
        val from = newPoint.at.minus(Duration.ofDays(windowDays.toLong()))
        val candidates = history.filter {
            it.id != newPoint.id && !it.at.isBefore(from) && !it.at.isAfter(newPoint.at) &&
                it.method !in excludedMethods && (!sameMethod || it.method == newPoint.method) &&
                (lastParturitionAt == null || newPoint.at.isBefore(lastParturitionAt) || !it.at.isBefore(lastParturitionAt))
        }
        if (candidates.size + 1 < minMeasurements) return null
        val baseline = candidates.maxByOrNull { it.value } ?: return null
        if (baseline.value.signum() <= 0) return null
        val loss = (baseline.value - newPoint.value).multiply(BigDecimal(100)).divide(baseline.value, 4, RoundingMode.HALF_UP)
        if (loss < lossPercent) return null
        Params.decimal(params.get("below"))?.let { if (loss >= it) return null }
        val elapsed = ChronoUnit.DAYS.between(baseline.at, newPoint.at).coerceAtLeast(1)
        return TrendHit(loss, baseline, elapsed)
    }
}

enum class ScheduleKind { BEFORE, AFTER, HOURS }

/** Resultado de cruzar uma regra SCHEDULE com um candidato numa data. */
data class ScheduleDecision(val trigger: Boolean, val kind: ScheduleKind, val daysUntil: Long?)

object ScheduleMath {
    fun event(params: JsonNode): String? = params.get("event")?.stringValue()

    fun kind(params: JsonNode): ScheduleKind? = when {
        params.has("hoursAfterScheduled") -> ScheduleKind.HOURS
        params.has("daysBeforeSource") || params.has("defaultDaysBefore") || params.has("daysBefore") -> ScheduleKind.BEFORE
        params.has("daysAfter") || params.has("daysAfterSource") -> ScheduleKind.AFTER
        else -> null
    }

    fun daysBefore(params: JsonNode, sourceValues: Map<String, Number>): Int? =
        Params.int(params.get("daysBefore"))
            ?: params.get("daysBeforeSource")?.stringValue()?.let { sourceValues[it]?.toInt() }
            ?: Params.int(params.get("defaultDaysBefore"))

    fun daysAfter(params: JsonNode, sourceValues: Map<String, Number>): Int? =
        Params.int(params.get("daysAfter")) ?: params.get("daysAfterSource")?.stringValue()?.let { sourceValues[it]?.toInt() }

    /**
     * ANTES: dispara de `due − N` até `due` (depois do prazo vale a regra "depois"); DEPOIS: a partir de `due + N`;
     * HORAS: a partir de `scheduledAt + h`.
     */
    fun decide(params: JsonNode, sourceValues: Map<String, Number>, dueDate: LocalDate?, scheduledAt: Instant?, today: LocalDate, asOf: Instant): ScheduleDecision? {
        val kind = kind(params) ?: return null
        val until = dueDate?.let { ChronoUnit.DAYS.between(today, it) }
        return when (kind) {
            ScheduleKind.BEFORE -> {
                val n = daysBefore(params, sourceValues)
                ScheduleDecision(n != null && until != null && until >= 0 && until <= n, kind, until)
            }
            ScheduleKind.AFTER -> {
                val n = daysAfter(params, sourceValues)
                ScheduleDecision(n != null && dueDate != null && !today.isBefore(dueDate.plusDays(n.toLong())), kind, until)
            }
            ScheduleKind.HOURS -> {
                val h = Params.int(params.get("hoursAfterScheduled"))
                ScheduleDecision(h != null && scheduledAt != null && !asOf.isBefore(scheduledAt.plus(Duration.ofHours(h.toLong()))), kind, until)
            }
        }
    }
}

object DedupKeys {
    fun range(ruleCode: String, measurementId: UUID) = "R:$ruleCode:M:$measurementId"
    fun encounter(ruleCode: String, encounterId: UUID) = "R:$ruleCode:E:$encounterId"
    fun environment(ruleCode: String, assessmentId: UUID) = "R:$ruleCode:EA:$assessmentId"
    fun trend(ruleCode: String, animalId: UUID) = "T:$ruleCode:A:$animalId"
    fun schedule(ruleCode: String, subjectId: UUID, scheduledAt: Instant? = null): String =
        "S:$ruleCode:$subjectId" + (scheduledAt?.let { ":${it.truncatedTo(ChronoUnit.SECONDS)}" } ?: "")

    /** Prefixo que casa todas as chaves de um sujeito (`S:<regra>:<sujeito>` com ou sem `scheduledAt`). */
    fun schedulePrefix(ruleCode: String, subjectId: UUID) = "S:$ruleCode:$subjectId"
}

object AlertStates {
    val ACTIVE = setOf("OPEN", "ACKNOWLEDGED")
    fun canAcknowledge(state: String) = state == "OPEN"
    fun canClose(state: String) = state in ACTIVE
}
