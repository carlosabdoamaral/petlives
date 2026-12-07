package com.carlosamaral.petlives.nutrition.application

import com.carlosamaral.petlives.nutrition.adapter.persistence.ItemInsert
import com.carlosamaral.petlives.nutrition.adapter.persistence.ItemRow
import com.carlosamaral.petlives.nutrition.adapter.persistence.NutritionRepository
import com.carlosamaral.petlives.nutrition.adapter.persistence.PlanInsert
import com.carlosamaral.petlives.nutrition.adapter.persistence.PlanRow
import com.carlosamaral.petlives.nutrition.adapter.persistence.VersionInsert
import com.carlosamaral.petlives.nutrition.adapter.persistence.VersionRow
import com.carlosamaral.petlives.nutrition.domain.FeedingRules
import com.carlosamaral.petlives.shared.audit.AuditAction
import com.carlosamaral.petlives.shared.audit.AuditWriter
import com.carlosamaral.petlives.shared.clinicalcommon.AuthorshipFactory
import com.carlosamaral.petlives.shared.clinicalcommon.ClinicalGuard
import com.carlosamaral.petlives.shared.clinicalcommon.ClinicalLookups
import com.carlosamaral.petlives.shared.clinicalcommon.JsonIn
import com.carlosamaral.petlives.shared.clinicalcommon.WriteCtx
import com.carlosamaral.petlives.shared.clinicalcommon.WriteOutcome
import com.carlosamaral.petlives.shared.clinicalcommon.Written
import com.carlosamaral.petlives.shared.domain.FieldErrors
import com.carlosamaral.petlives.shared.domain.ProblemException
import com.carlosamaral.petlives.shared.domain.ProblemType
import com.carlosamaral.petlives.shared.domain.Problems
import com.carlosamaral.petlives.shared.domain.Uuid7
import com.carlosamaral.petlives.shared.security.ScopeService
import java.math.BigDecimal
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeParseException
import java.time.temporal.ChronoUnit
import java.util.UUID
import org.springframework.dao.DuplicateKeyException
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import tools.jackson.databind.JsonNode

private val GOALS = setOf("MAINTENANCE", "WEIGHT_GAIN", "WEIGHT_LOSS", "RECOVERY", "GROWTH", "GESTATION_LACTATION", "OTHER")
private val UNITS = setOf("g", "kg", "mL")

private class ItemInput(val id: UUID?, val foodId: UUID, val quantity: BigDecimal, val unit: String, val times: List<LocalTime>, val notes: String?)

private class VersionInput(
    val id: UUID?, val validFrom: LocalDate, val validTo: LocalDate?, val goal: String, val instructions: String?, val prescribedAt: Instant,
    val recordedAt: Instant?, val changeReason: String?, val items: List<ItemInput>,
)

