package com.carlosamaral.petlives.sync.adapter.registry

import com.carlosamaral.petlives.registry.application.AnimalExtrasService
import com.carlosamaral.petlives.registry.application.AnimalService
import com.carlosamaral.petlives.registry.application.AnimalSpecs
import com.carlosamaral.petlives.registry.application.TutorService
import com.carlosamaral.petlives.registry.application.TutorSpecs
import com.carlosamaral.petlives.shared.domain.LastWriteWins
import com.carlosamaral.petlives.shared.domain.ProblemException
import com.carlosamaral.petlives.shared.domain.ProblemType
import com.carlosamaral.petlives.shared.domain.Problems
import com.carlosamaral.petlives.shared.integration.SyncApplyResult
import com.carlosamaral.petlives.shared.integration.SyncConflictInfo
import com.carlosamaral.petlives.shared.integration.SyncEntityHandler
import com.carlosamaral.petlives.shared.integration.SyncOp
import com.carlosamaral.petlives.shared.integration.SyncOperationCommand
import com.carlosamaral.petlives.shared.integration.SyncStatus
import com.carlosamaral.petlives.shared.persistence.CadastroRow
import com.carlosamaral.petlives.shared.persistence.FieldSpec
import com.carlosamaral.petlives.shared.persistence.LwwPatcher
import com.carlosamaral.petlives.shared.persistence.ParseMode
import com.carlosamaral.petlives.shared.persistence.SpecParser
import com.carlosamaral.petlives.shared.persistence.uuidOrNull
import com.carlosamaral.petlives.shared.security.CurrentUser
import com.carlosamaral.petlives.shared.security.ScopeService
import com.carlosamaral.petlives.sync.adapter.persistence.NewConflict
import com.carlosamaral.petlives.sync.application.SyncConflictWriter
import com.carlosamaral.petlives.sync.domain.toJson
import java.util.UUID
import org.springframework.jdbc.core.simple.JdbcClient
import org.springframework.stereotype.Component
import tools.jackson.databind.JsonNode
import tools.jackson.databind.ObjectMapper
import tools.jackson.databind.node.ObjectNode

/** Conflito de campo detectado por [LwwPlan]. */
class FieldConflictPlan(val field: String, val serverValue: Any?, val clientNode: JsonNode, val serverFieldVersion: Long, val serverUserId: UUID?)

/** Resultado do LWW de uma operação: corpo do PATCH só com campos sem conflito + conflitos a gravar. */
class LwwPlan(val patchBody: ObjectNode, val hasWork: Boolean, val conflicts: List<FieldConflictPlan>)

/**
 * Motor do LWW por campo do push (ADR-009). Reaproveita [SpecParser] e [LastWriteWins] (a regra de conflito é uma só):
 * campos que conflitam ficam com o valor do servidor e viram `sync_conflict`; os demais seguem no PATCH normal do serviço.
 */
object LwwPlanner {
    private val RESERVED = setOf("id", "baseVersion", "version")

    fun plan(specs: List<FieldSpec>, row: CadastroRow, payload: JsonNode, changedFields: List<String>?, baseVersion: Long, mapper: ObjectMapper): LwwPlan {
        val specNames = specs.map { it.name }.toSet()
        val wanted = (changedFields ?: payload.propertyNames().toList()).filter { it !in RESERVED && payload.has(it) }
        val specKeys = wanted.filter { it in specNames }
        val passthrough = wanted.filter { it !in specNames }

        val specBody = mapper.createObjectNode()
        specKeys.forEach { specBody.set(it, payload.get(it)) }
        val parsed = SpecParser.parse(specs, specBody, ParseMode.PATCH)
        if (parsed.errors.isNotEmpty()) throw Problems.validation(parsed.errors)

        val lww = LastWriteWins.resolve(row.values, row.fieldVersions, baseVersion, parsed.values)
        val conflictNames = lww.conflicts.map { it.field }.toSet()
        val body = mapper.createObjectNode()
        body.put("baseVersion", baseVersion)
        (specKeys + passthrough).filter { it !in conflictNames }.forEach { body.set(it, payload.get(it)) }
        val conflicts = lww.conflicts.map {
            FieldConflictPlan(it.field, it.serverValue, payload.get(it.field), it.serverFieldVersion, row.fieldVersions[it.field]?.by)
        }
        return LwwPlan(body, body.size() > 1, conflicts)
    }
}

/**
 * Base dos handlers de cadastro com LWW por campo (animal e tutor). As regras de validação, escopo e auditoria vêm dos
 * serviços do registry (os mesmos do portal); este handler só decide conflitos e traduz para o contrato do push.
 */
