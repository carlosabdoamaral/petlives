package com.carlosamaral.petlives.sync.application

import com.carlosamaral.petlives.shared.domain.FieldError
import com.carlosamaral.petlives.shared.domain.ProblemException
import com.carlosamaral.petlives.shared.domain.ProblemType
import com.carlosamaral.petlives.shared.domain.Problems
import com.carlosamaral.petlives.shared.integration.SyncApplyResult
import com.carlosamaral.petlives.shared.integration.SyncEntityHandler
import com.carlosamaral.petlives.shared.integration.SyncOp
import com.carlosamaral.petlives.shared.integration.SyncOperationCommand
import com.carlosamaral.petlives.shared.integration.SyncStatus
import com.carlosamaral.petlives.shared.security.CurrentUser
import com.carlosamaral.petlives.shared.security.ScopeService
import com.carlosamaral.petlives.shared.web.ProblemWriter
import com.carlosamaral.petlives.shared.web.SourceDeviceResolver
import com.carlosamaral.petlives.sync.adapter.persistence.StoredOperation
import com.carlosamaral.petlives.sync.adapter.persistence.SyncOperationRepository
import com.carlosamaral.petlives.sync.domain.RequestHasher
import com.carlosamaral.petlives.sync.domain.SyncEntities
import com.fasterxml.jackson.annotation.JsonInclude
import java.time.Clock
import java.time.Instant
import java.time.format.DateTimeParseException
import java.util.UUID
import org.slf4j.LoggerFactory
import org.springframework.dao.DuplicateKeyException
import org.springframework.jdbc.core.simple.JdbcClient
import org.springframework.stereotype.Service
import org.springframework.transaction.PlatformTransactionManager
import org.springframework.transaction.TransactionDefinition
import org.springframework.transaction.support.TransactionTemplate
import tools.jackson.databind.JsonNode
import tools.jackson.databind.ObjectMapper
import tools.jackson.databind.node.ObjectNode

data class SyncConflictResultDto(val conflictId: UUID, val field: String?, val kind: String, val serverValue: Any?)

/** `SyncOperationResult` (contratos §9.2). `version` e `serverSeq` saem como `null` explícito. */
data class SyncOperationResultDto(
    val idempotencyKey: String,
    val entity: String,
    val id: String,
    val status: String,
    val version: Long?,
    val serverSeq: Long?,
    @get:JsonInclude(JsonInclude.Include.NON_NULL) val conflicts: List<SyncConflictResultDto>? = null,
    @get:JsonInclude(JsonInclude.Include.NON_NULL) val problem: Map<String, Any?>? = null,
    @get:JsonInclude(JsonInclude.Include.NON_NULL) val alerts: List<Any>? = null,
)

data class SyncPushResponse(val serverTime: Instant, val results: List<Any>)

/** Leitura de `version` e `server_seq` da linha de uma entidade sincronizável (nome da entidade = nome da tabela). */
@org.springframework.stereotype.Component
class SyncEntityStamps(private val jdbc: JdbcClient) {
    fun of(entity: String, id: UUID): Pair<Long, Long>? {
        val table = SyncEntities.tables[entity] ?: return null
        return try {
            jdbc.sql("SELECT version, server_seq FROM $table WHERE id = :id").param("id", id)
                .query { rs, _ -> rs.getLong("version") to rs.getLong("server_seq") }.optional().orElse(null)
        } catch (e: org.springframework.dao.DataAccessException) {
            null
        }
    }
}

private class ParsedOperation(
    val key: UUID, val entity: String, val op: SyncOp, val id: UUID, val baseVersion: Long?, val changedFields: List<String>?,
    val payload: JsonNode, val eventAt: Instant?, val recordedAt: Instant, val recordedOffline: Boolean, val hash: String,
)

/**
 * Y2: push idempotente. Cada operação roda na sua transação (REQUIRES_NEW) e na ordem enviada; falha de uma não desfaz as
 * outras. Idempotência por `(userId, idempotencyKey)` com hash SHA-256 do pedido. O orquestrador NÃO é `@Transactional`.
 */
