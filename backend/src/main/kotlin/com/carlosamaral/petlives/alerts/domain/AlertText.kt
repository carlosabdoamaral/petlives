package com.carlosamaral.petlives.alerts.domain

import java.math.BigDecimal
import java.time.LocalDate
import java.time.format.DateTimeFormatter

/** Textos de `alert.summary` (pt-BR, sem dados pessoais), renderizados no disparo. */
object AlertText {
    private val dateFormat = DateTimeFormatter.ofPattern("dd/MM/yyyy")

    private val QUANTITY_LABEL = mapOf(
        "TEMPERATURE" to "temperatura", "HEART_RATE" to "frequência cardíaca", "RESPIRATORY_RATE" to "frequência respiratória",
        "SYSTOLIC_BP" to "pressão sistólica", "DIASTOLIC_BP" to "pressão diastólica", "MEAN_BP" to "pressão média",
        "CRT" to "tempo de preenchimento capilar", "WEIGHT" to "peso", "BCS" to "escore de condição corporal (ECC)",
        "HYDRATION_PERCENT" to "desidratação", "BODY_MEASUREMENT" to "medida corporal",
    )

    private val QUANTITY_UNIT = mapOf(
        "TEMPERATURE" to " °C", "HEART_RATE" to " bpm", "RESPIRATORY_RATE" to " mpm", "SYSTOLIC_BP" to " mmHg", "DIASTOLIC_BP" to " mmHg",
        "MEAN_BP" to " mmHg", "CRT" to " s", "WEIGHT" to " kg", "BCS" to "", "HYDRATION_PERCENT" to "%", "BODY_MEASUREMENT" to " cm",
    )

    private val CATEGORY_LABEL = mapOf(
        "respiratoryPattern" to "padrão respiratório", "respiratoryNoise" to "ruído respiratório",
    )

    private val VALUE_LABEL = mapOf(
        "DYSPNEA" to "dispneia", "ABDOMINAL" to "respiração abdominal", "OPEN_MOUTH" to "respiração de boca aberta",
        "STRIDOR" to "estridor", "STERTOR" to "estertor", "WHEEZE" to "sibilo", "CRACKLES" to "crepitação",
        "TACHYPNEA" to "taquipneia", "PANTING" to "ofegação",
    )

    fun number(value: BigDecimal): String = value.stripTrailingZeros().toPlainString().replace('.', ',')

    fun quantityValue(quantity: String, value: BigDecimal): String =
        "${QUANTITY_LABEL[quantity] ?: quantity.lowercase()} ${number(value)}${QUANTITY_UNIT[quantity] ?: ""}"

    fun range(quantity: String, value: BigDecimal): String = quantityValue(quantity, value)

    fun categorical(field: String, value: String): String =
        "${CATEGORY_LABEL[field] ?: field}: ${VALUE_LABEL[value] ?: value.lowercase()}"

    fun composite(parts: List<Pair<String, BigDecimal>>): String =
        "múltiplos sinais no mesmo atendimento: " + parts.joinToString("; ") { quantityValue(it.first, it.second) }

    fun trend(lossPercent: BigDecimal, elapsedDays: Long): String =
        "perda de peso de ${number(lossPercent.setScale(1, java.math.RoundingMode.HALF_UP))}% em $elapsedDays ${plural(elapsedDays, "dia", "dias")}"

    fun environmentIndex(index: BigDecimal, threshold: BigDecimal): String =
        "índice da avaliação ambiental ${number(index)} (abaixo de ${number(threshold)})"

    fun environmentItems(labels: List<String>): String = "itens críticos inadequados: ${labels.joinToString(", ")}"

    fun schedule(
        event: String, kind: ScheduleKind, context: Map<String, Any?>, dueDate: LocalDate?, today: LocalDate, scheduledLocal: String?,
    ): String {
        val date = dueDate?.format(dateFormat)
        val until = dueDate?.let { java.time.temporal.ChronoUnit.DAYS.between(today, it) }
        val late = dueDate?.let { java.time.temporal.ChronoUnit.DAYS.between(it, today) }
        val text = when (event) {
            "VACCINE_NEXT_DOSE_DUE" -> {
                val name = listOfNotNull(context["vaccineName"] as? String, (context["doseLabel"] as? String)?.let { "($it)" }).joinToString(" ")
                    .ifBlank { "" }
                val subject = if (name.isBlank()) "vacina" else "vacina $name"
                if (kind == ScheduleKind.BEFORE) "$subject ${dueIn(until)} ($date)" else "$subject atrasada há $late ${plural(late ?: 0, "dia", "dias")} (prevista para $date)"
            }
            "EXPECTED_PARTURITION" ->
                if (kind == ScheduleKind.BEFORE) "parto previsto ${inDays(until)} ($date)"
                else "parto previsto para $date sem registro ($late ${plural(late ?: 0, "dia", "dias")} de atraso)"
            "FEEDING_OCCURRENCE" -> {
                val food = (context["foodName"] as? String)?.let { " de $it" } ?: ""
                "refeição$food prevista${scheduledLocal?.let { " às $it" } ?: ""} sem registro de execução"
            }
            else -> "prazo pendente"
        }
        return text.take(300)
    }

    private fun dueIn(days: Long?): String = "vence " + inDays(days)

    private fun inDays(days: Long?): String = when (days) {
        null -> "em breve"
        0L -> "hoje"
        1L -> "amanhã"
        else -> "em $days dias"
    }

    private fun plural(n: Long, one: String, many: String) = if (n == 1L) one else many
}
