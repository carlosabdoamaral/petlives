package com.carlosamaral.petlives.registry.adapter.web

import com.carlosamaral.petlives.registry.adapter.persistence.AnimalFilter
import com.carlosamaral.petlives.registry.adapter.persistence.TutorReader
import com.carlosamaral.petlives.registry.application.AnimalDetailDto
import com.carlosamaral.petlives.registry.application.AnimalExtrasService
import com.carlosamaral.petlives.registry.application.AnimalIdentifierDto
import com.carlosamaral.petlives.registry.application.AnimalService
import com.carlosamaral.petlives.registry.application.AnimalSummaryDto
import com.carlosamaral.petlives.registry.application.CoatHistoryDto
import com.carlosamaral.petlives.registry.application.GenealogyResponse
import com.carlosamaral.petlives.registry.application.GenealogyService
import com.carlosamaral.petlives.registry.application.TutorDto
import com.carlosamaral.petlives.registry.application.TutorService
import com.carlosamaral.petlives.shared.audit.AuditLogEntryDto
import com.carlosamaral.petlives.shared.audit.AuditReader
import com.carlosamaral.petlives.shared.domain.FieldError
import com.carlosamaral.petlives.shared.domain.Page
import com.carlosamaral.petlives.shared.domain.PageRequest
import com.carlosamaral.petlives.shared.domain.Problems
import com.carlosamaral.petlives.shared.security.ScopeService
import java.util.UUID
import org.springframework.http.HttpStatus
import org.springframework.http.ResponseEntity
import org.springframework.security.access.prepost.PreAuthorize
import org.springframework.web.bind.annotation.DeleteMapping
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PatchMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.ResponseStatus
import org.springframework.web.bind.annotation.RestController
import tools.jackson.databind.JsonNode

/** T1–T5 (`/api/web/v1/tutors`): só ADMIN e VET; OBSERVER e TUTOR recebem 403. */
@RestController
@RequestMapping("/api/web/v1/tutors")
@PreAuthorize("hasAnyRole('ADMIN','VET')")
class TutorController(private val service: TutorService) {

    @GetMapping
    fun list(
        @RequestParam(required = false) q: String?,
        @RequestParam(required = false) companyId: UUID?,
        @RequestParam(required = false) sort: String?,
        @RequestParam(required = false) cursor: String?,
        @RequestParam(required = false) limit: Int?,
    ): Page<TutorDto> = service.list(q, companyId, PageRequest.of(cursor, limit, sort))

    @GetMapping("/{id}")
    fun get(@PathVariable id: UUID): TutorDto = service.get(id)

    @PostMapping
    fun create(@RequestBody body: JsonNode): ResponseEntity<TutorDto> {
        val (dto, created) = service.create(body)
        return ResponseEntity.status(if (created) HttpStatus.CREATED else HttpStatus.OK).body(dto)
    }

    @PatchMapping("/{id}")
    fun patch(@PathVariable id: UUID, @RequestBody body: JsonNode): TutorDto = service.patch(id, body)

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    fun delete(@PathVariable id: UUID) = service.delete(id)
}

