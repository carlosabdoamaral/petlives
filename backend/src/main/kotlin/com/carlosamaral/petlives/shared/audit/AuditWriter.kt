package com.carlosamaral.petlives.shared.audit

import com.carlosamaral.petlives.shared.domain.LastWriteWins
import com.carlosamaral.petlives.shared.domain.Profile
import com.carlosamaral.petlives.shared.domain.SourceDevice
import com.carlosamaral.petlives.shared.security.ScopeService
import com.carlosamaral.petlives.shared.web.CorrelationIdFilter
import com.carlosamaral.petlives.shared.web.SourceDeviceResolver
import java.util.UUID
import org.springframework.jdbc.core.simple.JdbcClient
import org.springframework.stereotype.Component
import tools.jackson.databind.ObjectMapper

/** Valores de `audit_log.action` (modelo-dados §3.12). */
enum class AuditAction {
    CREATE, UPDATE, DELETE, CORRECT, STATE_CHANGE, LOGIN, LOGIN_FAILED, LOGOUT, PASSWORD_RESET, CONFLICT_RESOLVE, EXPORT, ANONYMIZE, VALIDATE
}

/** Quem agiu. `userId` nulo = sistema (job/seed) ou tentativa de login sem usuário identificado. */
data class AuditActor(val userId: UUID?, val profile: Profile?)

/**
 * Grava `audit_log` (append-only; regra de ouro 9: sem PII em claro). Toda escrita de módulo chama [record] na mesma
 * transação. `changes` = `{campo: {old, new}}` — use [diff] com `maskedFields` para campos pessoais (ficam `{"changed": true}`).
 * Autor, `source_device`, `device_id` e `correlation_id` vêm da requisição quando não informados.
 */
@Component
class AuditWriter(
    private val jdbc: JdbcClient,
    private val mapper: ObjectMapper,
    private val scope: ScopeService,
    private val devices: SourceDeviceResolver,
) {
    fun record(
        action: AuditAction,
        entity: String?,
        entityId: UUID?,
        addressId: UUID? = null,
        changes: Map<String, Any?>? = null,
        metadata: Map<String, Any?>? = null,
        actor: AuditActor? = null,
        sourceDevice: SourceDevice? = null,
    ) {
        val resolvedActor = actor ?: scope.currentOrNull()?.let { AuditActor(it.id, it.profile) } ?: AuditActor(null, null)
        val device = sourceDevice ?: devices.resolve(resolvedActor.profile)
        jdbc.sql(
            """
            INSERT INTO audit_log (actor_user_id, actor_profile, source_device, device_id, correlation_id, action, entity, entity_id, address_id, changes, metadata)
            VALUES (:actorId, :actorProfile, :device, :deviceId, :correlationId, :action, :entity, :entityId, :addressId, CAST(:changes AS jsonb), CAST(:metadata AS jsonb))
            """.trimIndent(),
        )
            .param("actorId", resolvedActor.userId)
            .param("actorProfile", resolvedActor.profile?.name)
            .param("device", device.name)
            .param("deviceId", devices.deviceId())
            .param("correlationId", CorrelationIdFilter.current())
            .param("action", action.name)
            .param("entity", entity)
            .param("entityId", entityId)
            .param("addressId", addressId)
            .param("changes", changes?.let { mapper.writeValueAsString(it) })
            .param("metadata", metadata?.let { mapper.writeValueAsString(it) })
            .update()
    }

    companion object {
        /** `{campo: {old, new}}` só dos campos que mudaram; campos em [maskedFields] saem como `{"changed": true}` (PII). */
        fun diff(before: Map<String, Any?>, after: Map<String, Any?>, maskedFields: Set<String> = emptySet()): Map<String, Any?> {
            val result = LinkedHashMap<String, Any?>()
            for ((field, newValue) in after) {
                val oldValue = before[field]
                if (LastWriteWins.sameValue(oldValue, newValue)) continue
                result[field] = if (field in maskedFields) mapOf("changed" to true) else mapOf("old" to oldValue, "new" to newValue)
            }
            return result
        }

        /** Criação: `{campo: {new}}`, com máscara para PII. */
        fun created(values: Map<String, Any?>, maskedFields: Set<String> = emptySet()): Map<String, Any?> =
            values.mapValues { (field, value) -> if (field in maskedFields) mapOf("changed" to true) else mapOf("new" to value) }
    }
}