abstract class CadastroSyncHandler(
    final override val entity: String,
    protected val table: String,
    protected val specs: List<FieldSpec>,
    protected val lww: LwwPatcher,
    protected val scope: ScopeService,
    protected val conflicts: SyncConflictWriter,
    protected val mapper: ObjectMapper,
    protected val jdbc: JdbcClient,
) : SyncEntityHandler {

    /** `true` se criou; `false` se o mesmo `id` com o mesmo conteúdo já existia. */
    protected abstract fun create(body: ObjectNode): Boolean
    protected abstract fun patch(id: UUID, body: ObjectNode)
    protected abstract fun delete(id: UUID)
    protected abstract fun visible(actor: CurrentUser, row: CadastroRow): Boolean
    protected abstract fun conflictAddress(row: CadastroRow): UUID?
    protected open fun mayDelete(actor: CurrentUser): Boolean = actor.isVet

    override fun apply(command: SyncOperationCommand): SyncApplyResult {
        val actor = scope.current()
        return when (command.op) {
            SyncOp.DELETE -> {
                if (!mayDelete(actor)) throw Problems.forbidden("Seu perfil não exclui este registro.")
                delete(command.id)
                SyncApplyResult(SyncStatus.APPLIED, versionOf(command.id))
            }
            SyncOp.UPSERT -> if (command.baseVersion == null) upsertCreate(command) else upsertUpdate(command, actor)
        }
    }

    private fun versionOf(id: UUID): Long? = lww.load(table, id, specs, includeDeleted = true)?.version

    private fun upsertCreate(command: SyncOperationCommand): SyncApplyResult {
        val body = (command.payload.deepCopy() as ObjectNode)
        val given = body.get("id")
        if (given != null && !given.isNull && given.stringValue() != command.id.toString()) {
            throw Problems.validation("payload.id", "INVALID_VALUE", "O id do payload difere do id da operação.")
        }
        body.put("id", command.id.toString())
        val created = create(body)
        return SyncApplyResult(if (created) SyncStatus.APPLIED else SyncStatus.DUPLICATE, versionOf(command.id))
    }

    private fun upsertUpdate(command: SyncOperationCommand, actor: CurrentUser): SyncApplyResult {
        val baseVersion = command.baseVersion!!
        val row = lww.load(table, command.id, specs, forUpdate = true, includeDeleted = true)
        if (row == null || !visible(actor, row)) throw Problems.notFound("Registro não encontrado.")

        if (row.deleted) return editAfterDelete(command, actor, row)

        val plan = LwwPlanner.plan(specs, row, command.payload, command.changedFields, baseVersion, mapper)
        val infos = plan.conflicts.map { c ->
            val id = conflicts.record(
                NewConflict(
                    kind = "FIELD", entity = entity, entityId = command.id, field = c.field,
                    serverValue = mapper.toJson(c.serverValue), clientValue = c.clientNode, baseVersion = baseVersion,
                    serverFieldVersion = c.serverFieldVersion, addressId = conflictAddress(row), clientUserId = actor.id,
                    serverUserId = c.serverUserId, syncOperationId = command.syncOperationId,
                ),
            )
            SyncConflictInfo(id, c.field, "FIELD", c.serverValue)
        }
        if (plan.hasWork) patch(command.id, plan.patchBody)
        val version = versionOf(command.id)
        return SyncApplyResult(if (infos.isEmpty()) SyncStatus.APPLIED else SyncStatus.CONFLICT, version, infos)
    }

    private fun editAfterDelete(command: SyncOperationCommand, actor: CurrentUser, row: CadastroRow): SyncApplyResult {
        val client = mapper.createObjectNode()
        (command.changedFields ?: command.payload.propertyNames().toList())
            .filter { it != "id" && it != "baseVersion" && it != "version" && command.payload.has(it) }
            .forEach { client.set(it, command.payload.get(it)) }
        val serverUser = jdbc.sql("SELECT updated_by FROM $table WHERE id = :id").param("id", command.id).query { rs, _ -> rs.uuidOrNull("updated_by") }.optional().orElse(null)
        val id = conflicts.record(
            NewConflict(
                kind = "EDIT_AFTER_DELETE", entity = entity, entityId = command.id, clientValue = client, baseVersion = command.baseVersion,
                addressId = conflictAddress(row), clientUserId = actor.id, serverUserId = serverUser, syncOperationId = command.syncOperationId,
            ),
        )
        return SyncApplyResult(SyncStatus.CONFLICT, row.version, listOf(SyncConflictInfo(id, null, "EDIT_AFTER_DELETE", null)))
    }
}

@Component
class AnimalSyncHandler(
    private val animals: AnimalService, lww: LwwPatcher, scope: ScopeService, conflicts: SyncConflictWriter, mapper: ObjectMapper, jdbc: JdbcClient,
) : CadastroSyncHandler("animal", "animal", AnimalSpecs.all, lww, scope, conflicts, mapper, jdbc) {
    override fun create(body: ObjectNode): Boolean = animals.create(body).second
    override fun patch(id: UUID, body: ObjectNode) { animals.patch(id, body) }
    override fun delete(id: UUID) = animals.delete(id)
    override fun visible(actor: CurrentUser, row: CadastroRow): Boolean =
        scope.canSeeAddress(row.values["addressId"] as UUID) && (!actor.isTutor || row.values["tutorId"] == actor.tutorId)
    override fun conflictAddress(row: CadastroRow): UUID? = row.values["addressId"] as UUID
}