/** N1–N10 (`/api/web/v1/animals`). */
@RestController
@RequestMapping("/api/web/v1/animals")
class AnimalController(
    private val service: AnimalService,
    private val extras: AnimalExtrasService,
    private val genealogy: GenealogyService,
    private val scope: ScopeService,
) {
    @GetMapping
    fun list(
        @RequestParam(required = false) addressId: UUID?,
        @RequestParam(required = false) speciesId: UUID?,
        @RequestParam(required = false) tutorId: UUID?,
        @RequestParam(required = false, defaultValue = "ACTIVE") status: String,
        @RequestParam(required = false) hasActiveAlerts: Boolean?,
        @RequestParam(required = false) q: String?,
        @RequestParam(required = false) sort: String?,
        @RequestParam(required = false) cursor: String?,
        @RequestParam(required = false) limit: Int?,
    ): Page<AnimalSummaryDto> {
        if (status !in setOf("ACTIVE", "INACTIVE", "DECEASED")) throw Problems.validation("status", "INVALID_VALUE", "Use ACTIVE, INACTIVE ou DECEASED.")
        if (tutorId != null && scope.isObserver()) throw Problems.validation("tutorId", "NOT_ALLOWED", "Este filtro não está disponível para o seu perfil.")
        val canSearchTutor = scope.isAdmin() || scope.isVet()
        return service.list(AnimalFilter(addressId, speciesId, tutorId, status, hasActiveAlerts, q, canSearchTutor), PageRequest.of(cursor, limit, sort))
    }

    @GetMapping("/{id}")
    fun get(@PathVariable id: UUID): AnimalDetailDto = service.get(id)

    @PostMapping
    @PreAuthorize("hasAnyRole('ADMIN','VET','TUTOR')")
    fun create(@RequestBody body: JsonNode): ResponseEntity<AnimalDetailDto> {
        val (dto, created) = service.create(body)
        return ResponseEntity.status(if (created) HttpStatus.CREATED else HttpStatus.OK).body(dto)
    }

    @PatchMapping("/{id}")
    @PreAuthorize("hasAnyRole('ADMIN','VET','TUTOR')")
    fun patch(@PathVariable id: UUID, @RequestBody body: JsonNode): AnimalDetailDto = service.patch(id, body)

    @DeleteMapping("/{id}")
    @PreAuthorize("hasAnyRole('ADMIN','VET')")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    fun delete(@PathVariable id: UUID) = service.delete(id)

    @PostMapping("/{id}/validate")
    @PreAuthorize("hasRole('VET')")
    fun validate(@PathVariable id: UUID): AnimalDetailDto = service.validate(id)

    @PostMapping("/{id}/identifiers")
    @PreAuthorize("hasAnyRole('ADMIN','VET','TUTOR')")
    fun addIdentifier(@PathVariable id: UUID, @RequestBody body: JsonNode): ResponseEntity<AnimalIdentifierDto> {
        val (dto, created) = extras.addIdentifier(id, body)
        return ResponseEntity.status(if (created) HttpStatus.CREATED else HttpStatus.OK).body(dto)
    }

    @PatchMapping("/{id}/identifiers/{identifierId}")
    @PreAuthorize("hasAnyRole('ADMIN','VET')")
    fun patchIdentifier(@PathVariable id: UUID, @PathVariable identifierId: UUID, @RequestBody body: JsonNode): AnimalIdentifierDto =
        extras.patchIdentifier(id, identifierId, body)

    @PostMapping("/{id}/coat-changes")
    @PreAuthorize("hasAnyRole('ADMIN','VET')")
    fun coatChange(@PathVariable id: UUID, @RequestBody body: JsonNode): ResponseEntity<CoatHistoryDto> {
        val (dto, created) = extras.changeCoat(id, body)
        return ResponseEntity.status(if (created) HttpStatus.CREATED else HttpStatus.OK).body(dto)
    }

    @GetMapping("/{id}/genealogy")
    fun genealogy(@PathVariable id: UUID, @RequestParam(required = false) depth: Int?): GenealogyResponse = genealogy.tree(id, depth)
}

/** N11: histórico de alterações de cadastros (`/api/web/v1/history/{entity}/{id}`), ADMIN e VET. */
@RestController
@RequestMapping("/api/web/v1/history")
@PreAuthorize("hasAnyRole('ADMIN','VET')")
class HistoryController(private val audit: AuditReader, private val scope: ScopeService, private val tutors: TutorReader) {

    @GetMapping("/{entity}/{id}")
    fun history(
        @PathVariable entity: String,
        @PathVariable id: UUID,
        @RequestParam(required = false) cursor: String?,
        @RequestParam(required = false) limit: Int?,
    ): Page<AuditLogEntryDto> {
        when (entity) {
            "company" -> scope.requireCompany(id)
            "address" -> scope.requireAddress(id)
            "tutor" -> if (tutors.find(id) == null) throw Problems.notFound("Tutor não encontrado.")
            "animal" -> scope.requireAnimal(id)
            else -> throw Problems.notFound("Entidade desconhecida.")
        }
        return audit.history(entity, id, PageRequest.of(cursor, limit, null))
    }
}
