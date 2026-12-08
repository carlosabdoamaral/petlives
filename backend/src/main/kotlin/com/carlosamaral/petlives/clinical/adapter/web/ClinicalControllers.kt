package com.carlosamaral.petlives.clinical.adapter.web

import com.carlosamaral.petlives.clinical.application.AnamnesisDto
import com.carlosamaral.petlives.clinical.application.AnamnesisService
import com.carlosamaral.petlives.clinical.application.EncounterDto
import com.carlosamaral.petlives.clinical.application.EncounterFilter
import com.carlosamaral.petlives.clinical.application.EncounterService
import com.carlosamaral.petlives.clinical.application.MeasurementCreatedResponse
import com.carlosamaral.petlives.clinical.application.MeasurementService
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

/**
 * E1–E6 (`/api/web/v1/encounters`). Escritas aceitam ADMIN no filtro de perfil só para devolver
 * 403 `admin-cannot-record-clinical` (o serviço decide); OBSERVER e TUTOR recebem 403 `forbidden`.
 */
@RestController
@RequestMapping("/api/web/v1/encounters")
class EncounterController(
    private val encounters: EncounterService,
    private val measurements: MeasurementService,
    private val anamneses: AnamnesisService,
) {
    @GetMapping
    @PreAuthorize("hasAnyRole('ADMIN','VET','OBSERVER')")
    fun list(
        @RequestParam(required = false) addressId: UUID?,
        @RequestParam(required = false) speciesId: UUID?,
        @RequestParam(required = false) animalId: UUID?,
        @RequestParam(required = false) vetId: UUID?,
        @RequestParam(required = false) status: String?,
        @RequestParam(required = false) hasAlerts: Boolean?,
        @RequestParam(required = false) from: String?,
        @RequestParam(required = false) to: String?,
        @RequestParam(required = false) sort: String?,
        @RequestParam(required = false) cursor: String?,
        @RequestParam(required = false) limit: Int?,
    ): Page<EncounterDto> =
        encounters.list(EncounterFilter(addressId, speciesId, animalId, vetId, status, hasAlerts, from, to), PageRequest.of(cursor, limit, sort))

    @PostMapping
    @PreAuthorize("hasAnyRole('ADMIN','VET')")
    fun create(@RequestBody body: JsonNode): ResponseEntity<EncounterDto> {
        val (dto, created) = encounters.create(body)
        return ResponseEntity.status(if (created) HttpStatus.CREATED else HttpStatus.OK).body(dto)
    }

    @GetMapping("/{id}")
    fun get(@PathVariable id: UUID): EncounterDto = encounters.get(id)

    @PostMapping("/{id}/measurements")
    @PreAuthorize("hasAnyRole('ADMIN','VET')")
    fun addMeasurement(@PathVariable id: UUID, @RequestBody body: JsonNode): ResponseEntity<MeasurementCreatedResponse> {
        val w = measurements.create(id, body)
        return ResponseEntity.status(if (w.created) HttpStatus.CREATED else HttpStatus.OK).body(w.response)
    }

    @PostMapping("/{id}/anamnesis")
    @PreAuthorize("hasAnyRole('ADMIN','VET')")
    fun addAnamnesis(@PathVariable id: UUID, @RequestBody body: JsonNode): ResponseEntity<AnamnesisDto> {
        val w = anamneses.create(id, body)
        return ResponseEntity.status(if (w.created) HttpStatus.CREATED else HttpStatus.OK).body(w.dto)
    }

    @PostMapping("/{id}/finish")
    @PreAuthorize("hasAnyRole('ADMIN','VET')")
    fun finish(@PathVariable id: UUID, @RequestBody(required = false) body: JsonNode?): EncounterDto = encounters.finish(id, body)
}

/** R1 (`/api/web/v1/measurements/{id}/corrections`): VET e ADMIN (ADR-016). */
@RestController
@RequestMapping("/api/web/v1/measurements")
@PreAuthorize("hasAnyRole('ADMIN','VET')")
class MeasurementCorrectionController(private val measurements: MeasurementService) {
    @PostMapping("/{id}/corrections")
    fun correct(@PathVariable id: UUID, @RequestBody body: JsonNode): ResponseEntity<MeasurementCreatedResponse> {
        val w = measurements.correct(id, body)
        return ResponseEntity.status(if (w.created) HttpStatus.CREATED else HttpStatus.OK).body(w.response)
    }
}

/** R2 (`/api/web/v1/anamneses/{id}/corrections`). */
@RestController
@RequestMapping("/api/web/v1/anamneses")
@PreAuthorize("hasAnyRole('ADMIN','VET')")
class AnamnesisCorrectionController(private val anamneses: AnamnesisService) {
    @PostMapping("/{id}/corrections")
    fun correct(@PathVariable id: UUID, @RequestBody body: JsonNode): ResponseEntity<AnamnesisDto> {
        val w = anamneses.correct(id, body)
        return ResponseEntity.status(if (w.created) HttpStatus.CREATED else HttpStatus.OK).body(w.dto)
    }
}
