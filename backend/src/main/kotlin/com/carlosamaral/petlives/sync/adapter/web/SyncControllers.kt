package com.carlosamaral.petlives.sync.adapter.web

import com.carlosamaral.petlives.shared.domain.Page
import com.carlosamaral.petlives.shared.domain.PageRequest
import com.carlosamaral.petlives.shared.domain.Problems
import com.carlosamaral.petlives.sync.adapter.persistence.ConflictFilter
import com.carlosamaral.petlives.sync.application.SyncConflictDto
import com.carlosamaral.petlives.sync.application.SyncConflictService
import com.carlosamaral.petlives.sync.application.SyncPullResponse
import com.carlosamaral.petlives.sync.application.SyncPullService
import com.carlosamaral.petlives.sync.application.SyncPushResponse
import com.carlosamaral.petlives.sync.application.SyncPushService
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

/** Y2 e Y3 (`/api/mobile/v1/sync`). ADMIN fica de fora pelo SecurityConfig (403). */
@RestController
@RequestMapping("/api/mobile/v1/sync")
class MobileSyncController(private val push: SyncPushService, private val pull: SyncPullService) {

    /** O corpo chega em bytes para medir o limite de 5 MB e responder 400 só para corpo malformado. */
    @PostMapping("/push")
    @PreAuthorize("hasAnyRole('VET','TUTOR')")
    fun push(@RequestBody body: ByteArray): SyncPushResponse = push.push(body)

    @GetMapping("/pull")
    @PreAuthorize("hasAnyRole('VET','OBSERVER','TUTOR')")
    fun pull(@RequestParam(required = false, defaultValue = "0") cursor: Long, @RequestParam(required = false) limit: Int?): SyncPullResponse {
        if (cursor < 0) throw Problems.validation("cursor", "OUT_OF_RANGE", "O cursor não pode ser negativo.")
        if (limit != null && limit < 1) throw Problems.validation("limit", "OUT_OF_RANGE", "O limite deve ser positivo.")
        return pull.pull(cursor, limit)
    }
}

/** S1–S3 (`/api/web/v1/sync-conflicts`): ADMIN e VET; OBSERVER e TUTOR recebem 403. */
@RestController
@RequestMapping("/api/web/v1/sync-conflicts")
@PreAuthorize("hasAnyRole('ADMIN','VET')")
class SyncConflictController(private val service: SyncConflictService) {

    @GetMapping
    fun list(
        @RequestParam(required = false, defaultValue = "OPEN") state: String,
        @RequestParam(required = false) kind: String?,
        @RequestParam(required = false) entity: String?,
        @RequestParam(required = false) addressId: UUID?,
        @RequestParam(required = false) clientUserId: UUID?,
        @RequestParam(required = false) sourceDevice: String?,
        @RequestParam(required = false) sort: String?,
        @RequestParam(required = false) cursor: String?,
        @RequestParam(required = false) limit: Int?,
    ): Page<SyncConflictDto> {
        if (state !in setOf("OPEN", "RESOLVED")) throw Problems.validation("state", "INVALID_VALUE", "Use OPEN ou RESOLVED.")
        if (kind != null && kind !in setOf("FIELD", "EDIT_AFTER_DELETE", "DIVERGENT_CORRECTION")) throw Problems.validation("kind", "INVALID_VALUE", "Tipo de conflito inválido.")
        if (sourceDevice != null && sourceDevice !in setOf("APP_ANDROID", "APP_IOS", "WEB_PORTAL", "TUTOR_PORTAL", "SYSTEM")) throw Problems.validation("sourceDevice", "INVALID_VALUE", "Origem inválida.")
        return service.list(ConflictFilter(state, kind, entity, addressId, clientUserId, sourceDevice), PageRequest.of(cursor, limit, sort))
    }

    @GetMapping("/{id}")
    fun get(@PathVariable id: UUID): SyncConflictDto = service.get(id)

    @PostMapping("/{id}/resolve")
    fun resolve(@PathVariable id: UUID, @RequestBody body: JsonNode): SyncConflictDto = service.resolve(id, body)
}
