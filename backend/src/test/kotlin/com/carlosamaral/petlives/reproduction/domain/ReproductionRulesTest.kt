package com.carlosamaral.petlives.reproduction.domain

import java.time.LocalDate
import java.util.UUID
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

class ReproductionRulesTest {
    private val today = LocalDate.of(2026, 6, 1)

    private fun ev(type: String, date: LocalDate, result: String? = null, expected: LocalDate? = null, mean: Int? = 31) =
        StateEvent(UUID.randomUUID(), type, result, date, expected, mean)

    @Test
    fun `cobertura e IA somam a media de gestacao`() {
        val d = LocalDate.of(2026, 5, 8)
        assertEquals(d.plusDays(31), ReproductionRules.expectedBirthDate("NATURAL_MATING", d, null, null, 31))
        assertEquals(d.plusDays(63), ReproductionRules.expectedBirthDate("ARTIFICIAL_INSEMINATION", d, null, null, 63))
    }

    @Test
    fun `diagnostico positivo desconta a idade gestacional`() {
        val d = LocalDate.of(2026, 5, 8)
        assertEquals(d.plusDays(63 - 20), ReproductionRules.expectedBirthDate("PREGNANCY_DIAGNOSIS", d, "POSITIVE", 20, 63))
    }

    @Test
    fun `diagnostico positivo sem idade herda a data da cobertura`() {
        val inherited = LocalDate.of(2026, 7, 1)
        assertEquals(inherited, ReproductionRules.expectedBirthDate("PREGNANCY_DIAGNOSIS", LocalDate.of(2026, 5, 8), "POSITIVE", null, 63, inherited))
    }

    @Test
    fun `diagnostico negativo, parto e sem referencia nao tem data prevista`() {
        val d = LocalDate.of(2026, 5, 8)
        assertNull(ReproductionRules.expectedBirthDate("PREGNANCY_DIAGNOSIS", d, "NEGATIVE", 20, 63))
        assertNull(ReproductionRules.expectedBirthDate("BIRTH", d, null, null, 63))
        assertNull(ReproductionRules.expectedBirthDate("NATURAL_MATING", d, null, null, null))
    }

    @Test
    fun `dia da gestacao conta desde a concepcao de referencia`() {
        // cobertura há 24 dias, gestação de 31: dia 24 de 31
        val expected = today.minusDays(24).plusDays(31)
        assertEquals(24, ReproductionRules.gestationDay(expected, 31, today))
    }

    @Test
    fun `macho e sem sexo definido nao se aplicam`() {
        assertEquals(RepStatus.NOT_APPLICABLE, ReproductionRules.deriveStatus("MALE", null, today, null).status)
        assertEquals(RepStatus.NOT_APPLICABLE, ReproductionRules.deriveStatus("UNKNOWN", null, today, null).status)
    }

    @Test
    fun `femea sem evento esta vazia`() {
        assertEquals(RepStatus.EMPTY, ReproductionRules.deriveStatus("FEMALE", null, today, null).status)
    }

    @Test
    fun `cobertura gera BRED com dia da gestacao`() {
        val mating = ev("NATURAL_MATING", today.minusDays(24), expected = today.minusDays(24).plusDays(31))
        val s = ReproductionRules.deriveStatus("FEMALE", mating, today, null)
        assertEquals(RepStatus.BRED, s.status)
        assertEquals(24, s.gestationDay)
        assertEquals(31, s.gestationLengthDays)
        assertEquals(today.plusDays(7), s.expectedBirthDate)
        assertEquals(mating.id, s.sinceEvent?.id)
    }

    @Test
    fun `diagnostico positivo gera PREGNANT e negativo volta a EMPTY`() {
        val pos = ev("PREGNANCY_DIAGNOSIS", today.minusDays(3), "POSITIVE", today.plusDays(10))
        assertEquals(RepStatus.PREGNANT, ReproductionRules.deriveStatus("FEMALE", pos, today, null).status)
        val neg = ev("PREGNANCY_DIAGNOSIS", today.minusDays(3), "NEGATIVE")
        val s = ReproductionRules.deriveStatus("FEMALE", neg, today, null)
        assertEquals(RepStatus.EMPTY, s.status)
        assertNull(s.expectedBirthDate)
    }

    @Test
    fun `aborto e desmame voltam a EMPTY`() {
        assertEquals(RepStatus.EMPTY, ReproductionRules.deriveStatus("FEMALE", ev("ABORTION", today.minusDays(2)), today, null).status)
        assertEquals(RepStatus.EMPTY, ReproductionRules.deriveStatus("FEMALE", ev("WEANING", today.minusDays(2)), today, null).status)
    }

    @Test
    fun `parto e POSTPARTUM dentro da janela e LACTATING depois`() {
        val birth = ev("BIRTH", today.minusDays(10))
        assertEquals(RepStatus.POSTPARTUM, ReproductionRules.deriveStatus("FEMALE", birth, today, 10).status)
        assertEquals(RepStatus.LACTATING, ReproductionRules.deriveStatus("FEMALE", birth, today, 9).status)
    }

    @Test
    fun `sem janela de pos-parto o dia do parto e POSTPARTUM e depois LACTATING`() {
        assertEquals(RepStatus.POSTPARTUM, ReproductionRules.deriveStatus("FEMALE", ev("BIRTH", today), today, null).status)
        assertEquals(RepStatus.LACTATING, ReproductionRules.deriveStatus("FEMALE", ev("BIRTH", today.minusDays(1)), today, null).status)
    }
}