/** F1–F5: plano alimentar, versões e itens (RF-M16, RF-W08). Ocorrências e execuções ficam em [FeedingExecutionService]. */
@Service
class FeedingPlanService(
    private val repo: NutritionRepository,
    private val guard: ClinicalGuard,
    private val scope: ScopeService,
    private val audit: AuditWriter,
    private val authorship: AuthorshipFactory,
    private val lookups: ClinicalLookups,
) {

    // ------------------------------------------------------------------ leitura

    /** F2. */
    fun listForAnimal(animalId: UUID): List<FeedingPlanDto> {
        scope.requireAnimal(animalId)
        return dtos(repo.plansOfAnimal(animalId))
    }

    /** F3. */
    fun get(id: UUID): FeedingPlanDto = dtos(listOf(repo.findPlan(id) ?: throw Problems.notFound("Plano alimentar não encontrado."))).single()

    fun dtos(plans: List<PlanRow>): List<FeedingPlanDto> {
        if (plans.isEmpty()) return emptyList()
        val versions = repo.versionsOf(plans.map { it.id }).groupBy { it.planId }
        val allVersions = versions.values.flatten()
        val items = repo.itemsOf(allVersions.map { it.id }).groupBy { it.planVersionId }
        val animals = lookups.animalRefs(plans.map { it.animalId })
        val authors = authorship.authors(allVersions.map { it.prescribedBy } + allVersions.map { it.meta.createdBy })
        val today = guard.today()
        return plans.map { p ->
            val own = versions[p.id].orEmpty()
            val current = own.firstOrNull { it.id == p.currentVersionId } ?: own.last()
            val currentDto = versionDto(current, items[current.id].orEmpty(), authors)
            val ended = p.status == "ENDED" || (currentDto.effectiveValidTo?.isBefore(today) == true)
            FeedingPlanDto(
                p.id, animals.getValue(p.animalId), if (ended) "ENDED" else "ACTIVE", currentDto,
                own.map { VersionSummaryDto(it.id, it.versionNumber, it.validFrom, FeedingRules.effectiveValidTo(it.validTo, it.nextValidFrom)) },
            )
        }
    }

    /** `FeedingPlanVersionDto` de versões soltas (linha do tempo), com itens e autores em lote. */
    fun versionDtos(rows: List<VersionRow>): List<FeedingPlanVersionDto> {
        if (rows.isEmpty()) return emptyList()
        val items = repo.itemsOf(rows.map { it.id }).groupBy { it.planVersionId }
        val authors = authorship.authors(rows.map { it.prescribedBy } + rows.map { it.meta.createdBy })
        return rows.map { versionDto(it, items[it.id].orEmpty(), authors) }
    }

    private fun versionDto(v: VersionRow, items: List<ItemRow>, authors: Map<UUID, com.carlosamaral.petlives.shared.domain.AuthorRef>) = FeedingPlanVersionDto(
        v.id, v.versionNumber, v.validFrom, v.validTo, FeedingRules.effectiveValidTo(v.validTo, v.nextValidFrom), v.goal, v.instructions,
        authorship.author(v.prescribedBy, authors), v.changeReason, authorship.authorship(v.meta, authors),
        items.map { PlanItemDto(it.id, FoodRefDto(it.foodId, it.foodName), it.quantity, it.unit, it.times.map(LocalTime::toString), it.notes) },
    )

    fun planSyncDtos(rows: List<PlanRow>) = rows.map { FeedingPlanSyncDto(it.id, it.animalId, it.addressId, it.status, it.currentVersionId) }

    fun versionSyncDtos(rows: List<VersionRow>): List<FeedingPlanVersionSyncDto> {
        val authors = authorship.authors(rows.map { it.prescribedBy })
        return rows.map {
            FeedingPlanVersionSyncDto(
                it.id, it.planId, it.versionNumber, it.validFrom, it.validTo, it.goal, it.instructions, authorship.author(it.prescribedBy, authors), it.prescribedAt, it.changeReason,
            )
        }
    }

    fun itemSyncDtos(rows: List<ItemRow>) =
        rows.map { FeedingPlanItemSyncDto(it.id, it.planVersionId, it.foodId, it.quantity, it.unit, it.times.map(LocalTime::toString), it.notes) }

    // ------------------------------------------------------------------ escrita

    /** F1: só VET. Um plano ACTIVE por animal (409 `feeding-plan-already-active`); plano cuja versão vigente já terminou é encerrado antes. */
    @Transactional
    fun create(body: JsonNode, ctx: WriteCtx = WriteCtx.WEB): Written<FeedingPlanDto> {
        val user = guard.creator()
        val errors = FieldErrors()
        val input = JsonIn(body, errors)
        val id = input.clientId()
        val animalId = input.uuid("animalId", required = true)
        val versionJson = input.obj("version")
        if (versionJson == null && !input.has("version")) errors.add("version", "REQUIRED", "Campo obrigatório.")
        val version = versionJson?.let { parseVersion(it, errors, reasonRequired = false) }
        errors.throwIfAny()

        val animal = scope.requireAnimal(animalId!!)
        val v = version!!
        checkVersion(v)
        if (id != null) {
            val existing = repo.findPlanUnscoped(id)
            if (existing != null) {
                val first = repo.versionsOf(listOf(id)).firstOrNull()
                val same = existing.animalId == animal.id && first != null && signature(v) == signature(first, repo.itemsOf(listOf(first.id)))
                if (!same) throw ProblemException(ctx.idConflict, "O identificador já foi usado por outro plano.")
                return Written(dtos(listOf(existing)).single(), WriteOutcome.EXISTING_SAME)
            }
        }

        val active = repo.activePlanOf(animal.id)
        if (active != null) {
            val currentEnd = active.currentVersionId?.let { repo.versionById(it) }?.validTo
            if (currentEnd != null && currentEnd.isBefore(guard.today())) repo.endPlan(active.id, user.id)
            else throw ProblemException(ProblemType.FEEDING_PLAN_ALREADY_ACTIVE, "O animal já tem um plano alimentar ativo; crie uma nova versão (F4).")
        }

        val planId = id ?: Uuid7.generate()
        val device = guard.sourceDevice(user).name
        try {
            repo.insertPlan(PlanInsert(planId, user.id, device, animal.id, animal.addressId))
        } catch (e: DuplicateKeyException) {
            throw ProblemException(ProblemType.FEEDING_PLAN_ALREADY_ACTIVE, "O animal já tem um plano alimentar ativo; crie uma nova versão (F4).")
        }
        val versionId = insertVersion(user.id, device, planId, 1, v, ctx)
        repo.setCurrentVersion(planId, versionId, user.id)
        audit.record(AuditAction.CREATE, "feeding_plan", planId, animal.addressId, changes = AuditWriter.created(mapOf("animalId" to animal.id, "versionId" to versionId, "goal" to v.goal, "validFrom" to v.validFrom)))
        return Written(dtos(listOf(repo.findPlanUnscoped(planId)!!)).single(), WriteOutcome.CREATED)
    }

    /** F4: só VET. A nova versão encerra a anterior em `validFrom − 1 dia` (calculado; versões são append-only). */
    @Transactional
    fun addVersion(planId: UUID, body: JsonNode, ctx: WriteCtx = WriteCtx.WEB): Written<FeedingPlanDto> {
        val user = guard.creator()
        val plan = repo.findPlan(planId) ?: throw Problems.notFound("Plano alimentar não encontrado.")
        val errors = FieldErrors()
        val v = parseVersion(JsonIn(body, errors), errors, reasonRequired = true)
        errors.throwIfAny()
        checkVersion(v!!)

        if (v.id != null) {
            val existing = repo.versionById(v.id)
            if (existing != null) {
                val same = existing.planId == plan.id && signature(v) == signature(existing, repo.itemsOf(listOf(existing.id)))
                if (!same) throw ProblemException(ctx.idConflict, "O identificador já foi usado por outra versão.")
                return Written(dtos(listOf(plan)).single(), WriteOutcome.EXISTING_SAME)
            }
        }
        if (plan.status == "ENDED") throw Problems.validation("id", "PLAN_ENDED", "O plano está encerrado; crie um novo plano (F1).")
        val current = plan.currentVersionId?.let { repo.versionById(it) } ?: throw Problems.notFound("Plano alimentar sem versão vigente.")
        if (!v.validFrom.isAfter(current.validFrom)) {
            throw Problems.validation("validFrom", "NOT_AFTER_CURRENT", "A nova versão deve começar depois da vigente (${current.validFrom}).")
        }
        val versionId = insertVersion(user.id, guard.sourceDevice(user).name, plan.id, repo.maxVersionNumber(plan.id) + 1, v, ctx)
        repo.setCurrentVersion(plan.id, versionId, user.id)
        audit.record(
            AuditAction.CREATE, "feeding_plan_version", versionId, plan.addressId,
            changes = AuditWriter.created(mapOf("planId" to plan.id, "goal" to v.goal, "validFrom" to v.validFrom, "changeReason" to v.changeReason)),
        )
        return Written(dtos(listOf(repo.findPlanUnscoped(plan.id)!!)).single(), WriteOutcome.CREATED)
    }

    private fun insertVersion(userId: UUID, device: String, planId: UUID, number: Int, v: VersionInput, ctx: WriteCtx): UUID {
        val versionId = v.id ?: Uuid7.generate()
        repo.insertVersion(
            VersionInsert(
                versionId, userId, device, planId, number, v.validFrom, v.validTo, v.goal, v.instructions, userId, v.prescribedAt, guard.recordedAt(v.recordedAt),
                ctx.recordedOffline, if (number == 1) null else v.changeReason,
            ),
        )
        v.items.forEach { i ->
            repo.insertItem(ItemInsert(i.id ?: Uuid7.generate(), userId, device, versionId, i.foodId, i.quantity, i.unit, i.times, i.notes))
        }
        return versionId
    }

    private fun checkVersion(v: VersionInput) {
        guard.checkEventAt(v.prescribedAt, "prescribedAt")
        val foods = repo.activeFoods(v.items.map { it.foodId })
        v.items.forEachIndexed { i, item ->
            if (item.foodId !in foods) throw Problems.validation("items[$i].foodId", "NOT_FOUND", "Alimento não encontrado ou inativo.")
        }
    }

    private fun parseVersion(input: JsonIn, errors: FieldErrors, reasonRequired: Boolean): VersionInput? {
        val id = input.uuid("id")
        val validFrom = input.date("validFrom", required = true)
        val validTo = input.date("validTo")
        val goal = input.enum("goal", GOALS, required = true)
        val instructions = input.str("instructions", max = 4000)
        val prescribedAt = input.instant("prescribedAt", required = true)
        val recordedAt = input.instant("recordedAt")
        val reason = if (reasonRequired) input.str("changeReason", required = true, min = 5, max = 500) else input.str("changeReason", max = 500)
        if (validFrom != null && validTo != null && validTo.isBefore(validFrom)) errors.add("validTo", "OUT_OF_RANGE", "O fim não pode ser anterior ao início.")
        val items = input.objects("items").mapIndexed { index, o ->
            val itemId = o.uuid("id")
            val food = o.uuid("foodId", required = true)
            val qty = o.decimal("quantity", required = true, min = BigDecimal.ZERO, minExclusive = true, max = BigDecimal("100000"))
            val unit = o.enum("unit", UNITS, required = true)
            val times = parseTimes(o.strings("scheduleTimes"), "items[$index].scheduleTimes", errors)
            val notes = o.str("notes", max = 500)
            if (food != null && qty != null && unit != null) ItemInput(itemId, food, qty, unit, times, notes) else null
        }
        if (!input.has("items") || items.isEmpty()) errors.add("items", "REQUIRED", "Informe ao menos um item.")
        if (validFrom == null || goal == null || prescribedAt == null || items.any { it == null }) return null
        return VersionInput(id, validFrom, validTo, goal, instructions, prescribedAt, recordedAt, reason, items.filterNotNull())
    }

    private fun parseTimes(raw: List<String>, path: String, errors: FieldErrors): List<LocalTime> {
        if (raw.isEmpty()) { errors.add(path, "REQUIRED", "Informe ao menos um horário."); return emptyList() }
        val out = ArrayList<LocalTime>()
        raw.forEach { s ->
            try {
                val t = LocalTime.parse(s)
                if (t.second != 0 || t.nano != 0) errors.add(path, "INVALID_FORMAT", "Use horários no formato HH:mm.") else out += t
            } catch (e: DateTimeParseException) {
                errors.add(path, "INVALID_FORMAT", "Use horários no formato HH:mm.")
            }
        }
        if (out.toSet().size != out.size) errors.add(path, "DUPLICATE", "Horários repetidos no mesmo item.")
        return out.sorted()
    }

    // ------------------------------------------------------------------ comparação para idempotência

    private fun canonItem(food: UUID, qty: BigDecimal, unit: String, times: List<LocalTime>, notes: String?) =
        "$food|${qty.stripTrailingZeros().toPlainString()}|$unit|${times.sorted().joinToString(",")}|${notes ?: ""}"

    private fun signature(v: VersionInput): String = listOf(
        v.validFrom, v.validTo ?: "", v.goal, v.instructions ?: "", v.prescribedAt.truncatedTo(ChronoUnit.MICROS), v.changeReason ?: "",
        v.items.map { canonItem(it.foodId, it.quantity, it.unit, it.times, it.notes) }.sorted().joinToString(";"),
    ).joinToString("#")

    private fun signature(v: VersionRow, items: List<ItemRow>): String = listOf(
        v.validFrom, v.validTo ?: "", v.goal, v.instructions ?: "", v.prescribedAt.truncatedTo(ChronoUnit.MICROS), v.changeReason ?: "",
        items.map { canonItem(it.foodId, it.quantity, it.unit, it.times, it.notes) }.sorted().joinToString(";"),
    ).joinToString("#")
}
