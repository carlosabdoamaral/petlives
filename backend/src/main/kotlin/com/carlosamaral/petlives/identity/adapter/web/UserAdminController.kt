package com.carlosamaral.petlives.identity.adapter.web

import com.carlosamaral.petlives.identity.application.UserAdminService
import com.carlosamaral.petlives.identity.application.UserDto
import com.carlosamaral.petlives.identity.application.UserFilter
import com.carlosamaral.petlives.shared.domain.Page
import com.carlosamaral.petlives.shared.domain.PageRequest
import com.carlosamaral.petlives.shared.domain.Profile
import java.util.UUID
import org.springframework.http.HttpStatus
import org.springframework.http.ResponseEntity
import org.springframework.security.access.prepost.PreAuthorize
import org.springframework.web.bind.annotation.DeleteMapping
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PatchMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.PutMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RestController
import tools.jackson.databind.JsonNode

/** U1–U6 (`/api/admin/v1/users`, só ADMIN). */
@RestController
@RequestMapping("/api/admin/v1/users")
@PreAuthorize("hasRole('ADMIN')")
class UserAdminController(private val service: UserAdminService) {

    @GetMapping
    fun list(
        @RequestParam(required = false) q: String?,
        @RequestParam(required = false) profile: Profile?,
        @RequestParam(required = false) status: String?,
        @RequestParam(required = false) companyId: UUID?,
        @RequestParam(required = false) sort: String?,
        @RequestParam(required = false) cursor: String?,
        @RequestParam(required = false) limit: Int?,
    ): Page<UserDto> = service.list(UserFilter(q, profile, status, companyId), PageRequest.of(cursor, limit, sort))

    @GetMapping("/{id}")
    fun get(@PathVariable id: UUID): UserDto = service.get(id)

    @PostMapping
    fun create(@RequestBody body: JsonNode): ResponseEntity<UserDto> {
        val (dto, created) = service.create(body)
        return ResponseEntity.status(if (created) HttpStatus.CREATED else HttpStatus.OK).body(dto)
    }

    @PatchMapping("/{id}")
    fun patch(@PathVariable id: UUID, @RequestBody body: JsonNode): UserDto = service.patch(id, body)

    @DeleteMapping("/{id}")
    @org.springframework.web.bind.annotation.ResponseStatus(HttpStatus.NO_CONTENT)
    fun delete(@PathVariable id: UUID) = service.delete(id)

    @PutMapping("/{id}/links")
    fun replaceLinks(@PathVariable id: UUID, @RequestBody body: JsonNode): UserDto = service.replaceLinks(id, body)
}
