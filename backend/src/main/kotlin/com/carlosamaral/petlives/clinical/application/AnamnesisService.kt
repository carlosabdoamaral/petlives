package com.carlosamaral.petlives.clinical.application

import com.carlosamaral.petlives.shared.clinicalcommon.ClinicalGuard
import com.carlosamaral.petlives.clinical.adapter.persistence.AnamnesisRow
import com.carlosamaral.petlives.clinical.adapter.persistence.ClinicalCatalogReader
import com.carlosamaral.petlives.clinical.adapter.persistence.ClinicalRepository
import com.carlosamaral.petlives.clinical.adapter.persistence.EncounterRow
import com.carlosamaral.petlives.clinical.adapter.persistence.RowMeta
import com.carlosamaral.petlives.clinical.domain.AnamnesisRules
import com.carlosamaral.petlives.clinical.domain.EventTimes
import com.carlosamaral.petlives.organization.application.readClientId
import com.carlosamaral.petlives.shared.audit.AuditAction
import com.carlosamaral.petlives.shared.audit.AuditWriter
import com.carlosamaral.petlives.shared.domain.FieldError
import com.carlosamaral.petlives.shared.domain.ProblemException
import com.carlosamaral.petlives.shared.domain.ProblemType
import com.carlosamaral.petlives.shared.domain.Problems
import com.carlosamaral.petlives.shared.domain.Uuid7
import com.carlosamaral.petlives.shared.integration.SyncConflictRecorder
import com.carlosamaral.petlives.shared.security.CurrentUser
import com.carlosamaral.petlives.shared.security.ScopeService
import com.carlosamaral.petlives.shared.web.SourceDeviceResolver
import java.time.Clock
import java.util.UUID
import org.springframework.beans.factory.ObjectProvider
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import tools.jackson.databind.JsonNode

data class AnamnesisWrite(val dto: AnamnesisDto, val created: Boolean, val divergent: Boolean = false)

