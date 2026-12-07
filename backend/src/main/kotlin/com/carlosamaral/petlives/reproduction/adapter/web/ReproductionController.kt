package com.carlosamaral.petlives.reproduction.adapter.web

import com.carlosamaral.petlives.reproduction.application.AnimalReproductionResponse
import com.carlosamaral.petlives.reproduction.application.ExpectedBirthItem
import com.carlosamaral.petlives.reproduction.application.ReproductiveEventDto
import com.carlosamaral.petlives.reproduction.application.ReproductiveEventService
import com.carlosamaral.petlives.shared.clinicalcommon.WriteOutcome
import com.carlosamaral.petlives.shared.clinicalcommon.Written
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

/** Q1–Q3 e R4 (`/api/web/v1`). */
@RestController
@RequestMapping("/api/web/v1")
class ReproductionController(private val service: ReproductiveEventService) {

    @PostMapping("/reproductive-events")
    @PreAuthorize("hasAnyRole('ADMIN','VET')")
    fun create(@RequestBody body: JsonNode): ResponseEntity<ReproductiveEventDto> = respond(service.create(body))

    @PostMapping("/reproductive-events/{id}/corrections")
    @PreAuthorize("hasAnyRole('ADMIN','VET')")
    fun correct(@PathVariable id: UUID, @RequestBody body: JsonNode): ResponseEntity<ReproductiveEventDto> = respond(service.correct(id, body))

    @GetMapping("/animals/{id}/reproduction")
    fun forAnimal(@PathVariable id: UUID): AnimalReproductionResponse = service.forAnimal(id)

    @GetMapping("/reproductive-events/expected-births")
    @PreAuthorize("hasAnyRole('ADMIN','VET','OBSERVER')")
    fun expectedBirths(
        @RequestParam(required = false) addressId: UUID?,
        @RequestParam(required = false) speciesId: UUID?,
        @RequestParam(required = false) horizonDays: Int?,
        @RequestParam(required = false) sort: String?,
        @RequestParam(required = false) cursor: String?,
        @RequestParam(required = false) limit: Int?,
    ): Page<ExpectedBirthItem> = service.expectedBirths(addressId, speciesId, horizonDays, PageRequest.of(cursor, limit, sort))

    private fun respond(w: Written<ReproductiveEventDto>) =
        ResponseEntity.status(if (w.outcome == WriteOutcome.CREATED) HttpStatus.CREATED else HttpStatus.OK).body(w.dto)
}
