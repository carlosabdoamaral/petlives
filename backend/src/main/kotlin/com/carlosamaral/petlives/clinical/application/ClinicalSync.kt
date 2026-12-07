package com.carlosamaral.petlives.clinical.application

import com.carlosamaral.petlives.clinical.adapter.persistence.ClinicalRepository
import com.carlosamaral.petlives.shared.domain.ProblemException
import com.carlosamaral.petlives.shared.domain.ProblemType
import com.carlosamaral.petlives.shared.domain.Problems
import com.carlosamaral.petlives.shared.integration.DivergentCorrectionResolver
import com.carlosamaral.petlives.shared.integration.SyncApplyResult
import com.carlosamaral.petlives.shared.integration.SyncEntityHandler
import com.carlosamaral.petlives.shared.integration.SyncOp
import com.carlosamaral.petlives.shared.integration.SyncOperationCommand
import com.carlosamaral.petlives.shared.integration.SyncStatus
import com.carlosamaral.petlives.shared.security.ScopeService
import java.time.Instant
import java.util.UUID
import org.springframework.jdbc.core.simple.JdbcClient
import org.springframework.stereotype.Component
import org.springframework.transaction.annotation.Transactional
import tools.jackson.databind.JsonNode
import tools.jackson.databind.node.ObjectNode

/*
 * Push do aparelho (contratos §9.2) para as entidades clínicas append-only. O framework de sync cuida de idempotência
 * por chave, ordem e transação por operação; aqui só se decide CRIAR, DUPLICATE ou REJEITAR com o mesmo Problem da web.
 */

private fun immutable() = ProblemException(ProblemType.IMMUTABLE_RECORD, "Registro clínico já gravado com conteúdo diferente; envie uma correção.")

/** Corpo do aparelho com o `id` da operação e o `eventAt` do envelope quando o payload não traz. */
private fun bodyOf(cmd: SyncOperationCommand): ObjectNode {
    val payload = cmd.payload
    if (!payload.isObject) throw Problems.validation("payload", "INVALID_FORMAT", "O payload deve ser um objeto.")
    val body = payload.deepCopy() as ObjectNode
    body.put("id", cmd.id.toString())
    if (!body.hasNonNull("eventAt") && cmd.eventAt != null) body.put("eventAt", cmd.eventAt.toString())
    return body
}

private fun optsOf(cmd: SyncOperationCommand) = WriteOpts(cmd.recordedAt, cmd.recordedOffline)

private fun rejectDelete(cmd: SyncOperationCommand) {
    if (cmd.op == SyncOp.DELETE) throw immutable()
}

@Component
class EncounterSyncHandler(private val encounters: EncounterService, private val repo: ClinicalRepository, private val scope: ScopeService) : SyncEntityHandler {
    override val entity: String = "encounter"

    @Transactional
    override fun apply(command: SyncOperationCommand): SyncApplyResult {
        rejectDelete(command)
        val body = bodyOf(command)
        if (!body.hasNonNull("startedAt") && command.eventAt != null) body.put("startedAt", command.eventAt.toString())
        val finish = body.get("status")?.takeIf { it.isString }?.stringValue() == "FINISHED"
        val existing = repo.encounterById(command.id)
        if (existing == null) {
            encounters.create(body, optsOf(command))
            if (finish) encounters.finish(command.id, body, optsOf(command))
            return SyncApplyResult(SyncStatus.APPLIED, repo.encounterById(command.id)!!.version)
        }
        // Existe: precisa estar no escopo e repetir o conteúdo imutável (animal e início); só a finalização é novidade.
        val visible = repo.scopedEncounter(command.id) ?: throw Problems.notFound("Atendimento não encontrado.")
        val startedAt = body.get("startedAt")?.takeIf { it.isString }?.stringValue()?.let { runCatching { Instant.parse(it).truncatedTo(java.time.temporal.ChronoUnit.MICROS) }.getOrNull() }
        val animalId = body.get("animalId")?.takeIf { it.isString }?.stringValue()
        if (animalId != visible.animalId.toString() || startedAt != visible.startedAt) throw immutable()
        if (finish && visible.status == "OPEN") {
            encounters.finish(command.id, body, optsOf(command))
            return SyncApplyResult(SyncStatus.APPLIED, repo.encounterById(command.id)!!.version)
        }
        return SyncApplyResult(SyncStatus.DUPLICATE, visible.version)
    }
}

