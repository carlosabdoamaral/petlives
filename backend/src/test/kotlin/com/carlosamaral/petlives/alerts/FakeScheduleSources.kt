package com.carlosamaral.petlives.alerts

import com.carlosamaral.petlives.shared.integration.ScheduleCandidate
import com.carlosamaral.petlives.shared.integration.ScheduleCandidateSource
import com.carlosamaral.petlives.shared.integration.ScheduleEvent
import java.time.Instant
import java.time.LocalDate
import java.util.concurrent.CopyOnWriteArrayList
import org.springframework.stereotype.Component

/** Fonte de candidatos de teste (substitui health/nutrition): inerte enquanto a lista estiver vazia. */
abstract class FakeSource(override val event: ScheduleEvent) : ScheduleCandidateSource {
    val items = CopyOnWriteArrayList<ScheduleCandidate>()
    override fun candidates(asOf: Instant, horizonEnd: LocalDate): List<ScheduleCandidate> = items.toList()
}

@Component
class FakeVaccineSource : FakeSource(ScheduleEvent.VACCINE_NEXT_DOSE_DUE)

@Component
class FakeFeedingSource : FakeSource(ScheduleEvent.FEEDING_OCCURRENCE)