@Component
class TutorSyncHandler(
    private val tutors: TutorService, lww: LwwPatcher, scope: ScopeService, conflicts: SyncConflictWriter, mapper: ObjectMapper, jdbc: JdbcClient,
) : CadastroSyncHandler("tutor", "tutor", TutorSpecs.fields, lww, scope, conflicts, mapper, jdbc) {
    override fun create(body: ObjectNode): Boolean = tutors.create(body).second
    override fun patch(id: UUID, body: ObjectNode) { tutors.patch(id, body) }
    override fun delete(id: UUID) = tutors.delete(id)
    override fun visible(actor: CurrentUser, row: CadastroRow): Boolean = !actor.isTutor && scope.canSeeCompany(row.values["companyId"] as UUID)

    /** Escopo do conflito de tutor: endereço de um animal dele que o usuário enxerga (ou nulo se não houver). */
    override fun conflictAddress(row: CadastroRow): UUID? {
        val filter = scope.addressFilter("a.address_id")
        return jdbc.sql("SELECT a.address_id FROM animal a WHERE a.tutor_id = :t AND a.deleted_at IS NULL AND ${filter.sql} ORDER BY a.created_at, a.id LIMIT 1")
            .param("t", row.id).params(filter.params).query { rs, _ -> rs.uuidOrNull("address_id") }.optional().orElse(null)
    }
}

/** `animal_identifier`: criação (N7) e mudança de status (N8). Sem LWW por campo (não tem `field_versions`). */
@Component
class AnimalIdentifierSyncHandler(
    private val extras: AnimalExtrasService, private val scope: ScopeService, private val jdbc: JdbcClient,
) : SyncEntityHandler {
    override val entity = "animal_identifier"

    override fun apply(command: SyncOperationCommand): SyncApplyResult {
        if (command.op == SyncOp.DELETE) throw Problems.forbidden("Identificações não são excluídas; marque como perdida ou substituída.")
        val payload = (command.payload.deepCopy() as ObjectNode)
        val animalNode = payload.get("animalId")
        payload.remove("animalId")
        if (command.baseVersion == null) {
            val animalId = animalNode?.takeIf { it.isString }?.let { runCatching { UUID.fromString(it.stringValue()) }.getOrNull() }
                ?: throw Problems.validation("payload.animalId", "REQUIRED", "Informe o animal da identificação.")
            payload.put("id", command.id.toString())
            val (dto, created) = extras.addIdentifier(animalId, payload)
            return SyncApplyResult(if (created) SyncStatus.APPLIED else SyncStatus.DUPLICATE, versionOf(dto.id))
        }
        if (scope.current().isTutor) throw Problems.forbidden("Seu perfil não altera o status de identificações.")
        val animalId = jdbc.sql("SELECT animal_id FROM animal_identifier WHERE id = :id AND deleted_at IS NULL").param("id", command.id)
            .query { rs, _ -> rs.uuidOrNull("animal_id") }.optional().orElse(null) ?: throw Problems.notFound("Identificação não encontrada.")
        payload.remove("id")
        val dto = extras.patchIdentifier(animalId, command.id, payload)
        return SyncApplyResult(SyncStatus.APPLIED, versionOf(dto.id))
    }

    private fun versionOf(id: UUID): Long? = jdbc.sql("SELECT version FROM animal_identifier WHERE id = :id").param("id", id).query(Long::class.java).optional().orElse(null)
}

/** `coat_history`: troca de pelagem (N9); registro imutável (sem correção nem exclusão). */
@Component
class CoatHistorySyncHandler(
    private val extras: AnimalExtrasService, private val jdbc: JdbcClient,
) : SyncEntityHandler {
    override val entity = "coat_history"

    override fun apply(command: SyncOperationCommand): SyncApplyResult {
        if (command.op == SyncOp.DELETE || command.baseVersion != null) {
            throw ProblemException(ProblemType.IMMUTABLE_RECORD, "O histórico de pelagem é imutável.")
        }
        val payload = (command.payload.deepCopy() as ObjectNode)
        val animalId = payload.get("animalId")?.takeIf { it.isString }?.let { runCatching { UUID.fromString(it.stringValue()) }.getOrNull() }
            ?: throw Problems.validation("payload.animalId", "REQUIRED", "Informe o animal da troca de pelagem.")
        payload.remove("animalId")
        payload.put("id", command.id.toString())
        val (dto, created) = try {
            extras.changeCoat(animalId, payload)
        } catch (e: ProblemException) {
            if (e.type == ProblemType.ID_ALREADY_USED) throw ProblemException(ProblemType.IMMUTABLE_RECORD, "Já existe um registro com este id e outro conteúdo.")
            throw e
        }
        val version = jdbc.sql("SELECT version FROM coat_history WHERE id = :id").param("id", dto.id).query(Long::class.java).optional().orElse(null)
        return SyncApplyResult(if (created) SyncStatus.APPLIED else SyncStatus.DUPLICATE, version)
    }
}
