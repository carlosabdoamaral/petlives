package com.carlosamaral.petlives.reproduction.application

import com.carlosamaral.petlives.reproduction.adapter.persistence.ReproductionRepository
import com.carlosamaral.petlives.shared.clinicalcommon.ClinicalLookups
import com.carlosamaral.petlives.shared.clinicalcommon.SyncPayload
import com.carlosamaral.petlives.shared.clinicalcommon.TableDivergentResolver
import com.carlosamaral.petlives.shared.clinicalcommon.WriteCtx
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

private const val ENTITY = "reproductive_event"

@Component
class ReproductiveEventSyncHandler(private val service: ReproductiveEventService, private val lookups: ClinicalLookups) : SyncEntityHandler {
    override val entity = ENTITY

    override fun apply(command: SyncOperationCommand): SyncApplyResult {
        if (command.op == SyncOp.DELETE) SyncPayload.rejectDelete()
        val body = SyncPayload.prepare(command)
        val ctx = WriteCtx.sync(command.syncOperationId, command.recordedOffline)
        val previous = SyncPayload.previousVersionId(body)
        val written = if (previous != null) service.correct(previous, body, ctx) else service.create(body, ctx)
        return SyncPayload.result(written.outcome, lookups.rowVersion(ENTITY, command.id))
    }
}

@Component
class ReproductiveEventPullSource(private val repo: ReproductionRepository, private val service: ReproductiveEventService) : SyncPullSource {
    override val entity = ENTITY

    override fun changesSince(cursor: Long, limit: Int): List<SyncChangeRow> {
        val rows = repo.changesSince(cursor, limit)
        return rows.zip(service.dtos(rows)).map { (r, dto) -> SyncChangeRow(ENTITY, r.id, SyncOp.UPSERT, r.serverSeq, r.version, dto) }
    }
}

@Component
class ReproductiveEventDivergentResolver(jdbc: JdbcClient) : TableDivergentResolver(ENTITY, "reproductive_event", jdbc)

/** Sujeito = evento de origem (cobertura/IA/diagnóstico positivo); atendido por estado posterior (ver [ReproductionRepository.candidates]). */
@Component
class ExpectedParturitionSource(private val repo: ReproductionRepository) : ScheduleCandidateSource {
    override val event = ScheduleEvent.EXPECTED_PARTURITION
    override fun candidates(asOf: Instant, horizonEnd: LocalDate): List<ScheduleCandidate> = repo.candidates(asOf, horizonEnd)
}
