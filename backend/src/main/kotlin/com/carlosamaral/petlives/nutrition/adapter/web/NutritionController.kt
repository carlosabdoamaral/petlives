package com.carlosamaral.petlives.nutrition.adapter.web

import com.carlosamaral.petlives.nutrition.application.AdherenceResponse
import com.carlosamaral.petlives.nutrition.application.FeedingExecutionDto
import com.carlosamaral.petlives.nutrition.application.FeedingExecutionService
import com.carlosamaral.petlives.nutrition.application.FeedingOccurrence
import com.carlosamaral.petlives.nutrition.application.FeedingPlanDto
import com.carlosamaral.petlives.nutrition.application.FeedingPlanService
import com.carlosamaral.petlives.nutrition.application.PendingExecutionItem
import com.carlosamaral.petlives.shared.clinicalcommon.WriteOutcome
import com.carlosamaral.petlives.shared.clinicalcommon.Written
import com.carlosamaral.petlives.shared.clinicalcommon.parseDateParam
import com.carlosamaral.petlives.shared.domain.Page
import com.carlosamaral.petlives.shared.domain.PageRequest
import java.util.UUID
import org.springframework.http.HttpStatus
import org.springframework.http.ResponseEntity
import org.springframework.security.access.prepost.PreAuthorize
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RestController
import tools.jackson.databind.JsonNode

/** F1–F8 e R5 (`/api/web/v1`). */
@RestController
@RequestMapping("/api/web/v1")
class NutritionController(private val plans: FeedingPlanService, private val executions: FeedingExecutionService) {

    @PostMapping("/feeding-plans")
    @PreAuthorize("hasAnyRole('ADMIN','VET')")
    fun createPlan(@RequestBody body: JsonNode): ResponseEntity<FeedingPlanDto> = respond(plans.create(body))

    @GetMapping("/animals/{id}/feeding-plans")
    fun plansOfAnimal(@PathVariable id: UUID): List<FeedingPlanDto> = plans.listForAnimal(id)

    @GetMapping("/feeding-plans/{id}")
    fun plan(@PathVariable id: UUID): FeedingPlanDto = plans.get(id)

    @PostMapping("/feeding-plans/{id}/versions")
    @PreAuthorize("hasAnyRole('ADMIN','VET')")
    fun addVersion(@PathVariable id: UUID, @RequestBody body: JsonNode): ResponseEntity<FeedingPlanDto> = respond(plans.addVersion(id, body))

    @GetMapping("/feeding-plans/{id}/occurrences")
    fun occurrences(@PathVariable id: UUID, @RequestParam(required = false) from: String?, @RequestParam(required = false) to: String?): List<FeedingOccurrence> =
        executions.occurrencesOfPlan(id, parseDateParam("from", from), parseDateParam("to", to))

    @PostMapping("/feeding-executions")
    @PreAuthorize("hasAnyRole('ADMIN','VET','TUTOR')")
    fun createExecution(@RequestBody body: JsonNode): ResponseEntity<FeedingExecutionDto> = respond(executions.create(body))

    @PostMapping("/feeding-executions/{id}/corrections")
    @PreAuthorize("hasAnyRole('ADMIN','VET','TUTOR')")
    fun correctExecution(@PathVariable id: UUID, @RequestBody body: JsonNode): ResponseEntity<FeedingExecutionDto> = respond(executions.correct(id, body))

    @GetMapping("/feeding/adherence")
    @PreAuthorize("hasAnyRole('ADMIN','VET','OBSERVER','TUTOR')")
    fun adherence(
        @RequestParam(required = false) animalId: UUID?,
        @RequestParam(required = false) addressId: UUID?,
        @RequestParam(required = false) from: String?,
        @RequestParam(required = false) to: String?,
    ): AdherenceResponse = executions.adherence(animalId, addressId, parseDateParam("from", from), parseDateParam("to", to))

    @GetMapping("/feeding-executions/pending")
    @PreAuthorize("hasAnyRole('ADMIN','VET','OBSERVER','TUTOR')")
    fun pending(
        @RequestParam(required = false) addressId: UUID?,
        @RequestParam(required = false) speciesId: UUID?,
        @RequestParam(required = false) from: String?,
        @RequestParam(required = false) to: String?,
        @RequestParam(required = false) cursor: String?,
        @RequestParam(required = false) limit: Int?,
    ): Page<PendingExecutionItem> =
        executions.pending(addressId, speciesId, parseDateParam("from", from), parseDateParam("to", to), PageRequest.of(cursor, limit, null))

    private fun <T : Any> respond(w: Written<T>): ResponseEntity<T> =
        ResponseEntity.status(if (w.outcome == WriteOutcome.CREATED) HttpStatus.CREATED else HttpStatus.OK).body(w.dto)
}
