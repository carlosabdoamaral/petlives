package com.carlosamaral.petlives.environment.adapter.web

import com.carlosamaral.petlives.environment.application.EnvironmentAssessmentDto
import com.carlosamaral.petlives.environment.application.EnvironmentAssessmentService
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

/** M1–M3 e R6 (`/api/web/v1`). Criação: ADMIN passa pelo filtro de perfil e recebe 403 `admin-cannot-record-clinical` do serviço. */
@RestController
@RequestMapping("/api/web/v1")
class EnvironmentController(private val service: EnvironmentAssessmentService) {

    @PostMapping("/environment-assessments")
    @PreAuthorize("hasAnyRole('ADMIN','VET')")
    fun create(@RequestBody body: JsonNode): ResponseEntity<EnvironmentAssessmentDto> {
        val written = service.create(body)
        return ResponseEntity.status(if (written.outcome == WriteOutcome.CREATED) HttpStatus.CREATED else HttpStatus.OK).body(written.dto)
    }

    @GetMapping("/environment-assessments")
    @PreAuthorize("hasAnyRole('ADMIN','VET','OBSERVER')")
    fun list(
        @RequestParam(required = false) addressId: UUID?,
        @RequestParam(required = false) from: String?,
        @RequestParam(required = false) to: String?,
        @RequestParam(required = false) sort: String?,
        @RequestParam(required = false) cursor: String?,
        @RequestParam(required = false) limit: Int?,
    ): Page<EnvironmentAssessmentDto> =
        service.list(addressId, parseDateParam("from", from), parseDateParam("to", to), PageRequest.of(cursor, limit, sort))

    @GetMapping("/environment-assessments/{id}")
    @PreAuthorize("hasAnyRole('ADMIN','VET','OBSERVER')")
    fun get(@PathVariable id: UUID): EnvironmentAssessmentDto = service.get(id)

    @PostMapping("/environment-assessments/{id}/corrections")
    @PreAuthorize("hasAnyRole('ADMIN','VET')")
    fun correct(@PathVariable id: UUID, @RequestBody body: JsonNode): ResponseEntity<EnvironmentAssessmentDto> {
        val written = service.correct(id, body)
        return ResponseEntity.status(if (written.outcome == WriteOutcome.CREATED) HttpStatus.CREATED else HttpStatus.OK).body(written.dto)
    }
}
