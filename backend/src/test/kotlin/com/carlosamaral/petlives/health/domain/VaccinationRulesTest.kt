package com.carlosamaral.petlives.health.domain

import java.time.LocalDate
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

class VaccinationRulesTest {
    private val applied = LocalDate.of(2026, 3, 10)
    private val birth = LocalDate.of(2026, 1, 1)

    @Test
    fun `dose da serie usa o intervalo da proxima dose`() {
        val next = DoseStep(2, "2ª dose", ageWeeks = 9, intervalDaysFromPrevious = 21)
        assertEquals(applied.plusDays(21), VaccinationRules.nextDoseDate(true, "SERIES_DOSE", applied, birth, next, 365))
    }

    @Test
    fun `sem intervalo usa a idade em semanas a partir do nascimento`() {
        val next = DoseStep(5, "Reforço de 26 semanas", ageWeeks = 26, intervalDaysFromPrevious = null)
        assertEquals(birth.plusWeeks(26), VaccinationRules.nextDoseDate(true, "SERIES_DOSE", applied, birth, next, 365))
    }

    @Test
    fun `idade ja ultrapassada vence na propria data de aplicacao`() {
        val next = DoseStep(5, "Reforço de 26 semanas", ageWeeks = 2, intervalDaysFromPrevious = null)
        assertEquals(applied, VaccinationRules.nextDoseDate(true, "SERIES_DOSE", applied, birth, next, 365))
    }

    @Test
    fun `sem intervalo e sem nascimento nao ha data`() {
        val next = DoseStep(5, "x", ageWeeks = 26, intervalDaysFromPrevious = null)
        assertNull(VaccinationRules.nextDoseDate(true, "SERIES_DOSE", applied, null, next, 365))
    }

    @Test
    fun `ultima dose da serie e reforco somam o intervalo de reforco`() {
        assertEquals(applied.plusDays(365), VaccinationRules.nextDoseDate(true, "SERIES_DOSE", applied, birth, null, 365))
        assertEquals(applied.plusDays(365), VaccinationRules.nextDoseDate(true, "BOOSTER", applied, birth, null, 365))
        assertNull(VaccinationRules.nextDoseDate(true, "BOOSTER", applied, birth, null, null))
    }

    @Test
    fun `vacina que nao gera agenda nao tem proxima dose`() {
        assertNull(VaccinationRules.nextDoseDate(false, "BOOSTER", applied, birth, null, 365))
    }

    @Test
    fun `carencia termina na aplicacao mais a maior carencia`() {
        assertEquals(applied.plusDays(7), VaccinationRules.withdrawalEnd(applied, 3, 7))
        assertEquals(applied.plusDays(3), VaccinationRules.withdrawalEnd(applied, 3, null))
        assertNull(VaccinationRules.withdrawalEnd(applied, null, null))
    }

    @Test
    fun `status da agenda usa a antecedencia da especie`() {
        val today = LocalDate.of(2026, 6, 1)
        assertEquals(AgendaStatus.OVERDUE, VaccinationRules.agendaStatus(today.minusDays(1), today, 15))
        assertEquals(AgendaStatus.DUE_SOON, VaccinationRules.agendaStatus(today, today, 15))
        assertEquals(AgendaStatus.DUE_SOON, VaccinationRules.agendaStatus(today.plusDays(15), today, 15))
        assertEquals(AgendaStatus.SCHEDULED, VaccinationRules.agendaStatus(today.plusDays(16), today, 15))
        assertEquals(AgendaStatus.SCHEDULED, VaccinationRules.agendaStatus(today.plusDays(16), today, 15))
        assertEquals(AgendaStatus.DUE_SOON, VaccinationRules.agendaStatus(today.plusDays(30), today, 30))
    }
}
