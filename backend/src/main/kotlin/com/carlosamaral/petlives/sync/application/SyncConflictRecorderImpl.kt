package com.carlosamaral.petlives.sync.application

import com.carlosamaral.petlives.shared.domain.Profile
import com.carlosamaral.petlives.shared.integration.SyncConflictRecorder
import com.carlosamaral.petlives.shared.security.ScopeService
import com.carlosamaral.petlives.shared.domain.SourceDevice
import com.carlosamaral.petlives.shared.web.SourceDeviceResolver
import com.carlosamaral.petlives.sync.adapter.persistence.NewConflict
import com.carlosamaral.petlives.sync.adapter.persistence.SyncConflictRepository
import java.util.UUID
import org.springframework.stereotype.Component

/**
 * Grava `sync_conflict`. Usado pelos handlers de cadastro (FIELD, EDIT_AFTER_DELETE) e, pela porta
 * [SyncConflictRecorder], pelos módulos clínicos (DIVERGENT_CORRECTION). Roda na transação da operação de push.
 */
@Component
class SyncConflictWriter(
    private val repo: SyncConflictRepository,
    private val scope: ScopeService,
    private val devices: SourceDeviceResolver,
) : SyncConflictRecorder {

    private fun device(): SourceDevice = devices.resolve(scope.currentOrNull()?.profile)

    fun record(conflict: NewConflict): UUID = repo.insert(conflict, device())

    override fun recordDivergentCorrection(
        entity: String,
        baseVersionId: UUID,
        competingRecordIds: List<UUID>,
        addressId: UUID,
        clientUserId: UUID,
        serverUserId: UUID?,
        syncOperationId: UUID?,
    ): UUID = repo.insert(
        NewConflict(
            kind = "DIVERGENT_CORRECTION", entity = entity, entityId = baseVersionId, competing = competingRecordIds,
            addressId = addressId, clientUserId = clientUserId, serverUserId = serverUserId, syncOperationId = syncOperationId,
        ),
        device(),
    )
}
