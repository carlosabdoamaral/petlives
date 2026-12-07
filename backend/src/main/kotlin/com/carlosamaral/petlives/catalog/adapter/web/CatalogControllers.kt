package com.carlosamaral.petlives.catalog.adapter.web

import com.carlosamaral.petlives.catalog.adapter.persistence.CatalogFilter
import com.carlosamaral.petlives.catalog.application.CatalogBundleService
import com.carlosamaral.petlives.catalog.application.CatalogService
import com.carlosamaral.petlives.catalog.application.CatalogSuggestionDto
import com.carlosamaral.petlives.catalog.application.SuggestionService
import com.carlosamaral.petlives.shared.domain.Page
import com.carlosamaral.petlives.shared.domain.PageRequest
import java.util.UUID
import org.springframework.http.CacheControl
import org.springframework.http.HttpHeaders
import org.springframework.http.HttpStatus
import org.springframework.http.ResponseEntity
import org.springframework.security.access.prepost.PreAuthorize
import org.springframework.web.bind.annotation.DeleteMapping
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PatchMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestHeader
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.ResponseStatus
import org.springframework.web.bind.annotation.RestController
import tools.jackson.databind.JsonNode

/** K1–K6 (`/api/admin/v1/catalogs/{catalog}`), só ADMIN. */
@RestController
@RequestMapping("/api/admin/v1/catalogs/{catalog}")
@PreAuthorize("hasRole('ADMIN')")
class AdminCatalogController(private val service: CatalogService) {

    @GetMapping
    fun list(
        @PathVariable catalog: String,
        @RequestParam(required = false) q: String?,
        @RequestParam(required = false) speciesId: UUID?,
        @RequestParam(required = false) active: Boolean?,
        @RequestParam(required = false) validated: Boolean?,
        @RequestParam(required = false, defaultValue = "false") includeRetired: Boolean,
        @RequestParam(required = false) sort: String?,
        @RequestParam(required = false) cursor: String?,
        @RequestParam(required = false) limit: Int?,
    ): Page<Map<String, Any?>> =
        service.list(service.descriptor(catalog), CatalogFilter(q, speciesId, active, validated, includeRetired), PageRequest.of(cursor, limit, sort))

    @GetMapping("/{id}")
    fun get(@PathVariable catalog: String, @PathVariable id: UUID): Map<String, Any?> = service.get(service.descriptor(catalog), id)

    @PostMapping
    fun create(@PathVariable catalog: String, @RequestBody body: JsonNode): ResponseEntity<Map<String, Any?>> {
        val result = service.create(service.descriptor(catalog), body)
        return ResponseEntity.status(if (result.created) HttpStatus.CREATED else HttpStatus.OK).body(result.dto)
    }

    /** 200 (edição no lugar) ou 201 (catálogo versionado: nova linha `ruleVersion + 1`). */
    @PatchMapping("/{id}")
    fun patch(@PathVariable catalog: String, @PathVariable id: UUID, @RequestBody body: JsonNode): ResponseEntity<Map<String, Any?>> {
        val d = service.descriptor(catalog)
        val result = service.patch(d, id, body)
        return ResponseEntity.status(if (d.versioned && result.created) HttpStatus.CREATED else HttpStatus.OK).body(result.dto)
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    fun delete(@PathVariable catalog: String, @PathVariable id: UUID) = service.retire(service.descriptor(catalog), id)

    @PostMapping("/{id}/validate")
    fun validate(@PathVariable catalog: String, @PathVariable id: UUID): Map<String, Any?> = service.validate(service.descriptor(catalog), id)
}

/** K7 e K8 (`/api/admin/v1/catalog-suggestions`). */
@RestController
@RequestMapping("/api/admin/v1/catalog-suggestions")
@PreAuthorize("hasRole('ADMIN')")
class AdminSuggestionController(private val service: SuggestionService) {

    @GetMapping
    fun list(
        @RequestParam(required = false) status: String?,
        @RequestParam(required = false) catalog: String?,
        @RequestParam(required = false) cursor: String?,
        @RequestParam(required = false) limit: Int?,
    ): Page<CatalogSuggestionDto> = service.list(status, catalog, PageRequest.of(cursor, limit, null))

    @PostMapping("/{id}/review")
    fun review(@PathVariable id: UUID, @RequestBody body: JsonNode): CatalogSuggestionDto = service.review(id, body)
}

/** W4 (`POST /api/web/v1/catalog-suggestions`), só VET. */
@RestController
@RequestMapping("/api/web/v1/catalog-suggestions")
class WebSuggestionController(private val service: SuggestionService) {

    @PostMapping
    @PreAuthorize("hasRole('VET')")
    @ResponseStatus(HttpStatus.CREATED)
    fun create(@RequestBody body: JsonNode): CatalogSuggestionDto = service.create(body)
}

/**
 * W3 (`GET /api/web/v1/catalogs`) e Y1 (`GET /api/mobile/v1/catalogs`): pacote completo dos catálogos ativos.
 * `ETag` = versão do catálogo; `If-None-Match` com a versão atual → 304. No mobile, `?version=` igual à atual → `{version, upToDate: true}`.
 */
@RestController
@RequestMapping("/api/web/v1/catalogs", "/api/mobile/v1/catalogs")
class CatalogBundleController(private val service: CatalogBundleService) {

    @GetMapping
    fun bundle(
        @RequestParam(required = false) version: Long?,
        @RequestHeader(HttpHeaders.IF_NONE_MATCH, required = false) ifNoneMatch: String?,
    ): ResponseEntity<Map<String, Any?>> {
        val current = service.currentVersion()
        val etag = "\"cv-$current\""
        val headers = HttpHeaders().apply { eTag = etag; cacheControl = CacheControl.noCache().headerValue }
        if (ifNoneMatch != null && ifNoneMatch.split(',').map { it.trim().removePrefix("W/") }.any { it == etag || it == "*" }) {
            return ResponseEntity.status(HttpStatus.NOT_MODIFIED).headers(headers).build()
        }
        if (version != null && version == current) {
            return ResponseEntity.ok().headers(headers).body(linkedMapOf("version" to current, "upToDate" to true))
        }
        return ResponseEntity.ok().headers(headers).body(service.build())
    }
}
