package com.carlosamaral.petlives.nutrition.application

import com.carlosamaral.petlives.nutrition.adapter.persistence.NutritionRepository
import com.carlosamaral.petlives.shared.clinicalcommon.ClinicalLookups
import com.carlosamaral.petlives.shared.clinicalcommon.SyncPayload
import com.carlosamaral.petlives.shared.clinicalcommon.TableDivergentResolver
import com.carlosamaral.petlives.shared.clinicalcommon.WriteCtx
import com.carlosamaral.petlives.shared.domain.Problems
import com.carlosamaral.petlives.shared.integration.ScheduleCandidate
import com.carlosamaral.petlives.shared.integration.ScheduleCandidateSource
import com.carlosamaral.petlives.shared.integration.ScheduleEvent
import com.carlosamaral.petlives.shared.integration.SyncApplyResult
import com.carlosamaral.petlives.shared.integration.SyncChangeRow
import com.carlosamaral.petlives.shared.integration.SyncEntityHandler
import com.carlosamaral.petlives.shared.integration.SyncOp
import com.carlosamaral.petlives.shared.integration.SyncOperationCommand
import com.carlosamaral.petlives.shared.integration.SyncPullSource
import java.time.Instant
import java.time.LocalDate
import org.springframework.jdbc.core.simple.JdbcClient
import org.springframework.stereotype.Component

/**
 * `feeding_plan`: o payload é o `FeedingPlanCreateRequest` (cria) ou `{ "newVersion": FeedingPlanVersionInput }` (F4 no plano `id`).
 * Plano e versões são append-only; DELETE é rejeitado.
 */
@Component
class FeedingPlanSyncHandler(private val service: FeedingPlanService, private val lookups: ClinicalLookups) : SyncEntityHandler {
    override val entity = "feeding_plan"

    override fun apply(command: SyncOperationCommand): SyncApplyResult {
        if (command.op == SyncOp.DELETE) SyncPayload.rejectDelete()
        val body = SyncPayload.prepare(command)
        val ctx = WriteCtx.sync(command.syncOperationId, command.recordedOffline)
        val newVersion = body.get("newVersion")
        val written = if (newVersion != null && !newVersion.isNull) {
            if (!newVersion.isObject) throw Problems.validation("newVersion", "INVALID_FORMAT", "Deve ser um objeto.")
            val version = (newVersion as tools.jackson.databind.node.ObjectNode).deepCopy()
            if (!version.has("recordedAt")) version.put("recordedAt", command.recordedAt.toString())
            service.addVersion(command.id, version, ctx)
        } else {
            service.create(body, ctx)
        }
        return SyncPayload.result(written.outcome, lookups.rowVersion("feeding_plan", command.id))
    }
}

@Component
class FeedingExecutionSyncHandler(private val service: FeedingExecutionService, private val lookups: ClinicalLookups) : SyncEntityHandler {
    override val entity = "feeding_execution"

    override fun apply(command: SyncOperationCommand): SyncApplyResult {
        if (command.op == SyncOp.DELETE) SyncPayload.rejectDelete()
        val body = SyncPayload.prepare(command)
        val ctx = WriteCtx.sync(command.syncOperationId, command.recordedOffline)
        val previous = SyncPayload.previousVersionId(body)
        val written = if (previous != null) service.correct(previous, body, ctx) else service.create(body, ctx)
        // Em marcação concorrente do mesmo horário a execução é gravada como correção da original, mas o `id` do aparelho é o da nova linha.
        return SyncPayload.result(written.outcome, lookups.rowVersion("feeding_execution", written.dto.id))
    }
}

@Component
class FeedingPlanPullSource(private val repo: NutritionRepository, private val plans: FeedingPlanService) : SyncPullSource {
    override val entity = "feeding_plan"
    override fun changesSince(cursor: Long, limit: Int): List<SyncChangeRow> {
        val rows = repo.planChanges(cursor, limit)
        return rows.zip(plans.planSyncDtos(rows)).map { (r, dto) -> SyncChangeRow(entity, r.id, SyncOp.UPSERT, r.serverSeq, r.version, dto) }
    }
}

@Component
class FeedingPlanVersionPullSource(private val repo: NutritionRepository, private val plans: FeedingPlanService) : SyncPullSource {
    override val entity = "feeding_plan_version"
    override fun changesSince(cursor: Long, limit: Int): List<SyncChangeRow> {
        val rows = repo.versionChanges(cursor, limit)
        return rows.zip(plans.versionSyncDtos(rows)).map { (r, dto) -> SyncChangeRow(entity, r.id, SyncOp.UPSERT, r.serverSeq, r.version, dto) }
    }
}

@Component
class FeedingPlanItemPullSource(private val repo: NutritionRepository, private val plans: FeedingPlanService) : SyncPullSource {
    override val entity = "feeding_plan_item"
    override fun changesSince(cursor: Long, limit: Int): List<SyncChangeRow> {
        val rows = repo.itemChanges(cursor, limit)
        return rows.zip(plans.itemSyncDtos(rows)).map { (r, dto) -> SyncChangeRow(entity, r.id, SyncOp.UPSERT, r.serverSeq, r.version, dto) }
    }
}

@Component
class FeedingExecutionPullSource(private val repo: NutritionRepository, private val service: FeedingExecutionService) : SyncPullSource {
    override val entity = "feeding_execution"
    override fun changesSince(cursor: Long, limit: Int): List<SyncChangeRow> {
        val rows = repo.executionChanges(cursor, limit)
        return rows.zip(service.dtos(rows)).map { (r, dto) -> SyncChangeRow(entity, r.id, SyncOp.UPSERT, r.serverSeq, r.version, dto) }
    }
}

@Component
class FeedingExecutionDivergentResolver(jdbc: JdbcClient) : TableDivergentResolver("feeding_execution", "feeding_execution", jdbc)

/** Sujeito = `feeding_plan_item` com `scheduledAt`; atendido quando existe execução (ver [FeedingExecutionService.scheduleCandidates]). */
@Component
class FeedingOccurrenceSource(private val service: FeedingExecutionService) : ScheduleCandidateSource {
    override val event = ScheduleEvent.FEEDING_OCCURRENCE
    override fun candidates(asOf: Instant, horizonEnd: LocalDate): List<ScheduleCandidate> = service.scheduleCandidates(asOf)
}
