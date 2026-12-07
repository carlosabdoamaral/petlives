package com.carlosamaral.petlives.health.domain

import java.time.LocalDate

/** Dose do protocolo (`vaccine_dose_protocol`). */
data class DoseStep(val doseNumber: Int, val label: String, val ageWeeks: Int?, val intervalDaysFromPrevious: Int?)

enum class AgendaStatus { OVERDUE, DUE_SOON, SCHEDULED }

object VaccinationRules {

    /**
     * Próxima dose (modelo-dados §3.6). Nula quando a vacina não gera agenda.
     * - Dose da série com próxima dose no protocolo: `aplicação + interval_days_from_previous` da próxima; se o
     *   intervalo é nulo, `nascimento + age_weeks` da próxima (sem nascimento, nula; nunca antes da aplicação).
     * - Última dose da série ou reforço: `aplicação + booster_interval_days` (nula se não houver).
     */
    fun nextDoseDate(
        generatesSchedule: Boolean,
        doseKind: String,
        appliedOn: LocalDate,
        birthDate: LocalDate?,
        nextStep: DoseStep?,
        boosterIntervalDays: Int?,
    ): LocalDate? {
        if (!generatesSchedule) return null
        if (doseKind == "SERIES_DOSE" && nextStep != null) {
            nextStep.intervalDaysFromPrevious?.let { return appliedOn.plusDays(it.toLong()) }
            val age = nextStep.ageWeeks
            if (age != null && birthDate != null) {
                val byAge = birthDate.plusWeeks(age.toLong())
                return if (byAge.isBefore(appliedOn)) appliedOn else byAge
            }
            return null
        }
        return boosterIntervalDays?.let { appliedOn.plusDays(it.toLong()) }
    }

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
