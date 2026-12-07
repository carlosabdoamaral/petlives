package com.carlosamaral.petlives.nutrition.domain

import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

/** Período em que uma versão do plano vale: `valid_from..effectiveValidTo` (nulo = sem fim). */
data class VersionSpan(val validFrom: LocalDate, val effectiveValidTo: LocalDate?) {
    fun contains(date: LocalDate) = !date.isBefore(validFrom) && (effectiveValidTo == null || !date.isAfter(effectiveValidTo))
}

enum class OccurrenceState { PENDING, LATE, DONE, PARTIAL, NOT_DONE }

data class OccurrenceStatus(val state: OccurrenceState, val lateMinutes: Long?)

object FeedingRules {

    /** A versão seguinte encerra a anterior em `validFrom − 1 dia` (F4); `valid_to` próprio só vale se vier antes. */
    fun effectiveValidTo(validTo: LocalDate?, nextValidFrom: LocalDate?): LocalDate? {
        val closing = nextValidFrom?.minusDays(1)
        return when {
            validTo == null -> closing
            closing == null -> validTo
            else -> minOf(validTo, closing)
        }
    }

    /** Ocorrências calculadas (ADR-011): cada dia de `span ∩ [from, to]` × horários locais, em ordem. */
    fun occurrences(span: VersionSpan, times: List<LocalTime>, from: LocalDate, to: LocalDate, zone: ZoneId): List<Instant> {
        val start = maxOf(from, span.validFrom)
        val end = span.effectiveValidTo?.let { minOf(it, to) } ?: to
        if (start.isAfter(end)) return emptyList()
        val sortedTimes = times.sorted()
        val out = ArrayList<Instant>()
        var day = start
        while (!day.isAfter(end)) {
            for (t in sortedTimes) out += day.atTime(t).atZone(zone).toInstant()
            day = day.plusDays(1)
        }
        return out
    }

    /** `scheduledAt` é exatamente uma das ocorrências do item (F6: `not-a-scheduled-occurrence`). */
    fun isScheduledOccurrence(span: VersionSpan, times: List<LocalTime>, scheduledAt: Instant, zone: ZoneId): Boolean {
        val local = scheduledAt.atZone(zone)
        if (local.nano != 0 || local.second != 0) return false
        return span.contains(local.toLocalDate()) && local.toLocalTime() in times
    }

    /** Tolerância antes de a ocorrência sem execução ser "atrasada" (REV-14, R-18). */
    const val LATE_TOLERANCE_MINUTES = 60L

    /**
     * DONE/PARTIAL/NOT_DONE vêm da execução; sem execução, LATE (com minutos de atraso desde o horário) só depois de
     * [LATE_TOLERANCE_MINUTES] de tolerância, senão PENDING.
     */
    fun state(executionStatus: String?, scheduledAt: Instant, now: Instant): OccurrenceStatus {
        if (executionStatus != null) return OccurrenceStatus(OccurrenceState.valueOf(executionStatus), null)
        val late = Duration.between(scheduledAt, now)
        return if (late > Duration.ofMinutes(LATE_TOLERANCE_MINUTES)) {
            OccurrenceStatus(OccurrenceState.LATE, late.toMinutes())
        } else {
            OccurrenceStatus(OccurrenceState.PENDING, null)
        }
    }

    /** (DONE + 0,5 × PARTIAL) ÷ ocorrências previstas já vencidas × 100, inteiro (meio para cima) (REV-14). Sem previstas: 0. */
    fun adherencePercent(done: Int, partial: Int, expected: Int): Int =
        if (expected <= 0) 0 else ((2 * done + partial) * 100 + expected) / (2 * expected)
}
