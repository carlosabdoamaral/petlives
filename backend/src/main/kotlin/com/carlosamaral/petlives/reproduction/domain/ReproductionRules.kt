package com.carlosamaral.petlives.reproduction.domain

import java.time.LocalDate
import java.time.temporal.ChronoUnit

enum class RepStatus { EMPTY, BRED, PREGNANT, POSTPARTUM, LACTATING, NOT_APPLICABLE }

/** Evento que define o estado reprodutivo (o vigente mais recente entre acasalamento, IA, diagnóstico, parto, aborto, desmame). */
data class StateEvent(
    val id: java.util.UUID,
    val type: String,
    val diagnosisResult: String?,
    val eventDate: LocalDate,
    val expectedBirthDate: LocalDate?,
    /** `mean_days` da referência de gestação gravada no evento. */
    val gestationMeanDays: Int?,
)

data class DerivedStatus(
    val status: RepStatus,
    val sinceEvent: StateEvent?,
    val expectedBirthDate: LocalDate?,
    val gestationDay: Int?,
    val gestationLengthDays: Int?,
)

object ReproductionRules {
    /** Tipos que só se aplicam a fêmea (contratos §7.5: NATURAL_MATING..ABORTION). */
    val FEMALE_ONLY = setOf("NATURAL_MATING", "ARTIFICIAL_INSEMINATION", "PREGNANCY_DIAGNOSIS", "BIRTH", "ABORTION")
    val STATE_TYPES = setOf("NATURAL_MATING", "ARTIFICIAL_INSEMINATION", "PREGNANCY_DIAGNOSIS", "BIRTH", "ABORTION", "WEANING")

    /**
     * Data prevista do parto (modelo-dados §3.7). Cobertura/IA: evento + média; diagnóstico positivo: evento + média −
     * idade gestacional (sem a idade, herda a data da cobertura/IA anterior, se houver). Demais tipos: nula.
     */
    fun expectedBirthDate(
        type: String, eventDate: LocalDate, diagnosisResult: String?, gestationalAgeDays: Int?, meanDays: Int?,
        inheritedExpected: LocalDate? = null,
    ): LocalDate? = when (type) {
        "NATURAL_MATING", "ARTIFICIAL_INSEMINATION" -> meanDays?.let { eventDate.plusDays(it.toLong()) }
        "PREGNANCY_DIAGNOSIS" ->
            if (diagnosisResult != "POSITIVE") null
            else if (gestationalAgeDays != null) meanDays?.let { eventDate.plusDays((it - gestationalAgeDays).toLong()) }
            else inheritedExpected
        else -> null
    }

    /** Dia da gestação ("dia 24 de 31"): dias desde a concepção de referência (data prevista − média). */
    fun gestationDay(expected: LocalDate, meanDays: Int, today: LocalDate): Int =
        ChronoUnit.DAYS.between(expected.minusDays(meanDays.toLong()), today).toInt()

    /**
     * Estado derivado (modelo-dados §3.7). `postpartumDays` nulo = sem janela de pós-parto: o parto vira LACTATING
     * a partir do dia seguinte (o dia do parto ainda é POSTPARTUM).
     */
    fun deriveStatus(sex: String, latest: StateEvent?, today: LocalDate, postpartumDays: Int?): DerivedStatus {
        if (sex != "FEMALE") return DerivedStatus(RepStatus.NOT_APPLICABLE, null, null, null, null)
        if (latest == null) return DerivedStatus(RepStatus.EMPTY, null, null, null, null)
        return when (latest.type) {
            "NATURAL_MATING", "ARTIFICIAL_INSEMINATION" -> pregnantLike(RepStatus.BRED, latest, today)
            "PREGNANCY_DIAGNOSIS" ->
                if (latest.diagnosisResult == "POSITIVE") pregnantLike(RepStatus.PREGNANT, latest, today)
                else DerivedStatus(RepStatus.EMPTY, latest, null, null, null)
            "BIRTH" -> {
                val days = ChronoUnit.DAYS.between(latest.eventDate, today)
                DerivedStatus(if (days <= (postpartumDays ?: 0)) RepStatus.POSTPARTUM else RepStatus.LACTATING, latest, null, null, null)
            }
            else -> DerivedStatus(RepStatus.EMPTY, latest, null, null, null) // ABORTION, WEANING
        }
    }

    private fun pregnantLike(status: RepStatus, e: StateEvent, today: LocalDate): DerivedStatus {
        val expected = e.expectedBirthDate
        val mean = e.gestationMeanDays
        val day = if (expected != null && mean != null) gestationDay(expected, mean, today) else null
        return DerivedStatus(status, e, expected, day, mean)
    }
}
