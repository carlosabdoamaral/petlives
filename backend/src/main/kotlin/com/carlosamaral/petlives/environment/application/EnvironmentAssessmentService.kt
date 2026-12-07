package com.carlosamaral.petlives.environment.application

import com.carlosamaral.petlives.environment.adapter.persistence.EnvItemRow
import com.carlosamaral.petlives.environment.adapter.persistence.EnvRow
import com.carlosamaral.petlives.environment.adapter.persistence.EnvironmentRepository
import com.carlosamaral.petlives.environment.domain.EnvironmentRules
import com.carlosamaral.petlives.shared.audit.AuditAction
import com.carlosamaral.petlives.shared.audit.AuditWriter
import com.carlosamaral.petlives.shared.clinicalcommon.AuthorshipFactory
import com.carlosamaral.petlives.shared.clinicalcommon.ClinicalGuard
import com.carlosamaral.petlives.shared.clinicalcommon.ClinicalLookups
import com.carlosamaral.petlives.shared.clinicalcommon.ContentCompare
import com.carlosamaral.petlives.shared.clinicalcommon.CorrectionSupport
import com.carlosamaral.petlives.shared.clinicalcommon.JsonIn
import com.carlosamaral.petlives.shared.clinicalcommon.WriteCtx
import com.carlosamaral.petlives.shared.clinicalcommon.WriteOutcome
import com.carlosamaral.petlives.shared.clinicalcommon.Written
import com.carlosamaral.petlives.shared.clinicalcommon.correctionReason
import com.carlosamaral.petlives.shared.domain.AddressRef
import com.carlosamaral.petlives.shared.domain.FieldErrors
import com.carlosamaral.petlives.shared.domain.Page
import com.carlosamaral.petlives.shared.domain.PageRequest
import com.carlosamaral.petlives.shared.domain.ProblemException
import com.carlosamaral.petlives.shared.domain.Problems
import com.carlosamaral.petlives.shared.domain.Uuid7
import com.carlosamaral.petlives.shared.integration.AlertEvaluationPort
import com.carlosamaral.petlives.shared.integration.ClinicalRecordSaved
import com.carlosamaral.petlives.shared.security.ScopeService
import java.time.Instant
import java.time.LocalDate
import java.util.UUID
import org.springframework.beans.factory.ObjectProvider
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import tools.jackson.databind.JsonNode

private val RATINGS = setOf("ADEQUATE", "PARTIAL", "INADEQUATE", "NOT_APPLICABLE")
private const val TABLE = "environment_assessment"

