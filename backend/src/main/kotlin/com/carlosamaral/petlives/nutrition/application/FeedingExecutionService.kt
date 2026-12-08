package com.carlosamaral.petlives.nutrition.application

import com.carlosamaral.petlives.nutrition.adapter.persistence.ExecInsert
import com.carlosamaral.petlives.nutrition.adapter.persistence.ExecRow
import com.carlosamaral.petlives.nutrition.adapter.persistence.ItemContext
import com.carlosamaral.petlives.nutrition.adapter.persistence.NutritionRepository
import com.carlosamaral.petlives.nutrition.domain.FeedingRules
import com.carlosamaral.petlives.nutrition.domain.VersionSpan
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
import com.carlosamaral.petlives.shared.domain.CursorCodec
import com.carlosamaral.petlives.shared.domain.CursorKey
import com.carlosamaral.petlives.shared.domain.FieldErrors
import com.carlosamaral.petlives.shared.domain.Page
import com.carlosamaral.petlives.shared.domain.PageRequest
import com.carlosamaral.petlives.shared.domain.ProblemException
import com.carlosamaral.petlives.shared.domain.ProblemType
import com.carlosamaral.petlives.shared.domain.Problems
import com.carlosamaral.petlives.shared.domain.Profile
import com.carlosamaral.petlives.shared.domain.Uuid7
import com.carlosamaral.petlives.shared.integration.AlertEvaluationPort
import com.carlosamaral.petlives.shared.integration.ClinicalRecordSaved
import com.carlosamaral.petlives.shared.integration.ScheduleCandidate
import com.carlosamaral.petlives.shared.integration.ScheduleEvent
import com.carlosamaral.petlives.shared.security.CurrentUser
import com.carlosamaral.petlives.shared.security.ScopeService
import java.math.BigDecimal
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import java.util.UUID
import org.springframework.beans.factory.ObjectProvider
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import tools.jackson.databind.JsonNode

private const val TABLE = "feeding_execution"
private val STATUSES = setOf("DONE", "PARTIAL", "NOT_DONE")
private const val MAX_OCCURRENCE_DAYS = 31
private const val MAX_ADHERENCE_DAYS = 90
private const val MAX_PENDING_DAYS = 7
private const val CONCURRENT_SLOT_REASON = "Marcação concorrente do mesmo horário (sincronização offline)."

/** Ocorrência calculada (ADR-011): item do plano + instante previsto. */
private class Occ(val item: ItemContext, val at: Instant)