@Component
class MeasurementSyncHandler(private val service: MeasurementService, private val repo: ClinicalRepository, private val scope: ScopeService) : SyncEntityHandler {
    override val entity: String = "measurement"

    @Transactional
    override fun apply(command: SyncOperationCommand): SyncApplyResult {
        rejectDelete(command)
        val body = bodyOf(command)
        repo.measurement(command.id)?.let { row ->
            repo.scopedEncounter(row.encounterId) ?: throw Problems.notFound("Aferição não encontrada.")
            if (!service.sameContent(row, body)) throw immutable()
            return SyncApplyResult(SyncStatus.DUPLICATE, row.meta.version)
        }
        val previousId = uuidField(body, "previousVersionId")
        val write = if (previousId != null) {
            service.correct(previousId, body, optsOf(command))
        } else {
            // Gap do contrato: o payload de criação da aferição não traz o atendimento; o aparelho envia `encounterId`.
            service.create(uuidField(body, "encounterId") ?: throw Problems.validation("encounterId", "REQUIRED", "Informe o atendimento da aferição."), body, optsOf(command))
        }
        return SyncApplyResult(SyncStatus.APPLIED, repo.measurement(command.id)!!.meta.version, alerts = write.response.alerts)
    }
}

@Component
class AnamnesisSyncHandler(private val service: AnamnesisService, private val repo: ClinicalRepository) : SyncEntityHandler {
    override val entity: String = "anamnesis"

    @Transactional
    override fun apply(command: SyncOperationCommand): SyncApplyResult {
        rejectDelete(command)
        val body = bodyOf(command)
        repo.anamnesis(command.id)?.let { row ->
            repo.scopedEncounter(row.encounterId) ?: throw Problems.notFound("Anamnese não encontrada.")
            if (!service.sameContent(row, body)) throw immutable()
            return SyncApplyResult(SyncStatus.DUPLICATE, row.meta.version)
        }
        val previousId = uuidField(body, "previousVersionId")
        if (previousId != null) service.correct(previousId, body, optsOf(command))
        else service.create(uuidField(body, "encounterId") ?: throw Problems.validation("encounterId", "REQUIRED", "Informe o atendimento da anamnese."), body, optsOf(command))
        return SyncApplyResult(SyncStatus.APPLIED, repo.anamnesis(command.id)!!.meta.version)
    }
}

private fun uuidField(body: JsonNode, field: String): UUID? {
    val n = body.get(field)?.takeIf { it.isString } ?: return null
    return runCatching { UUID.fromString(n.stringValue()) }.getOrNull()
        ?: throw Problems.validation(field, "INVALID_FORMAT", "Identificador (UUID) inválido.")
}

/** Aplica `CHOOSE_VERSION` de conflito `DIVERGENT_CORRECTION` (S3): preteri as versões não escolhidas. */
abstract class TableDivergentResolver(private val jdbc: JdbcClient, private val table: String) : DivergentCorrectionResolver {
    @Transactional
    override fun chooseVersion(conflictId: UUID, chosenVersionId: UUID, competingRecordIds: List<UUID>) {
        val rejected = competingRecordIds.filter { it != chosenVersionId }.toSet()
        if (rejected.isNotEmpty()) jdbc.sql("UPDATE $table SET rejected_by_conflict_id = :c WHERE id IN (:ids)").param("c", conflictId).param("ids", rejected).update()
        jdbc.sql("UPDATE $table SET divergent_correction = false WHERE id = :id").param("id", chosenVersionId).update()
    }
}

@Component
class MeasurementDivergentResolver(jdbc: JdbcClient) : TableDivergentResolver(jdbc, "measurement") {
    override val entity: String = "measurement"
}

@Component
class AnamnesisDivergentResolver(jdbc: JdbcClient) : TableDivergentResolver(jdbc, "anamnesis") {
    override val entity: String = "anamnesis"
}
