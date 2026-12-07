package com.carlosamaral.petlives.health.application

import com.carlosamaral.petlives.health.adapter.persistence.VaccinationRepository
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

private const val ENTITY = "vaccination"

@Component
class VaccinationSyncHandler(private val service: VaccinationService, private val lookups: ClinicalLookups) : SyncEntityHandler {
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
class VaccinationPullSource(private val repo: VaccinationRepository, private val service: VaccinationService) : SyncPullSource {
    override val entity = ENTITY

    override fun changesSince(cursor: Long, limit: Int): List<SyncChangeRow> {
        val rows = repo.changesSince(cursor, limit)
        return rows.zip(service.dtos(rows)).map { (r, dto) -> SyncChangeRow(ENTITY, r.id, SyncOp.UPSERT, r.serverSeq, r.version, dto) }
    }
}

@Component
class VaccinationDivergentResolver(jdbc: JdbcClient) : TableDivergentResolver(ENTITY, "vaccination", jdbc)

/** Sujeito = última vacinação do par (animal, vacina); atendido quando existe dose posterior (ver [VaccinationRepository.candidates]). */
@Component
class VaccineScheduleSource(private val repo: VaccinationRepository) : ScheduleCandidateSource {
    override val event = ScheduleEvent.VACCINE_NEXT_DOSE_DUE
    override fun candidates(asOf: Instant, horizonEnd: LocalDate): List<ScheduleCandidate> = repo.candidates(asOf, horizonEnd)
}
