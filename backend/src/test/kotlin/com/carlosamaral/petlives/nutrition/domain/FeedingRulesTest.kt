package com.carlosamaral.petlives.nutrition.domain

import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class FeedingRulesTest {
    private val zone = ZoneId.of("America/Sao_Paulo")
    private val times = listOf(LocalTime.of(12, 0), LocalTime.of(7, 30))
    private val d1 = LocalDate.of(2026, 6, 1)

    private fun at(date: LocalDate, h: Int, m: Int): Instant = date.atTime(h, m).atZone(zone).toInstant()

    @Test
    fun `versao seguinte encerra a anterior no dia anterior`() {
        assertEquals(d1.plusDays(9), FeedingRules.effectiveValidTo(null, d1.plusDays(10)))
        assertEquals(d1.plusDays(5), FeedingRules.effectiveValidTo(d1.plusDays(5), d1.plusDays(10)))
        assertEquals(d1.plusDays(9), FeedingRules.effectiveValidTo(d1.plusDays(20), d1.plusDays(10)))
        assertEquals(d1.plusDays(5), FeedingRules.effectiveValidTo(d1.plusDays(5), null))
        assertNull(FeedingRules.effectiveValidTo(null, null))
    }

    @Test
    fun `ocorrencias sao dias vezes horarios em ordem`() {
        val span = VersionSpan(d1, d1.plusDays(9))
        val occ = FeedingRules.occurrences(span, times, d1, d1.plusDays(1), zone)
        assertEquals(listOf(at(d1, 7, 30), at(d1, 12, 0), at(d1.plusDays(1), 7, 30), at(d1.plusDays(1), 12, 0)), occ)
    }

    @Test
    fun `ocorrencias respeitam o periodo da versao e a janela pedida`() {
        val span = VersionSpan(d1.plusDays(2), d1.plusDays(3))
        assertEquals(4, FeedingRules.occurrences(span, times, d1, d1.plusDays(10), zone).size)
        assertTrue(FeedingRules.occurrences(span, times, d1, d1.plusDays(1), zone).isEmpty())
        val open = VersionSpan(d1, null)
        assertEquals(6, FeedingRules.occurrences(open, times, d1, d1.plusDays(2), zone).size)
    }

    @Test
    fun `ocorrencia valida exige dia no periodo e horario exato do item`() {
        val span = VersionSpan(d1, d1.plusDays(1))
        assertTrue(FeedingRules.isScheduledOccurrence(span, times, at(d1, 7, 30), zone))
        assertFalse(FeedingRules.isScheduledOccurrence(span, times, at(d1, 7, 31), zone))
        assertFalse(FeedingRules.isScheduledOccurrence(span, times, at(d1.plusDays(2), 7, 30), zone))
        assertFalse(FeedingRules.isScheduledOccurrence(span, times, at(d1, 7, 30).plusSeconds(5), zone))
    }

    @Test
    fun `R-18 estado sem execucao e PENDING ate 60 minutos de tolerancia e LATE depois com minutos`() {
        val sched = at(d1, 12, 0)
        assertEquals(OccurrenceStatus(OccurrenceState.PENDING, null), FeedingRules.state(null, sched, sched.minusSeconds(60)))
        assertEquals(OccurrenceStatus(OccurrenceState.PENDING, null), FeedingRules.state(null, sched, sched.plusSeconds(40 * 60 + 30)))
        assertEquals(OccurrenceStatus(OccurrenceState.PENDING, null), FeedingRules.state(null, sched, sched.plusSeconds(60 * 60)))
        assertEquals(OccurrenceStatus(OccurrenceState.LATE, 61), FeedingRules.state(null, sched, sched.plusSeconds(61 * 60)))
        assertEquals(OccurrenceStatus(OccurrenceState.LATE, 120), FeedingRules.state(null, sched, sched.plusSeconds(120 * 60 + 20)))
    }

    @Test
    fun `estado com execucao vem da execucao`() {
        val sched = at(d1, 12, 0)
        assertEquals(OccurrenceState.DONE, FeedingRules.state("DONE", sched, sched.plusSeconds(10)).state)
        assertEquals(OccurrenceState.PARTIAL, FeedingRules.state("PARTIAL", sched, sched.minusSeconds(10)).state)
        assertEquals(OccurrenceState.NOT_DONE, FeedingRules.state("NOT_DONE", sched, sched).state)
    }

    @Test
    fun `R-18 aderencia conta parcial como meia, arredondada`() {
        assertEquals(79, FeedingRules.adherencePercent(10, 2, 14)) // (10 + 1) / 14 = 78,6
        assertEquals(100, FeedingRules.adherencePercent(3, 0, 3))
        assertEquals(0, FeedingRules.adherencePercent(0, 0, 4))
        assertEquals(0, FeedingRules.adherencePercent(0, 0, 0))
        assertEquals(50, FeedingRules.adherencePercent(1, 0, 2))
        assertEquals(50, FeedingRules.adherencePercent(0, 2, 2)) // duas parciais = uma inteira
        assertEquals(50, FeedingRules.adherencePercent(0, 1, 1)) // 0,5
        assertEquals(50, FeedingRules.adherencePercent(1, 1, 3)) // (1 + 0,5) / 3
    }
}