@Service
class SyncPushService(
    handlerBeans: List<SyncEntityHandler>,
    txManager: PlatformTransactionManager,
    private val operations: SyncOperationRepository,
    private val scope: ScopeService,
    private val devices: SourceDeviceResolver,
    private val mapper: ObjectMapper,
    private val stamps: SyncEntityStamps,
    private val problems: ProblemWriter,
    private val clock: Clock,
) {
    private val log = LoggerFactory.getLogger(SyncPushService::class.java)
    private val handlers: Map<String, SyncEntityHandler> = handlerBeans.associateBy { it.entity }
    private val requiresNew = TransactionTemplate(txManager).apply { propagationBehavior = TransactionDefinition.PROPAGATION_REQUIRES_NEW }

    fun push(bytes: ByteArray): SyncPushResponse {
        if (bytes.size > MAX_BODY_BYTES) {
            throw ProblemException(ProblemType.VALIDATION_ERROR, "O corpo da requisição excede 5 MB.", listOf(FieldError("body", "TOO_LARGE", "Envie lotes menores.")), status = 413)
        }
        val root = try {
            mapper.readTree(bytes)
        } catch (e: Exception) {
            throw Problems.validation("body", "INVALID_FORMAT", "Corpo da requisição ausente ou malformado.")
        }
        if (root == null || !root.isObject) throw Problems.validation("body", "INVALID_FORMAT", "O corpo deve ser um objeto JSON.")
        val deviceId = root.get("deviceId")?.takeIf { it.isString }?.stringValue()?.trim()
        if (deviceId.isNullOrEmpty()) throw Problems.validation("deviceId", "REQUIRED", "Informe o identificador do aparelho.")
        val ops = root.get("operations")
        if (ops == null || !ops.isArray) throw Problems.validation("operations", "REQUIRED", "Informe a lista de operações.")

        val user = scope.current()
        val results = ArrayList<Any>(ops.size())
        ops.forEach { results.add(processOne(user, deviceId, it)) }
        return SyncPushResponse(Instant.now(clock), results)
    }

    // ------------------------------------------------------------------ uma operação

    private fun processOne(user: CurrentUser, deviceId: String, node: JsonNode): JsonNode {
        val keyText = node.get("idempotencyKey")?.takeIf { it.isString }?.stringValue() ?: ""
        val entityText = node.get("entity")?.takeIf { it.isString }?.stringValue() ?: ""
        val idText = node.get("id")?.takeIf { it.isString }?.stringValue() ?: ""
        val parsed = try {
            parse(node)
        } catch (e: ProblemException) {
            return rejected(keyText, entityText, idText, e)
        }

        operations.find(user.id, parsed.key)?.let { return replay(parsed, it) }

        val device = devices.resolve(user.profile)
        val opId = UUID.randomUUID()
        return try {
            requiresNew.execute {
                val outcome = dispatch(user, parsed, opId, deviceId)
                val stamp = stamps.of(parsed.entity, parsed.id)
                val dto = SyncOperationResultDto(
                    parsed.key.toString(), parsed.entity, parsed.id.toString(), outcome.status.name,
                    outcome.version ?: stamp?.first, stamp?.second,
                    conflicts = outcome.conflicts.takeIf { it.isNotEmpty() }?.map { SyncConflictResultDto(it.conflictId, it.field, it.kind, it.serverValue) },
                    alerts = outcome.alerts.takeIf { it.isNotEmpty() },
                )
                val json = mapper.valueToTree<ObjectNode>(dto)
                val stored = when (outcome.status) {
                    SyncStatus.CONFLICT -> "CONFLICT"
                    SyncStatus.REJECTED -> "REJECTED"
                    else -> "APPLIED"
                }
                operations.insert(opId, user.id, parsed.key, deviceId, device, parsed.entity, parsed.id, parsed.op.name, stored, parsed.hash, json)
                json
            }!!
        } catch (e: ProblemException) {
            storeRejected(user, deviceId, parsed, e)
            rejected(parsed.key.toString(), parsed.entity, parsed.id.toString(), e)
        } catch (e: DuplicateKeyException) {
            // Mesma chave processada em paralelo: a outra transação venceu.
            operations.find(user.id, parsed.key)?.let { replay(parsed, it) }
                ?: rejected(parsed.key.toString(), parsed.entity, parsed.id.toString(), ProblemException(ProblemType.INTERNAL_ERROR, null))
        } catch (e: Exception) {
            log.error("Falha inesperada em operação de sync ({}): {}", parsed.entity, e.javaClass.name)
            rejected(parsed.key.toString(), parsed.entity, parsed.id.toString(), ProblemException(ProblemType.INTERNAL_ERROR, null))
        }
    }

    private fun dispatch(user: CurrentUser, op: ParsedOperation, opId: UUID, deviceId: String): SyncApplyResult {
        if (op.entity !in SyncEntities.push) {
            throw Problems.validation("entity", "INVALID_VALUE", "Entidade de sincronização desconhecida.")
        }
        if (user.isTutor && op.entity !in SyncEntities.tutorPush) throw Problems.forbidden("Seu perfil não envia esta entidade.")
        val handler = handlers[op.entity]
            ?: throw Problems.validation("entity", "NOT_SUPPORTED", "Esta entidade ainda não é aceita pela sincronização.")
        return handler.apply(
            SyncOperationCommand(opId, op.entity, op.op, op.id, op.baseVersion, op.changedFields, op.payload, op.eventAt, op.recordedAt, op.recordedOffline, deviceId),
        )
    }

    /** Chave já processada: mesmo hash → DUPLICATE com a resposta original; hash diferente → REJECTED sem gravar. */
    private fun replay(op: ParsedOperation, stored: StoredOperation): JsonNode {
        if (stored.requestHash != op.hash) {
            return rejected(op.key.toString(), op.entity, op.id.toString(), ProblemException(ProblemType.IDEMPOTENCY_KEY_REUSE, "Esta chave de idempotência já foi usada com outro conteúdo."))
        }
        val response = stored.response
        val copy: ObjectNode = if (response.isObject && !response.has("redacted")) {
            (response.deepCopy() as ObjectNode)
        } else {
            // Resposta redigida (anonimização do tutor): reconstrói o mínimo a partir das colunas.
            mapper.valueToTree(SyncOperationResultDto(op.key.toString(), stored.entity, stored.entityId.toString(), "DUPLICATE", null, null))
        }
        copy.put("status", SyncStatus.DUPLICATE.name)
        return copy
    }

    private fun storeRejected(user: CurrentUser, deviceId: String, op: ParsedOperation, e: ProblemException) {
        try {
            val json = rejected(op.key.toString(), op.entity, op.id.toString(), e)
            requiresNew.executeWithoutResult {
                operations.insert(UUID.randomUUID(), user.id, op.key, deviceId, devices.resolve(user.profile), op.entity, op.id, op.op.name, "REJECTED", op.hash, json)
            }
        } catch (ignored: DuplicateKeyException) {
            // outra execução já gravou
        } catch (ex: Exception) {
            log.warn("Não foi possível gravar a operação rejeitada: {}", ex.javaClass.name)
        }
    }

    private fun rejected(key: String, entity: String, id: String, e: ProblemException): ObjectNode {
        val body = problems.body(e.type, e.status, e.detail, devices.currentRequest()?.requestURI, e.errors, e.extras)
        return mapper.valueToTree(SyncOperationResultDto(key, entity, id, SyncStatus.REJECTED.name, null, null, problem = body))
    }

    // ------------------------------------------------------------------ leitura do pedido

    private fun parse(node: JsonNode): ParsedOperation {
        if (!node.isObject) throw Problems.validation("operations[]", "INVALID_FORMAT", "Cada operação deve ser um objeto.")
        val errors = ArrayList<FieldError>()
        fun text(name: String): String? = node.get(name)?.takeIf { it.isString }?.stringValue()
        fun uuid(name: String): UUID? = text(name)?.let { t -> try { UUID.fromString(t) } catch (e: IllegalArgumentException) { null } }
        val key = uuid("idempotencyKey").also { if (it == null) errors += FieldError("idempotencyKey", "INVALID_FORMAT", "Informe um UUID.") }
        val id = uuid("id").also { if (it == null) errors += FieldError("id", "INVALID_FORMAT", "Informe um UUID.") }
        val entity = text("entity").also { if (it.isNullOrBlank()) errors += FieldError("entity", "REQUIRED", "Campo obrigatório.") }
        val op = text("op")?.let { o -> SyncOp.entries.firstOrNull { it.name == o } }.also { if (it == null) errors += FieldError("op", "INVALID_VALUE", "Use UPSERT ou DELETE.") }
        var baseVersion: Long? = null
        node.get("baseVersion")?.takeIf { !it.isNull }?.let {
            if (it.isIntegralNumber && it.asLong() >= 1) baseVersion = it.asLong() else errors += FieldError("baseVersion", "INVALID_FORMAT", "Inteiro maior ou igual a 1.")
        }
        var changed: List<String>? = null
        node.get("changedFields")?.takeIf { !it.isNull }?.let { arr ->
            if (arr.isArray && arr.all { it.isString }) changed = arr.map { it.stringValue() } else errors += FieldError("changedFields", "INVALID_FORMAT", "Lista de nomes de campo.")
        }
        val payloadNode = node.get("payload")
        val payload: JsonNode = when {
            payloadNode == null || payloadNode.isNull -> mapper.createObjectNode()
            payloadNode.isObject -> payloadNode
            else -> { errors += FieldError("payload", "INVALID_FORMAT", "Deve ser um objeto."); mapper.createObjectNode() }
        }
        fun instant(name: String, required: Boolean): Instant? {
            val n = node.get(name)
            if (n == null || n.isNull) { if (required) errors += FieldError(name, "REQUIRED", "Campo obrigatório."); return null }
            return try { Instant.parse(n.stringValue()) } catch (e: Exception) { errors += FieldError(name, "INVALID_FORMAT", "Use data e hora ISO-8601 em UTC."); null }
        }
        val eventAt = instant("eventAt", false)
        val recordedAt = instant("recordedAt", true)
        val offline = node.get("recordedOffline")?.takeIf { it.isBoolean }?.booleanValue() ?: false
        if (errors.isNotEmpty()) throw Problems.validation(errors)
        return ParsedOperation(key!!, entity!!, op!!, id!!, baseVersion, changed, payload, eventAt, recordedAt!!, offline, RequestHasher.hash(node, mapper))
    }

    companion object {
        const val MAX_BODY_BYTES = 5 * 1024 * 1024
    }
}
