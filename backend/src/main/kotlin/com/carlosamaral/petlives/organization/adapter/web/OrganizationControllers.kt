package com.carlosamaral.petlives.organization.adapter.web

import com.carlosamaral.petlives.organization.adapter.persistence.OrganizationReader
import com.carlosamaral.petlives.organization.application.AddressDto
import com.carlosamaral.petlives.organization.application.AddressService
import com.carlosamaral.petlives.organization.application.CompanyDto
import com.carlosamaral.petlives.organization.application.CompanyService
import com.carlosamaral.petlives.organization.application.CompanySummaryDto
import com.carlosamaral.petlives.shared.domain.Page
import com.carlosamaral.petlives.shared.domain.PageRequest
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

/** C1–C5 (`/api/admin/v1/companies`). */
@RestController
@RequestMapping("/api/admin/v1/companies")
@PreAuthorize("hasRole('ADMIN')")
class AdminCompanyController(private val service: CompanyService, private val reader: OrganizationReader) {

    @GetMapping
    fun list(
        @RequestParam(required = false) q: String?,
        @RequestParam(required = false) status: String?,
        @RequestParam(required = false) sort: String?,
        @RequestParam(required = false) cursor: String?,
        @RequestParam(required = false) limit: Int?,
    ): Page<CompanyDto> = reader.adminCompanies(q, status, PageRequest.of(cursor, limit, sort))

    @GetMapping("/{id}")
    fun get(@PathVariable id: UUID): CompanyDto = service.get(id)

    @PostMapping
    fun create(@RequestBody body: JsonNode): ResponseEntity<CompanyDto> {
        val (dto, created) = service.create(body)
        return ResponseEntity.status(if (created) HttpStatus.CREATED else HttpStatus.OK).body(dto)
    }

    @PatchMapping("/{id}")
    fun patch(@PathVariable id: UUID, @RequestBody body: JsonNode): CompanyDto = service.patch(id, body)

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    fun delete(@PathVariable id: UUID) = service.delete(id)
}

/** D1–D5 (`/api/admin/v1/addresses`). */
@RestController
@RequestMapping("/api/admin/v1/addresses")
@PreAuthorize("hasRole('ADMIN')")
class AdminAddressController(private val service: AddressService, private val reader: OrganizationReader) {

    @GetMapping
    fun list(
        @RequestParam(required = false) companyId: UUID?,
        @RequestParam(required = false) q: String?,
        @RequestParam(required = false) type: String?,
        @RequestParam(required = false) status: String?,
        @RequestParam(required = false) sort: String?,
        @RequestParam(required = false) cursor: String?,
        @RequestParam(required = false) limit: Int?,
    ): Page<AddressDto> = reader.adminAddresses(companyId, q, type, status, PageRequest.of(cursor, limit, sort))

    @GetMapping("/{id}")
    fun get(@PathVariable id: UUID): AddressDto = service.get(id)

    @PostMapping
    fun create(@RequestBody body: JsonNode): ResponseEntity<AddressDto> {
        val (dto, created) = service.create(body)
        return ResponseEntity.status(if (created) HttpStatus.CREATED else HttpStatus.OK).body(dto)
    }

    @PatchMapping("/{id}")
    fun patch(@PathVariable id: UUID, @RequestBody body: JsonNode): AddressDto = service.patch(id, body)

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    fun delete(@PathVariable id: UUID) = service.delete(id)
}

/** W1 e W2: filtros "Local" do portal, restritos ao escopo do usuário (todos os perfis). */
@RestController
@RequestMapping("/api/web/v1")
class WebOrganizationController(private val reader: OrganizationReader) {

    @GetMapping("/companies")
    fun companies(
        @RequestParam(required = false) q: String?,
        @RequestParam(required = false) cursor: String?,
        @RequestParam(required = false) limit: Int?,
    ): Page<CompanySummaryDto> = reader.scopedCompanies(q, PageRequest.of(cursor, limit, null))

    @GetMapping("/addresses")
    fun addresses(
        @RequestParam(required = false) companyId: UUID?,
        @RequestParam(required = false) q: String?,
        @RequestParam(required = false) cursor: String?,
        @RequestParam(required = false) limit: Int?,
    ): Page<AddressDto> = reader.scopedAddresses(companyId, q, PageRequest.of(cursor, limit, null))
}
