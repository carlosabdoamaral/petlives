package com.carlosamaral.petlives.registry.timeline.adapter.web

import com.carlosamaral.petlives.registry.timeline.application.SeriesResponse
import com.carlosamaral.petlives.registry.timeline.application.SeriesService
import com.carlosamaral.petlives.registry.timeline.application.TimelineItem
import com.carlosamaral.petlives.registry.timeline.application.TimelineService
import com.carlosamaral.petlives.shared.domain.Page
import java.util.UUID
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RestController

/** H1 e H2 (`/api/web/v1`, contratos §7.3): todos os perfis autenticados; escopo S-TUTOR dentro do serviço. */
@RestController
@RequestMapping("/api/web/v1")
class TimelineController(private val timeline: TimelineService, private val series: SeriesService) {

    @GetMapping("/animals/{id}/timeline")
    fun timeline(
        @PathVariable id: UUID,
        @RequestParam(required = false) kinds: List<String>?,
        @RequestParam(required = false) from: String?,
        @RequestParam(required = false) to: String?,
        @RequestParam(required = false) cursor: String?,
        @RequestParam(required = false) limit: Int?,
    ): Page<TimelineItem> = timeline.timeline(id, kinds, from, to, cursor, limit)

    @GetMapping("/animals/{id}/series")
    fun series(
        @PathVariable id: UUID,
        @RequestParam(required = false) type: String?,
        @RequestParam(required = false) from: String?,
        @RequestParam(required = false) to: String?,
    ): SeriesResponse = series.series(id, type, from, to)
}
