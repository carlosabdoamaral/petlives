package com.carlosamaral.petlives.privacy.application

import com.carlosamaral.petlives.registry.application.AnimalDetailDto
import com.carlosamaral.petlives.registry.application.AnimalService
import com.carlosamaral.petlives.shared.audit.AuditAction
import com.carlosamaral.petlives.shared.audit.AuditWriter
import com.carlosamaral.petlives.shared.domain.FieldErrors
import com.carlosamaral.petlives.shared.domain.ProblemException
import com.carlosamaral.petlives.shared.domain.ProblemType
import com.carlosamaral.petlives.shared.domain.Problems
import com.carlosamaral.petlives.shared.persistence.instant
import com.carlosamaral.petlives.shared.persistence.uuid
import com.carlosamaral.petlives.shared.security.ScopeService
import com.carlosamaral.petlives.shared.web.SourceDeviceResolver
import com.fasterxml.jackson.annotation.JsonUnwrapped
import java.time.Clock
import java.time.Instant
import java.util.UUID
import org.springframework.jdbc.core.simple.JdbcClient
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import tools.jackson.databind.JsonNode
import tools.jackson.databind.ObjectMapper

data class PersonalDataTutor(val id: UUID, val name: String, val phone: String?, val email: String?, val createdAt: Instant)

/**
 * Animal do titular com os registros clínicos. Os registros saem como as linhas da tabela do módulo dono (chaves em
 * camelCase): o contrato prevê os DTOs de cada módulo clínico, que o privacy não importa (ADR-020).
 */
data class PersonalDataAnimal(
    @get:JsonUnwrapped val animal: AnimalDetailDto,
    val measurements: List<JsonNode>,
    val vaccinations: List<JsonNode>,
    val reproductiveEvents: List<JsonNode>,
    val feedingExecutions: List<JsonNode>,
)

data class PersonalDataExport(val generatedAt: Instant, val tutor: PersonalDataTutor, val animals: List<PersonalDataAnimal>)

data class AnonymizeResponse(val tutorId: UUID, val anonymizedAt: Instant, val userDeactivated: Boolean)

/** P1 e P3: exportação dos dados pessoais do tutor em JSON (RF-B12). Grava `audit_log` `EXPORT`. */
@Service
class PersonalDataService(
    private val jdbc: JdbcClient,
    private val animals: AnimalService,
    private val scope: ScopeService,
    private val audit: AuditWriter,
    private val mapper: ObjectMapper,
    private val clock: Clock,
) {
    private val clinicalTables = mapOf(
        "measurement" to "measurements", "vaccination" to "vaccinations", "reproductive_event" to "reproductiveEvents", "feeding_execution" to "feedingExecutions",
    )

    @Transactional
    fun exportFor(tutorId: UUID, via: String): PersonalDataExport {
        val tutor = jdbc.sql("SELECT id, name, phone, email, created_at FROM tutor WHERE id = :id").param("id", tutorId).query { rs, _ ->
            PersonalDataTutor(rs.uuid("id"), rs.getString("name"), rs.getString("phone"), rs.getString("email"), rs.instant("created_at"))
        }.optional().orElseThrow { Problems.notFound("Tutor não encontrado.") }

        val animalIds = jdbc.sql("SELECT id FROM animal WHERE tutor_id = :t AND deleted_at IS NULL ORDER BY lower(name), id").param("t", tutorId)
            .query { rs, _ -> rs.uuid("id") }.list()
        val data = animalIds.mapNotNull { id ->
            val detail = runCatching { animals.get(id) }.getOrNull() ?: return@mapNotNull null
            val byKey = clinicalTables.mapValues { (table, _) -> rows(table, id) }
            PersonalDataAnimal(detail, byKey.getValue("measurement"), byKey.getValue("vaccination"), byKey.getValue("reproductive_event"), byKey.getValue("feeding_execution"))
        }
        audit.record(AuditAction.EXPORT, "tutor", tutorId, metadata = mapOf("via" to via, "animals" to data.size))
        return PersonalDataExport(Instant.now(clock), tutor, data)
    }

    /** Linhas de uma tabela clínica (se o módulo dono já existe neste banco). */
    private fun rows(table: String, animalId: UUID): List<JsonNode> {
        val exists = jdbc.sql("SELECT to_regclass(:t) IS NOT NULL").param("t", table).query(Boolean::class.java).single()
        if (!exists) return emptyList()
        return jdbc.sql("SELECT CAST(to_jsonb(t) AS text) FROM $table t WHERE t.animal_id = :a ORDER BY t.created_at, t.id").param("a", animalId)
            .query { rs, _ -> camel(mapper.readTree(rs.getString(1))) }.list()
    }

    private fun camel(node: JsonNode): JsonNode {
        val out = mapper.createObjectNode()
        node.properties().forEach { (name, value) ->
            if (name == "server_seq" || name == "server_txid") return@forEach
            out.set(name.replace(Regex("_([a-z0-9])")) { it.groupValues[1].uppercase() }, value)
        }
        return out
    }
}