/** F5–F8, F6 e R5: ocorrências calculadas, execuções, aderência e pendências do plano alimentar (RF-M17, RF-W08). */
@Service
class FeedingExecutionService(
    private val repo: NutritionRepository,
    private val guard: ClinicalGuard,
    private val scope: ScopeService,
    private val audit: AuditWriter,
    private val corrections: CorrectionSupport,
    private val content: ContentCompare,
    private val authorship: AuthorshipFactory,
    private val lookups: ClinicalLookups,
    private val alertPort: ObjectProvider<AlertEvaluationPort>,
) {

    // ------------------------------------------------------------------ ocorrências (cálculo)

    private fun span(c: ItemContext) = VersionSpan(c.validFrom, FeedingRules.effectiveValidTo(c.validTo, c.nextValidFrom))

    private fun occurrences(contexts: List<ItemContext>, from: LocalDate, to: LocalDate): List<Occ> =
        contexts.flatMap { c -> FeedingRules.occurrences(span(c), c.times, from, to, guard.zone).map { Occ(c, it) } }

    private fun startOf(day: LocalDate): Instant = day.atStartOfDay(guard.zone).toInstant()

    private fun checkRange(from: LocalDate, to: LocalDate, maxDays: Int) {
        if (to.isBefore(from)) throw Problems.validation("to", "OUT_OF_RANGE", "O fim não pode ser anterior ao início.")
        if (ChronoUnit.DAYS.between(from, to) + 1 > maxDays) throw Problems.validation("to", "OUT_OF_RANGE", "O período máximo é de $maxDays dias.")
    }

    private fun foodRef(c: ItemContext) = FoodRefDto(c.foodId, c.foodName)

    // ------------------------------------------------------------------ F5

    /** F5: ocorrências do plano no período (padrão hoje), com estado e execução vigente. */
    fun occurrencesOfPlan(planId: UUID, from: LocalDate?, to: LocalDate?): List<FeedingOccurrence> {
        repo.findPlan(planId) ?: throw Problems.notFound("Plano alimentar não encontrado.")
        val today = guard.today()
        val f = from ?: today
        val t = to ?: f
        checkRange(f, t, MAX_OCCURRENCE_DAYS)
        val contexts = repo.itemContextsOfPlan(planId)
        val occ = occurrences(contexts, f, t).sortedWith(compareBy({ it.at }, { it.item.foodName }, { it.item.itemId }))
        val executions = repo.currentExecutions(contexts.map { it.itemId }, startOf(f), startOf(t.plusDays(1)))
        val dtos = dtos(executions.values.toList()).associateBy { it.id }
        val now = guard.now()
        return occ.map { o ->
            val exec = executions[o.item.itemId to o.at]
            val state = FeedingRules.state(exec?.status, o.at, now)
            FeedingOccurrence(
                o.item.itemId, o.item.versionId, foodRef(o.item), o.item.quantity, o.item.unit, o.at, state.state.name, state.lateMinutes, exec?.let { dtos[it.id] },
            )
        }
    }

    // ------------------------------------------------------------------ F7

    /** F7: aderência = (DONE + 0,5 × PARTIAL) ÷ ocorrências previstas já vencidas × 100 (inteiro). Por animal quando não há `animalId`. */
    fun adherence(animalId: UUID?, addressId: UUID?, from: LocalDate?, to: LocalDate?): AdherenceResponse {
        val today = guard.today()
        val t = to ?: today
        val f = from ?: t.minusDays(6)
        checkRange(f, t, MAX_ADHERENCE_DAYS)
        if (animalId != null) scope.requireAnimal(animalId)
        val contexts = repo.itemContextsInScope(animalId, addressId, null, f, t)
        val now = guard.now()
        val expected = occurrences(contexts, f, t).filter { it.at.isBefore(now) }
        val executions = repo.currentExecutions(contexts.map { it.itemId }, startOf(f), startOf(t.plusDays(1)))
        var done = 0; var partial = 0; var notDone = 0
        class Acc(var expected: Int = 0, var executed: Int = 0, var done: Int = 0, var partial: Int = 0)
        val perAnimal = LinkedHashMap<UUID, Acc>()
        expected.forEach { o ->
            val acc = perAnimal.getOrPut(o.item.animalId) { Acc() }
            acc.expected++
            when (executions[o.item.itemId to o.at]?.status) {
                "DONE" -> { done++; acc.executed++; acc.done++ }
                "PARTIAL" -> { partial++; acc.executed++; acc.partial++ }
                "NOT_DONE" -> notDone++
            }
        }
        val byAnimal = if (animalId != null) null else {
            val refs = lookups.animalRefs(perAnimal.keys)
            perAnimal.entries.sortedBy { refs.getValue(it.key).name.lowercase() }
                .map { (id, acc) -> AnimalAdherence(refs.getValue(id), acc.expected, acc.executed, FeedingRules.adherencePercent(acc.done, acc.partial, acc.expected)) }
        }
        return AdherenceResponse(
            f, t, expected.size, done, partial, notDone, expected.size - done - partial - notDone, FeedingRules.adherencePercent(done, partial, expected.size), byAnimal,
        )
    }

    /**
     * Aderência agregada do escopo para o painel e os relatórios (mesma fórmula de F7, sem o teto de 90 dias e com filtros de espécie e empresa);
     * `null` quando não há ocorrência prevista já vencida.
     */
    fun adherencePercent(animalId: UUID?, addressId: UUID?, speciesId: UUID?, companyId: UUID?, from: LocalDate, to: LocalDate): Int? {
        val contexts = repo.itemContextsInScope(animalId, addressId, speciesId, from, to, companyId)
        val now = guard.now()
        val expected = occurrences(contexts, from, to).filter { it.at.isBefore(now) }
        if (expected.isEmpty()) return null
        val executions = repo.currentExecutions(contexts.map { it.itemId }, startOf(from), startOf(to.plusDays(1)))
        val statuses = expected.map { executions[it.item.itemId to it.at]?.status }
        return FeedingRules.adherencePercent(statuses.count { it == "DONE" }, statuses.count { it == "PARTIAL" }, expected.size)
    }

    // ------------------------------------------------------------------ F8

    /** F8: ocorrências do período (padrão hoje; máx. 7 dias) ainda sem execução, por `scheduledAt`. */
    fun pending(addressId: UUID?, speciesId: UUID?, from: LocalDate?, to: LocalDate?, request: PageRequest): Page<PendingExecutionItem> {
        val f = from ?: guard.today()
        val t = to ?: f
        checkRange(f, t, MAX_PENDING_DAYS)
        val contexts = repo.itemContextsInScope(null, addressId, speciesId, f, t)
        val executions = repo.currentExecutions(contexts.map { it.itemId }, startOf(f), startOf(t.plusDays(1)))
        val now = guard.now()
        val open = occurrences(contexts, f, t).filter { executions[it.item.itemId to it.at] == null }
            .sortedWith(compareBy({ it.at }, { it.item.itemId.toString() }))
        val after = request.cursor?.let { CursorCodec.decode(it) }
        val remaining = if (after == null) open else open.filter { it.at.toString() > after.value!! || (it.at.toString() == after.value && it.item.itemId.toString() > after.id) }
        val pageItems = remaining.take(request.limit)
        val refs = lookups.animalRefs(pageItems.map { it.item.animalId })
        val items = pageItems.map { o ->
            val st = FeedingRules.state(null, o.at, now)
            PendingExecutionItem(refs.getValue(o.item.animalId), foodRef(o.item), o.at, st.state.name, st.lateMinutes, o.item.itemId)
        }
        val next = if (remaining.size > pageItems.size) pageItems.last().let { CursorCodec.encode(CursorKey("scheduledAt", it.at.toString(), it.item.itemId.toString())) } else null
        return Page(items, next, open.size.toLong())
    }

    // ------------------------------------------------------------------ candidatos de agenda (porta ScheduleCandidateSource)

    /** Ocorrências dos últimos 3 dias já vencidas, em toda a base; `satisfied` quando existe execução (qualquer estado). */
    fun scheduleCandidates(asOf: Instant): List<ScheduleCandidate> {
        val windowStart = asOf.minus(Duration.ofDays(3))
        val contexts = repo.itemContextsAll(guard.localDate(windowStart), guard.localDate(asOf))
        val executions = repo.currentExecutions(contexts.map { it.itemId }, windowStart, asOf.plusSeconds(1))
        return occurrences(contexts, guard.localDate(windowStart), guard.localDate(asOf))
            .filter { !it.at.isBefore(windowStart) && !it.at.isAfter(asOf) }
            .map { o ->
                ScheduleCandidate(
                    ScheduleEvent.FEEDING_OCCURRENCE, o.item.itemId, o.item.animalId, o.item.addressId, null, o.at, executions[o.item.itemId to o.at] != null, emptyMap(),
                    mapOf("foodName" to o.item.foodName, "foodId" to o.item.foodId.toString(), "plannedQuantity" to o.item.quantity, "unit" to o.item.unit),
                    feedingPlanItemId = o.item.itemId,
                )
            }
    }

    // ------------------------------------------------------------------ DTOs

    fun dtos(rows: List<ExecRow>): List<FeedingExecutionDto> {
        if (rows.isEmpty()) return emptyList()
        val authors = authorship.authors(rows.map { it.meta.createdBy })
        return rows.map { r ->
            FeedingExecutionDto(
                r.id, r.planItemId, r.scheduledAt, r.status, r.actualQuantity, r.notDoneReason, authorship.authorship(r.meta, authors), r.previousVersionId,
                r.correctionReason, r.divergent, r.corrected,
            )
        }
    }

    // ------------------------------------------------------------------ F6 e R5

    /** F6: ADMIN, VET e TUTOR (animais próprios, por escopo). Observador: 403. */
    @Transactional
    fun create(body: JsonNode, ctx: WriteCtx = WriteCtx.WEB): Written<FeedingExecutionDto> = write(actor(), body, ctx, null)

    /** R5: VET e ADMIN; TUTOR só nas execuções que ele mesmo marcou. */
    @Transactional
    fun correct(baseId: UUID, body: JsonNode, ctx: WriteCtx = WriteCtx.WEB): Written<FeedingExecutionDto> {
        val user = actor()
        val base = repo.findExecution(baseId) ?: throw Problems.notFound("Execução não encontrada.")
        if (user.isTutor && base.meta.createdBy != user.id) throw Problems.forbidden("O tutor só corrige as execuções que ele mesmo marcou.")
        corrections.requireNotRejected(base.rejectedByConflictId)
        return write(user, body, ctx, base)
    }

    private fun actor(): CurrentUser {
        val user = scope.current()
        if (user.profile != Profile.VET && user.profile != Profile.ADMIN && user.profile != Profile.TUTOR) throw Problems.forbidden()
        return user
    }

    private fun write(user: CurrentUser, body: JsonNode, ctx: WriteCtx, base: ExecRow?): Written<FeedingExecutionDto> {
        val errors = FieldErrors()
        val input = JsonIn(body, errors)
        val id = input.clientId()
        val itemId = input.uuid("planItemId", required = base == null)
        val scheduledAtIn = input.instant("scheduledAt", required = base == null)
        val status = input.enum("status", STATUSES, required = true)
        val actualIn = input.decimal("actualQuantity", min = BigDecimal.ZERO, max = BigDecimal("100000"))
        val notDoneIn = input.str("notDoneReason", max = 300)
        val eventAt = input.instant("eventAt", required = true)
        val recordedAt = input.instant("recordedAt")
        val reason = if (base != null) input.correctionReason() else null
        if (status == "PARTIAL" && actualIn == null) errors.add("actualQuantity", "REQUIRED", "Informe a quantidade realmente oferecida.")
        if (status == "NOT_DONE" && notDoneIn == null) errors.add("notDoneReason", "REQUIRED", "Informe o motivo de não ter sido feito.")
        if (base != null) {
            if (itemId != null && itemId != base.planItemId) errors.add("planItemId", "INVALID_VALUE", "O item de uma execução não pode ser trocado em uma correção.")
            if (scheduledAtIn != null && scheduledAtIn != base.scheduledAt) errors.add("scheduledAt", "INVALID_VALUE", "O horário de uma execução não pode ser trocado em uma correção.")
        }
        errors.throwIfAny()

        val actual = if (status == "NOT_DONE") null else actualIn
        val notDone = if (status == "NOT_DONE") notDoneIn else null
        val slotItem = base?.planItemId ?: itemId!!
        val slotAt = (base?.scheduledAt ?: scheduledAtIn!!).truncatedTo(ChronoUnit.MICROS)
        val item = repo.itemContext(slotItem) ?: throw Problems.notFound("Item do plano não encontrado.")
        scope.requireAnimal(item.animalId)
        if (base == null && !FeedingRules.isScheduledOccurrence(span(item), item.times, slotAt, guard.zone)) {
            throw ProblemException(ProblemType.NOT_A_SCHEDULED_OCCURRENCE, "O horário informado não é uma ocorrência prevista do item no plano.")
        }
        guard.checkEventAt(eventAt!!)

        val values = mapOf(
            "plan_item_id" to slotItem, "scheduled_at" to slotAt, "status" to status, "actual_quantity" to actual, "not_done_reason" to notDone,
            "event_at" to eventAt, "previous_version_id" to base?.id, "correction_reason" to reason,
        )
        if (id != null) {
            val same = content.existingMatches(TABLE, id, values)
            if (same != null) {
                if (!same) throw ProblemException(ctx.idConflict, "O identificador já foi usado por outro registro.")
                return Written(dtos(listOf(repo.findExecutionUnscoped(id)!!)).single(), WriteOutcome.EXISTING_SAME)
            }
        }

        // A ocorrência já tem marcação original (índice único do horário): mesmo conteúdo = idempotente; diferente = 409 na web.
        var effectiveBase = base
        var effectiveReason = reason
        var concurrent = false
        if (base == null) {
            val original = repo.originalExecution(slotItem, slotAt)
            if (original != null) {
                val sameContent = original.status == status && ContentCompare.same(original.actualQuantity, actual) && ContentCompare.same(original.notDoneReason, notDone)
                if (sameContent) return Written(dtos(listOf(original)).single(), WriteOutcome.EXISTING_SAME)
                if (!ctx.sync) throw ProblemException(ProblemType.EXECUTION_ALREADY_RECORDED, "Esta ocorrência já foi marcada; corrija o registro existente.")
                // Sync: dois aparelhos marcaram o mesmo horário de forma diferente. Nada se perde: a marcação nova entra como correção
                // divergente da original e o conflito segue para a resolução (S3).
                effectiveBase = original; effectiveReason = CONCURRENT_SLOT_REASON; concurrent = true
            }
        }

        val newId = id ?: Uuid7.generate()
        val competing = when {
            effectiveBase == null -> emptyList()
            concurrent -> listOf(effectiveBase.id) + corrections.liveChildren(TABLE, effectiveBase.id)
            else -> corrections.liveChildren(TABLE, effectiveBase.id)
        }
        val addressId = effectiveBase?.addressId ?: item.addressId
        repo.insertExecution(
            ExecInsert(
                newId, user.id, guard.sourceDevice(user).name, eventAt, guard.recordedAt(recordedAt), ctx.recordedOffline, effectiveBase?.id, effectiveReason,
                competing.isNotEmpty(), slotItem, item.versionId, item.animalId, addressId, slotAt, status!!, actual, notDone,
            ),
        )
        if (effectiveBase != null) corrections.flagDivergence("feeding_execution", TABLE, effectiveBase.id, competing, newId, addressId, user.id, ctx.syncOperationId)
        audit.record(
            if (effectiveBase == null) AuditAction.CREATE else AuditAction.CORRECT, "feeding_execution", newId, addressId,
            changes = AuditWriter.created(mapOf("planItemId" to slotItem, "scheduledAt" to slotAt, "status" to status, "previousVersionId" to effectiveBase?.id, "correctionReason" to effectiveReason)),
        )
        alertPort.ifAvailable?.onRecordSaved(ClinicalRecordSaved.ScheduleSubjectChanged(newId, effectiveBase?.id, ScheduleEvent.FEEDING_OCCURRENCE, slotItem))
        return Written(dtos(listOf(repo.findExecutionUnscoped(newId)!!)).single(), WriteOutcome.CREATED)
    }
}
