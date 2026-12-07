package com.carlosamaral.petlives.health.adapter.web

import com.carlosamaral.petlives.health.application.VaccinationDto
import com.carlosamaral.petlives.health.application.VaccinationService
import com.carlosamaral.petlives.health.application.VaccineAgendaItem
import com.carlosamaral.petlives.shared.clinicalcommon.WriteOutcome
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

/** V1–V4 e R3 (`/api/web/v1`). */
@RestController
@RequestMapping("/api/web/v1")
class VaccinationController(private val service: VaccinationService) {

    @PostMapping("/vaccinations")
    @PreAuthorize("hasAnyRole('ADMIN','VET')")
    fun create(@RequestBody body: JsonNode): ResponseEntity<VaccinationDto> = respond(service.create(body))

    @PostMapping("/vaccinations/{id}/corrections")
    @PreAuthorize("hasAnyRole('ADMIN','VET')")
    fun correct(@PathVariable id: UUID, @RequestBody body: JsonNode): ResponseEntity<VaccinationDto> = respond(service.correct(id, body))

    @GetMapping("/animals/{id}/vaccinations")
    fun forAnimal(
        @PathVariable id: UUID,
        @RequestParam(required = false) sort: String?,
        @RequestParam(required = false) cursor: String?,
        @RequestParam(required = false) limit: Int?,
    ): Page<VaccinationDto> = service.listForAnimal(id, PageRequest.of(cursor, limit, sort))

    @GetMapping("/vaccinations")
    @PreAuthorize("hasAnyRole('ADMIN','VET','OBSERVER')")
    fun list(
        @RequestParam(required = false) vaccineId: UUID?,
        @RequestParam(required = false) lotNumber: String?,
        @RequestParam(required = false) addressId: UUID?,
        @RequestParam(required = false) from: String?,
        @RequestParam(required = false) to: String?,
        @RequestParam(required = false) sort: String?,
        @RequestParam(required = false) cursor: String?,
        @RequestParam(required = false) limit: Int?,
    ): Page<VaccinationDto> =
        service.list(vaccineId, lotNumber, addressId, parseDateParam("from", from), parseDateParam("to", to), PageRequest.of(cursor, limit, sort))

    @GetMapping("/vaccinations/agenda")
    @PreAuthorize("hasAnyRole('ADMIN','VET','OBSERVER')")
    fun agenda(
        @RequestParam(required = false) addressId: UUID?,
        @RequestParam(required = false) speciesId: UUID?,
        @RequestParam(required = false) status: String?,
        @RequestParam(required = false) horizonDays: Int?,
        @RequestParam(required = false) sort: String?,
        @RequestParam(required = false) cursor: String?,
        @RequestParam(required = false) limit: Int?,
    ): Page<VaccineAgendaItem> = service.agenda(addressId, speciesId, status, horizonDays, PageRequest.of(cursor, limit, sort))

    private fun respond(w: com.carlosamaral.petlives.shared.clinicalcommon.Written<VaccinationDto>) =
        ResponseEntity.status(if (w.outcome == WriteOutcome.CREATED) HttpStatus.CREATED else HttpStatus.OK).body(w.dto)
}
