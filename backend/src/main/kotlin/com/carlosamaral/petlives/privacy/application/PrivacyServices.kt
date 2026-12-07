package com.carlosamaral.petlives.privacy.application

import com.carlosamaral.petlives.clinical.adapter.persistence.ClinicalRepository
import com.carlosamaral.petlives.clinical.application.ClinicalMapper
import com.carlosamaral.petlives.clinical.application.MeasurementDto
import com.carlosamaral.petlives.health.adapter.persistence.VaccinationRepository
import com.carlosamaral.petlives.health.application.VaccinationDto
import com.carlosamaral.petlives.health.application.VaccinationService
import com.carlosamaral.petlives.nutrition.adapter.persistence.NutritionRepository
import com.carlosamaral.petlives.nutrition.application.FeedingExecutionDto
import com.carlosamaral.petlives.nutrition.application.FeedingExecutionService
import com.carlosamaral.petlives.registry.application.AnimalDetailDto
import com.carlosamaral.petlives.registry.application.AnimalService
import com.carlosamaral.petlives.reproduction.adapter.persistence.ReproductionRepository
import com.carlosamaral.petlives.reproduction.application.ReproductiveEventDto
import com.carlosamaral.petlives.reproduction.application.ReproductiveEventService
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

data class PersonalDataTutor(val id: UUID, val name: String, val phone: String?, val email: String?, val createdAt: Instant)

/**
 * Animal do titular com os registros clínicos, todas as versões, como os DTOs de cada módulo dono (os mesmos de H1 e das listas).
 */
data class PersonalDataAnimal(
    @get:JsonUnwrapped val animal: AnimalDetailDto,
    val measurements: List<MeasurementDto>,
    val vaccinations: List<VaccinationDto>,
    val reproductiveEvents: List<ReproductiveEventDto>,
    val feedingExecutions: List<FeedingExecutionDto>,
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
    private val clinicalMapper: ClinicalMapper,
    private val clinical: ClinicalRepository,
    private val vaccinationService: VaccinationService,
    private val vaccinationRepo: VaccinationRepository,
    private val reproduction: ReproductiveEventService,
    private val reproductionRepo: ReproductionRepository,
    private val executions: FeedingExecutionService,
    private val nutritionRepo: NutritionRepository,
    private val clock: Clock,
) {

    @Transactional
    fun exportFor(tutorId: UUID, via: String): PersonalDataExport {
        val tutor = jdbc.sql("SELECT id, name, phone, email, created_at FROM tutor WHERE id = :id").param("id", tutorId).query { rs, _ ->
            PersonalDataTutor(rs.uuid("id"), rs.getString("name"), rs.getString("phone"), rs.getString("email"), rs.instant("created_at"))
        }.optional().orElseThrow { Problems.notFound("Tutor não encontrado.") }

        val animalIds = jdbc.sql("SELECT id FROM animal WHERE tutor_id = :t AND deleted_at IS NULL ORDER BY lower(name), id").param("t", tutorId)
            .query { rs, _ -> rs.uuid("id") }.list()
        val data = animalIds.mapNotNull { id ->
            val detail = runCatching { animals.get(id) }.getOrNull() ?: return@mapNotNull null
            PersonalDataAnimal(
                detail,
                clinicalMapper.measurements(clinical.measurementsByIds(ids("measurement", id))),
                vaccinationService.dtos(vaccinationRepo.findAllUnscoped(ids("vaccination", id))),
                reproduction.dtos(reproductionRepo.findAllUnscoped(ids("reproductive_event", id))),
                executions.dtos(nutritionRepo.executionsByIds(ids("feeding_execution", id))),
            )
        }
        audit.record(AuditAction.EXPORT, "tutor", tutorId, metadata = mapOf("via" to via, "animals" to data.size))
        return PersonalDataExport(Instant.now(clock), tutor, data)
    }

    /** Ids de todas as versões dos registros do animal na tabela (ordem de criação). */
    private fun ids(table: String, animalId: UUID): List<UUID> =
        jdbc.sql("SELECT id FROM $table WHERE animal_id = :a ORDER BY created_at, id").param("a", animalId).query { rs, _ -> rs.uuid("id") }.list()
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
