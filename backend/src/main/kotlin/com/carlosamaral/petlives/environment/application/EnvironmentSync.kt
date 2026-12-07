package com.carlosamaral.petlives.environment.application

import com.carlosamaral.petlives.environment.adapter.persistence.EnvironmentRepository
import com.carlosamaral.petlives.shared.clinicalcommon.ClinicalLookups
import com.carlosamaral.petlives.shared.clinicalcommon.SyncPayload
import com.carlosamaral.petlives.shared.clinicalcommon.TableDivergentResolver
import com.carlosamaral.petlives.shared.clinicalcommon.WriteCtx
import com.carlosamaral.petlives.shared.integration.SyncApplyResult
import com.carlosamaral.petlives.shared.integration.SyncChangeRow
import com.carlosamaral.petlives.shared.integration.SyncEntityHandler
import com.carlosamaral.petlives.shared.integration.SyncOp
import com.carlosamaral.petlives.shared.integration.SyncOperationCommand
import com.carlosamaral.petlives.shared.integration.SyncPullSource
import com.carlosamaral.petlives.shared.security.ScopeService
import org.springframework.jdbc.core.simple.JdbcClient
import org.springframework.stereotype.Component

private const val ENTITY = "environment_assessment"

/** Push de `environment_assessment` (contratos §9.2): mesmo caminho da web (M1/R6). */
@Component
class EnvironmentSyncHandler(private val service: EnvironmentAssessmentService, private val lookups: ClinicalLookups) : SyncEntityHandler {
    override val entity = ENTITY

    override fun apply(command: SyncOperationCommand): SyncApplyResult {
        if (command.op == SyncOp.DELETE) SyncPayload.rejectDelete()
        val body = SyncPayload.prepare(command)
        val ctx = WriteCtx.sync(command.syncOperationId, command.recordedOffline)
        val previous = SyncPayload.previousVersionId(body)
        val written = if (previous != null) service.correct(previous, body, ctx) else service.create(body, ctx)
        return SyncPayload.result(written.outcome, lookups.rowVersion(ENTITY, command.id), written.alerts)
    }
}

/** Pull de `environment_assessment`. O TUTOR nunca recebe esta entidade (contratos §9.3). */
@Component
class EnvironmentPullSource(private val repo: EnvironmentRepository, private val service: EnvironmentAssessmentService, private val scope: ScopeService) : SyncPullSource {
    override val entity = ENTITY

    override fun changesSince(cursor: Long, limit: Int): List<SyncChangeRow> {
        if (scope.isTutor()) return emptyList()
        val rows = repo.changesSince(cursor, limit)
        val dtos = service.dtos(rows)
        return rows.zip(dtos).map { (r, dto) -> SyncChangeRow(ENTITY, r.id, SyncOp.UPSERT, r.serverSeq, r.version, dto) }
    }
}

/** Resolução de correção divergente (S3). */
@Component
class EnvironmentDivergentResolver(jdbc: JdbcClient) : TableDivergentResolver(ENTITY, "environment_assessment", jdbc)
