package com.carlosamaral.petlives.audit.adapter.web

import com.carlosamaral.petlives.audit.application.AuditFilter
import com.carlosamaral.petlives.audit.application.AuditQueryService
import com.carlosamaral.petlives.shared.audit.AuditLogEntryDto
import com.carlosamaral.petlives.shared.domain.FieldError
import com.carlosamaral.petlives.shared.domain.Page
import com.carlosamaral.petlives.shared.domain.PageRequest
import com.carlosamaral.petlives.shared.domain.Problems
import java.time.Instant
import java.time.format.DateTimeParseException
import java.util.UUID
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RestController

/** L1 (`/api/admin/v1/audit-log`): só ADMIN (o SecurityConfig já restringe o prefixo). */
@RestController
@RequestMapping("/api/admin/v1/audit-log")
class AuditController(private val service: AuditQueryService) {

    @GetMapping
    fun list(
        @RequestParam(required = false) entity: String?,
        @RequestParam(required = false) entityId: UUID?,
        @RequestParam(required = false) actorUserId: UUID?,
        @RequestParam(required = false) action: String?,
        @RequestParam(required = false) addressId: UUID?,
        @RequestParam(required = false) from: String?,
        @RequestParam(required = false) to: String?,
        @RequestParam(required = false) sort: String?,
        @RequestParam(required = false) cursor: String?,
        @RequestParam(required = false) limit: Int?,
    ): Page<AuditLogEntryDto> =
        service.search(AuditFilter(entity, entityId, actorUserId, action, addressId, instant("from", from), instant("to", to)), PageRequest.of(cursor, limit, sort))

    private fun instant(name: String, value: String?): Instant? =
        value?.takeIf { it.isNotBlank() }?.let {
            try {
                Instant.parse(it)
            } catch (e: DateTimeParseException) {
                throw Problems.validation(listOf(FieldError(name, "INVALID_FORMAT", "Use data e hora ISO-8601 em UTC (2026-09-30T11:52:00Z).")))
            }
        }
}