/** P2: anonimização do tutor. Irreversível; dados clínicos dos animais ficam. */
@Service
class AnonymizationService(
    private val jdbc: JdbcClient,
    private val scope: ScopeService,
    private val audit: AuditWriter,
    private val devices: SourceDeviceResolver,
    private val clock: Clock,
) {
    @Transactional
    fun anonymize(tutorId: UUID, body: JsonNode): AnonymizeResponse {
        val errors = FieldErrors()
        if (!body.isObject) errors.add("body", "INVALID_FORMAT", "O corpo deve ser um objeto JSON.")
        else body.propertyNames().filter { it != "confirmation" && it != "reason" }.forEach { errors.add(it, "UNKNOWN_FIELD", "Campo desconhecido.") }
        if (body.get("confirmation")?.takeIf { it.isString }?.stringValue() != "ANONIMIZAR") errors.add("confirmation", "INVALID_VALUE", "Digite ANONIMIZAR para confirmar.")
        val reason = body.get("reason")?.takeIf { it.isString }?.stringValue()?.trim()
        if (reason.isNullOrEmpty()) errors.add("reason", "REQUIRED", "Informe o motivo.")
        else if (reason.length > 500) errors.add("reason", "INVALID_FORMAT", "Máximo de 500 caracteres.")
        errors.throwIfAny()

        val anonymized = jdbc.sql("SELECT anonymized_at IS NOT NULL FROM tutor WHERE id = :id FOR UPDATE").param("id", tutorId).query(Boolean::class.java)
            .optional().orElseThrow { Problems.notFound("Tutor não encontrado.") }
        if (anonymized) throw ProblemException(ProblemType.TUTOR_ALREADY_ANONYMIZED, "Este tutor já foi anonimizado.")

        val actor = scope.current()
        val device = devices.resolve(actor.profile).name
        val now = Instant.now(clock)

        // O gatilho de sincronização avança version/server_seq: o próximo pull manda DELETE do tutor aos aparelhos.
        jdbc.sql(
            "UPDATE tutor SET name = 'Tutor anonimizado', phone = NULL, email = NULL, field_versions = '{}'::jsonb, anonymized_at = :now, anonymized_by = :by, updated_by = :by, source_device = :d WHERE id = :id",
        ).param("now", java.time.OffsetDateTime.ofInstant(now, java.time.ZoneOffset.UTC)).param("by", actor.id).param("d", device).param("id", tutorId).update()

        val userIds = jdbc.sql("SELECT id FROM app_user WHERE tutor_id = :t").param("t", tutorId).query { rs, _ -> rs.uuid("id") }.list()
        if (userIds.isNotEmpty()) {
            jdbc.sql(
                "UPDATE app_user SET status = 'INACTIVE', name = 'Tutor anonimizado', email = 'anonimizado-' || id || '@anonimizado.invalid', updated_by = :by, source_device = :d WHERE id IN (:ids)",
            ).param("by", actor.id).param("d", device).param("ids", userIds).update()
            jdbc.sql("UPDATE refresh_token SET revoked_at = now() WHERE user_id IN (:ids) AND revoked_at IS NULL").param("ids", userIds).update()
            jdbc.sql("UPDATE password_reset_token SET used_at = now() WHERE user_id IN (:ids) AND used_at IS NULL").param("ids", userIds).update()
        }

        val redacted = "'{\"redacted\":true}'::jsonb"
        jdbc.sql(
            "UPDATE sync_conflict SET server_value = CASE WHEN server_value IS NULL THEN NULL ELSE $redacted END, " +
                "client_value = CASE WHEN client_value IS NULL THEN NULL ELSE $redacted END, " +
                "resolved_value = CASE WHEN resolved_value IS NULL THEN NULL ELSE $redacted END, updated_by = :by, source_device = :d " +
                "WHERE entity = 'tutor' AND entity_id = :id",
        ).param("by", actor.id).param("d", device).param("id", tutorId).update()
        jdbc.sql("UPDATE sync_operation SET response = $redacted WHERE entity = 'tutor' AND entity_id = :id").param("id", tutorId).update()

        audit.record(
            AuditAction.ANONYMIZE, "tutor", tutorId,
            metadata = mapOf("reason" to reason, "userDeactivated" to userIds.isNotEmpty()),
        )
        return AnonymizeResponse(tutorId, now, userIds.isNotEmpty())
    }
}