/** E5 (anamnese) e R2 (correção). */
@Service
class AnamnesisService(
    private val repo: ClinicalRepository,
    private val catalog: ClinicalCatalogReader,
    private val mapper: ClinicalMapper,
    private val scope: ScopeService,
    private val guard: ClinicalGuard,
    private val audit: AuditWriter,
    private val devices: SourceDeviceResolver,
    private val conflicts: ObjectProvider<SyncConflictRecorder>,
    private val clock: Clock,
) {
    @Transactional
    fun create(encounterId: UUID, body: JsonNode, opts: WriteOpts = WriteOpts()): AnamnesisWrite {
        val user = guard.creator()
        val encounter = repo.scopedEncounter(encounterId, forUpdate = true) ?: throw Problems.notFound("Atendimento não encontrado.")
        if (encounter.status != "OPEN") throw ProblemException(ProblemType.ENCOUNTER_NOT_OPEN, "O atendimento já foi finalizado; use uma correção.")
        return write(user, encounter, null, body, opts)
    }

    @Transactional
    fun correct(anamnesisId: UUID, body: JsonNode, opts: WriteOpts = WriteOpts()): AnamnesisWrite {
        val user = guard.corrector()
        val previous = repo.anamnesis(anamnesisId) ?: throw Problems.notFound("Anamnese não encontrada.")
        val encounter = repo.scopedEncounter(previous.encounterId) ?: throw Problems.notFound("Anamnese não encontrada.")
        scope.requireAnimal(previous.animalId)
        if (previous.meta.rejectedByConflictId != null) throw ProblemException(ProblemType.VERSION_REJECTED, "Esta versão foi preterida em um conflito e não pode ser corrigida.")
        return write(user, encounter, previous, body, opts)
    }

    fun sameContent(row: AnamnesisRow, body: JsonNode): Boolean {
        val template = body.get("templateId")?.takeIf { it.isString }?.stringValue()
        val free = body.get("freeText")?.takeIf { it.isString }?.stringValue()?.trim()?.ifEmpty { null }
        val eventAt = body.get("eventAt")?.takeIf { it.isString }?.stringValue()?.let { runCatching { java.time.Instant.parse(it).truncatedTo(java.time.temporal.ChronoUnit.MICROS) }.getOrNull() }
        return template == row.templateId.toString() && body.get("answers") == row.answers && free == row.freeText && eventAt == row.meta.eventAt
    }

    private fun write(user: CurrentUser, encounter: EncounterRow, previous: AnamnesisRow?, body: JsonNode, opts: WriteOpts): AnamnesisWrite {
        val r = BodyReader.of(body)
        val id = readClientId(body, r.errors)
        id?.let { existing ->
            repo.anamnesis(existing)?.let { row ->
                if (row.encounterId == encounter.id && sameContent(row, body)) return AnamnesisWrite(mapper.anamneses(listOf(row)).single(), created = false)
                throw ProblemException(ProblemType.ID_ALREADY_USED, "Este identificador já foi usado por outro registro.")
            }
        }
        val templateId = r.uuid("templateId", required = true)
        val answers = body.get("answers")
        if (answers == null || answers.isNull) r.errors.add("answers", "REQUIRED", "Campo obrigatório.")
        val freeText = r.string("freeText", 20000)
        val eventAt = r.instant("eventAt", required = true)
        val recordedAtIn = r.instant("recordedAt")
        val reason = if (previous != null) r.string("correctionReason", 500, required = true, min = 5) else null
        r.errors.throwIfAny()
        val now = clock.instant()
        if (EventTimes.isInFuture(eventAt!!, now)) throw EncounterService.eventInFuture("eventAt")

        val animal = catalog.animal(encounter.animalId) ?: throw Problems.notFound("Animal não encontrado.")
        val template = catalog.template(templateId!!)
        if (template == null || (template.speciesId != null && template.speciesId != animal.speciesId)) {
            throw Problems.validation(listOf(FieldError("templateId", "INVALID_OPTION", "Modelo de anamnese inválido para ${animal.speciesLabel}.", templateId)))
        }
        val answerErrors = AnamnesisRules.validate(template.sections, answers!!)
        if (answerErrors.isNotEmpty()) throw Problems.validation(answerErrors)

        if (previous == null && repo.hasVigenteAnamnesis(encounter.id)) {
            throw ProblemException(ProblemType.ANAMNESIS_ALREADY_RECORDED, "Este atendimento já tem anamnese; altere por correção.")
        }
        val siblings = previous?.let { p -> repo.anamnesesByIds(repo.childrenOf("anamnesis", p.id)).filter { it.meta.rejectedByConflictId == null } } ?: emptyList()
        val divergent = siblings.isNotEmpty()

        val newId = id ?: Uuid7.generate()
        val row = AnamnesisRow(
            newId, encounter.id, animal.id, previous?.addressId ?: encounter.addressId, template.id, template.ruleVersion, answers, freeText,
            RowMeta(eventAt, opts.recordedAt ?: recordedAtIn ?: now, opts.offline, now, user.id, devices.resolve(user.profile).name, previous?.id, reason, divergent, null, 1),
        )
        repo.insertAnamnesis(row, user.id, row.meta.sourceDevice)
        if (divergent) {
            repo.markDivergent("anamnesis", siblings.map { it.id })
            conflicts.getIfAvailable()?.recordDivergentCorrection(
                "anamnesis", previous!!.id, siblings.map { it.id } + newId, row.addressId, user.id, siblings.first().meta.createdBy, null,
            )
        }
        // Respostas e texto livre são clínicos e podem ter dado pessoal: o audit guarda só metadados (regra de ouro 9).
        audit.record(
            if (previous == null) AuditAction.CREATE else AuditAction.CORRECT, "anamnesis", newId, row.addressId,
            AuditWriter.created(mapOf("templateId" to template.id, "templateVersion" to template.ruleVersion, "eventAt" to eventAt)),
            previous?.let { mapOf("previousVersionId" to it.id, "correctionReason" to reason, "divergent" to divergent) },
        )
        return AnamnesisWrite(mapper.anamneses(listOf(repo.anamnesis(newId)!!)).single(), created = true, divergent = divergent)
    }
}
