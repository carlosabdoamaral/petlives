package com.carlosamaral.petlives.alerts.adapter.web

import com.carlosamaral.petlives.alerts.application.AlertDto
import com.carlosamaral.petlives.alerts.application.AlertFilter
import com.carlosamaral.petlives.alerts.application.AlertService
import com.carlosamaral.petlives.shared.domain.Page
import com.carlosamaral.petlives.shared.domain.PageRequest
import java.util.UUID
import org.springframework.security.access.prepost.PreAuthorize
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RestController
import tools.jackson.databind.JsonNode

/** L2–L6 (`/api/web/v1/alerts`). Leitura: ADMIN, VET, OBSERVER. Ações: ADMIN, VET (ADR-016). TUTOR nunca acessa alertas. */
@RestController
@RequestMapping("/api/web/v1/alerts")
@PreAuthorize("hasAnyRole('ADMIN','VET','OBSERVER')")
class AlertController(private val service: AlertService) {

    @GetMapping
    fun list(
        @RequestParam(required = false, defaultValue = "ACTIVE") tab: String,
        @RequestParam(required = false) severity: List<String>?,
        @RequestParam(required = false) addressId: UUID?,
        @RequestParam(required = false) speciesId: UUID?,
        @RequestParam(required = false) animalId: UUID?,
        @RequestParam(required = false) ruleCode: String?,
        @RequestParam(required = false) from: String?,
        @RequestParam(required = false) to: String?,
        @RequestParam(required = false) cursor: String?,
        @RequestParam(required = false) limit: Int?,
    ): Page<AlertDto> =
        service.list(AlertFilter(tab, severity?.flatMap { it.split(",") }?.map { it.trim().uppercase() }, addressId, speciesId, animalId, ruleCode, from, to), PageRequest.of(cursor, limit, null))

    @GetMapping("/{id}")
    fun get(@PathVariable id: UUID): AlertDto = service.get(id)

    @PostMapping("/{id}/acknowledge")
    @PreAuthorize("hasAnyRole('ADMIN','VET')")
    fun acknowledge(@PathVariable id: UUID, @RequestBody(required = false) body: JsonNode?): AlertDto = service.acknowledge(id, body)

    @PostMapping("/{id}/resolve")
    @PreAuthorize("hasAnyRole('ADMIN','VET')")
    fun resolve(@PathVariable id: UUID, @RequestBody(required = false) body: JsonNode?): AlertDto = service.resolve(id, body)

    @PostMapping("/{id}/dismiss")
    @PreAuthorize("hasAnyRole('ADMIN','VET')")
    fun dismiss(@PathVariable id: UUID, @RequestBody(required = false) body: JsonNode?): AlertDto = service.dismiss(id, body)
}