/** M1–M3 e R6: avaliação ambiental por endereço (RF-M18, VET-21). */
@Service
class EnvironmentAssessmentService(
    private val repo: EnvironmentRepository,
    private val guard: ClinicalGuard,
    private val scope: ScopeService,
    private val audit: AuditWriter,
    private val corrections: CorrectionSupport,
    private val content: ContentCompare,
    private val authorship: AuthorshipFactory,
    private val lookups: ClinicalLookups,
    private val alertPort: ObjectProvider<AlertEvaluationPort>,
) {

    // ------------------------------------------------------------------ leitura

    fun list(addressId: UUID?, from: LocalDate?, to: LocalDate?, request: PageRequest): Page<EnvironmentAssessmentDto> {
        val fromInstant = from?.atStartOfDay(guard.zone)?.toInstant()
        val toInstant = to?.plusDays(1)?.atStartOfDay(guard.zone)?.toInstant()
        val page = repo.page(addressId, fromInstant, toInstant, request)
        return Page(dtos(page.items), page.nextCursor, page.totalCount)
    }

    fun get(id: UUID): EnvironmentAssessmentDto = dtos(listOf(repo.find(id) ?: throw Problems.notFound("Avaliação ambiental não encontrada."))).single()

    fun dtos(rows: List<EnvRow>): List<EnvironmentAssessmentDto> {
        if (rows.isEmpty()) return emptyList()
        val items = repo.items(rows.map { it.id })
        val authors = authorship.authors(rows.map { it.meta.createdBy })
        return rows.map { toDto(it, items[it.id].orEmpty(), authors, alertsFor(it.id)) }
    }

    private fun alertsFor(id: UUID): List<Any> = alertPort.ifAvailable?.activeAlertsForRecord("environment_assessment", id).orEmpty()

    private fun toDto(r: EnvRow, items: List<EnvItemRow>, authors: Map<UUID, com.carlosamaral.petlives.shared.domain.AuthorRef>, alerts: List<Any>) =
        EnvironmentAssessmentDto(
            r.id, AddressRef(r.addressId, r.addressName, r.companyId), r.overallNote,
            items.map { EnvironmentItemDto(it.checklist, it.rating, it.note) },
            EnvironmentRules.summary(items.map { it.rating }).let { EnvironmentSummaryDto(it.adequate, it.partial, it.inadequate, it.notApplicable) },
            if (r.indexScore != null && r.indexBand != null) EnvironmentIndexDto(r.indexScore, r.indexBand) else null,
            alerts, authorship.authorship(r.meta, authors), r.previousVersionId, r.correctionReason, r.corrected,
        )

    // ------------------------------------------------------------------ escrita

    @Transactional
    fun create(body: JsonNode, ctx: WriteCtx = WriteCtx.WEB): Written<EnvironmentAssessmentDto> {
        val user = guard.creator()
        return write(user, body, ctx, base = null)
    }

    /** R6: ADMIN e VET; S-ADDR do registro original (404 fora do escopo). */
    @Transactional
    fun correct(baseId: UUID, body: JsonNode, ctx: WriteCtx = WriteCtx.WEB): Written<EnvironmentAssessmentDto> {
        val user = guard.corrector()
        val base = repo.find(baseId) ?: throw Problems.notFound("Avaliação ambiental não encontrada.")
        corrections.requireNotRejected(base.rejectedByConflictId)
        return write(user, body, ctx, base)
    }

    private class ItemInput(val checklistItemId: UUID, val rating: String, val note: String?)

    private fun write(user: com.carlosamaral.petlives.shared.security.CurrentUser, body: JsonNode, ctx: WriteCtx, base: EnvRow?): Written<EnvironmentAssessmentDto> {
        val errors = FieldErrors()
        val input = JsonIn(body, errors)
        val id = input.clientId()
        val bodyAddress = input.uuid("addressId", required = base == null)
        val eventAt = input.instant("eventAt", required = true)
        val recordedAt = input.instant("recordedAt")
        val overallNote = input.str("overallNote", max = 5000)
        val reason = if (base != null) input.correctionReason() else null
        val items = input.objects("items").mapNotNull { o ->
            val cid = o.uuid("checklistItemId", required = true)
            val rating = o.enum("rating", RATINGS, required = true)
            val note = o.str("note", max = 500)
            if (cid != null && rating != null) ItemInput(cid, rating, note) else null
        }
        if (!body.has("items") || body.get("items").size() == 0) errors.add("items", "REQUIRED", "Informe ao menos um item avaliado.")
        items.groupBy { it.checklistItemId }.filter { it.value.size > 1 }.keys.forEach {
            errors.add("items", "UNIQUE", "Item do checklist repetido.", it.toString())
        }
        if (base != null && bodyAddress != null && bodyAddress != base.addressId) errors.add("addressId", "INVALID_VALUE", "O endereço de uma avaliação não pode ser trocado em uma correção.")
        errors.throwIfAny()

        val addressId = base?.addressId ?: scope.requireAddress(bodyAddress!!)
        guard.checkEventAt(eventAt!!)

        val checklist = repo.activeChecklist(items.map { it.checklistItemId })
        val unknown = items.filter { it.checklistItemId !in checklist }
        if (unknown.isNotEmpty()) {
            throw Problems.validation(unknown.map { com.carlosamaral.petlives.shared.domain.FieldError("items", "NOT_FOUND", "Item do checklist não encontrado ou inativo.", it.checklistItemId.toString()) })
        }

        // Idempotência por id (contratos §1.1)
        if (id != null) {
            val existing = repo.findUnscoped(id)
            if (existing != null) {
                val sameHeader = content.existingMatches(
                    TABLE, id,
                    mapOf("address_id" to addressId, "event_at" to eventAt, "overall_note" to overallNote,
                        "previous_version_id" to base?.id, "correction_reason" to reason),
                ) == true
                val storedItems = repo.items(listOf(id))[id].orEmpty().associate { it.checklist.id to (it.rating to it.note) }
                val sameItems = storedItems == items.associate { it.checklistItemId to (it.rating to it.note) }
                if (!sameHeader || !sameItems || !scope.canSeeAddress(existing.addressId)) throw ProblemException(ctx.idConflict, "O identificador já foi usado por outro registro.")
                return Written(dtos(listOf(existing)).single(), WriteOutcome.EXISTING_SAME)
            }
        }

        val config = repo.indexConfig()
        val index = config?.let { EnvironmentRules.index(items.map { it.rating }, it) }
        val newId = id ?: Uuid7.generate()
        val competing = base?.let { corrections.liveChildren(TABLE, it.id) }.orEmpty()
        val device = guard.sourceDevice(user).name
        repo.insertHeader(
            newId, user.id, device, eventAt, guard.recordedAt(recordedAt), ctx.recordedOffline, base?.id, reason, competing.isNotEmpty(),
            addressId, overallNote, index?.score, index?.band,
        )
        items.forEach { repo.insertItem(newId, user.id, device, it.checklistItemId, it.rating, it.note) }
        if (base != null) corrections.flagDivergence("environment_assessment", TABLE, base.id, competing, newId, addressId, user.id, ctx.syncOperationId)

        audit.record(
            if (base == null) AuditAction.CREATE else AuditAction.CORRECT, "environment_assessment", newId, addressId,
            changes = AuditWriter.created(mapOf("addressId" to addressId, "indexScore" to index?.score, "items" to items.size, "previousVersionId" to base?.id, "correctionReason" to reason)),
        )

        val alerts = alertPort.ifAvailable?.onRecordSaved(
            ClinicalRecordSaved.EnvironmentAssessment(newId, base?.id, addressId, index?.score, items.associate { checklist.getValue(it.checklistItemId) to it.rating }),
        ).orEmpty()
        val dto = dtos(listOf(repo.findUnscoped(newId)!!)).single().copy(alerts = alerts)
        return Written(dto, WriteOutcome.CREATED, alerts)
    }
}
