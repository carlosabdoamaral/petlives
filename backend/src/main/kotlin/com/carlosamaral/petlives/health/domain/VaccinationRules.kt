package com.carlosamaral.petlives.health.domain

import java.time.LocalDate

/** Dose do protocolo (`vaccine_dose_protocol`). */
data class DoseStep(val doseNumber: Int, val label: String, val ageWeeks: Int?, val intervalDaysFromPrevious: Int?)

enum class AgendaStatus { OVERDUE, DUE_SOON, SCHEDULED }

object VaccinationRules {

    /**
     * Próxima dose (modelo-dados §3.6). Nula quando a vacina não gera agenda.
     * - Dose da série com próxima dose no protocolo: `aplicação + interval_days_from_previous` da próxima; se o
     *   intervalo é nulo, `max(nascimento + age_weeks da próxima, aplicação + 14 dias)` (R-12: nunca na própria
     *   data da aplicação). Sem nascimento: `aplicação + max(14 dias, diferença de idade entre as doses)`; nula se
     *   o protocolo não traz as idades.
     * - Última dose da série ou reforço: `aplicação + booster_interval_days` (nula se não houver).
     */
    fun nextDoseDate(
        generatesSchedule: Boolean,
        doseKind: String,
        appliedOn: LocalDate,
        birthDate: LocalDate?,
        nextStep: DoseStep?,
        boosterIntervalDays: Int?,
        appliedStep: DoseStep? = null,
    ): LocalDate? {
        if (!generatesSchedule) return null
        if (doseKind == "SERIES_DOSE" && nextStep != null) {
            nextStep.intervalDaysFromPrevious?.let { return appliedOn.plusDays(it.toLong()) }
            val age = nextStep.ageWeeks ?: return null
            val minimum = appliedOn.plusDays(MIN_SERIES_INTERVAL_DAYS)
            if (birthDate != null) {
                val byAge = birthDate.plusWeeks(age.toLong())
                return if (byAge.isBefore(minimum)) minimum else byAge
            }
            val appliedAge = appliedStep?.ageWeeks ?: return null
            val gapDays = (age - appliedAge).toLong() * 7
            return appliedOn.plusDays(maxOf(MIN_SERIES_INTERVAL_DAYS, gapDays))
        }
        return boosterIntervalDays?.let { appliedOn.plusDays(it.toLong()) }
    }

    /** Intervalo mínimo entre doses de uma série quando o protocolo só informa idades (R-12). */
    private const val MIN_SERIES_INTERVAL_DAYS = 14L

    /** Fim da carência: aplicação + a maior carência informada (VET-17). */
    fun withdrawalEnd(appliedOn: LocalDate, milkDays: Int?, meatDays: Int?): LocalDate? {
        val days = listOfNotNull(milkDays, meatDays).maxOrNull() ?: return null
        return appliedOn.plusDays(days.toLong())
    }

    /** OVERDUE = vencida; DUE_SOON = vence em até `leadDays` (VAC-AGENDA-01); senão SCHEDULED. */
    fun agendaStatus(due: LocalDate, today: LocalDate, leadDays: Int): AgendaStatus = when {
        due.isBefore(today) -> AgendaStatus.OVERDUE
        !due.isAfter(today.plusDays(leadDays.toLong())) -> AgendaStatus.DUE_SOON
        else -> AgendaStatus.SCHEDULED
    }
}
