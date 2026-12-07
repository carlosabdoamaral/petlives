package com.carlosamaral.petlives.sync.adapter.persistence

import com.carlosamaral.petlives.shared.domain.Page
import com.carlosamaral.petlives.shared.domain.PageRequest
import com.carlosamaral.petlives.shared.domain.Profile
import com.carlosamaral.petlives.shared.domain.SourceDevice
import com.carlosamaral.petlives.shared.domain.Uuid7
import com.carlosamaral.petlives.shared.integration.OpenFieldConflict
import com.carlosamaral.petlives.shared.persistence.KeysetPaginator
import com.carlosamaral.petlives.shared.persistence.SortSpec
import com.carlosamaral.petlives.shared.persistence.instant
import com.carlosamaral.petlives.shared.persistence.instantOrNull
import com.carlosamaral.petlives.shared.persistence.longOrNull
import com.carlosamaral.petlives.shared.persistence.uuid
import com.carlosamaral.petlives.shared.persistence.uuidOrNull
import com.carlosamaral.petlives.shared.security.CurrentUser
import com.carlosamaral.petlives.shared.security.ScopeService
import com.carlosamaral.petlives.shared.security.SqlFilter
import com.carlosamaral.petlives.sync.domain.SAFE_TXID
import java.time.Instant
import java.util.UUID
import org.springframework.jdbc.core.simple.JdbcClient
import org.springframework.stereotype.Component
import tools.jackson.databind.JsonNode
import tools.jackson.databind.ObjectMapper

/** Linha de `sync_operation` (log de idempotência). */
data class StoredOperation(val id: UUID, val status: String, val requestHash: String, val response: JsonNode, val entity: String, val entityId: UUID)

@Component
class SyncOperationRepository(private val jdbc: JdbcClient, private val mapper: ObjectMapper) {

    fun find(userId: UUID, key: UUID): StoredOperation? =
        jdbc.sql("SELECT id, status, request_hash, CAST(response AS text) AS response_json, entity, entity_id FROM sync_operation WHERE user_id = :u AND idempotency_key = :k")
            .param("u", userId).param("k", key).query { rs, _ ->
                StoredOperation(rs.uuid("id"), rs.getString("status"), rs.getString("request_hash").trim(), mapper.readTree(rs.getString("response_json")), rs.getString("entity"), rs.uuid("entity_id"))
            }.optional().orElse(null)

    fun insert(
        id: UUID, userId: UUID, key: UUID, deviceId: String, sourceDevice: SourceDevice, entity: String, entityId: UUID,
        op: String, status: String, hash: String, response: JsonNode,
    ) {
        jdbc.sql(
            "INSERT INTO sync_operation (id, user_id, idempotency_key, device_id, source_device, entity, entity_id, op, status, request_hash, response) " +
                "VALUES (:id, :u, :k, :d, :sd, :e, :eid, :op, :s, :h, CAST(:r AS jsonb))",
        ).param("id", id).param("u", userId).param("k", key).param("d", deviceId.take(64)).param("sd", sourceDevice.name).param("e", entity)
            .param("eid", entityId).param("op", op).param("s", status).param("h", hash).param("r", mapper.writeValueAsString(response)).update()
    }
}

class ConflictRow(
    val id: UUID, val kind: String, val entity: String, val entityId: UUID, val field: String?,
    val serverValue: JsonNode?, val clientValue: JsonNode?, val baseVersion: Long?, val serverFieldVersion: Long?,
    val competing: List<UUID>, val addressId: UUID?, val clientUserId: UUID, val serverUserId: UUID?, val syncOperationId: UUID?,
    val state: String, val resolution: String?, val resolvedValue: JsonNode?, val resolvedBy: UUID?, val resolvedAt: Instant?,
    val detectedAt: Instant, val sourceDevice: String, val version: Long, val serverSeq: Long,
)

data class ConflictFilter(
    val state: String, val kind: String?, val entity: String?, val addressId: UUID?, val clientUserId: UUID?, val sourceDevice: String?,
)

/** Novo conflito (todos os tipos). `sourceDevice` e `actorId` vêm de quem grava. */
data class NewConflict(
    val kind: String, val entity: String, val entityId: UUID, val field: String? = null,
    val serverValue: JsonNode? = null, val clientValue: JsonNode? = null, val baseVersion: Long? = null, val serverFieldVersion: Long? = null,
    val competing: List<UUID> = emptyList(), val addressId: UUID? = null, val clientUserId: UUID, val serverUserId: UUID? = null,
    val syncOperationId: UUID? = null,
)

@Component
class SyncConflictRepository(private val jdbc: JdbcClient, private val mapper: ObjectMapper, private val paginator: KeysetPaginator) {

    private val cols = """
        c.id, c.kind, c.entity, c.entity_id, c.field, CAST(c.server_value AS text) AS server_json, CAST(c.client_value AS text) AS client_json,
        c.base_version, c.server_field_version, CAST(c.competing_record_ids AS text) AS competing_text, c.address_id, c.client_user_id,
        c.server_user_id, c.sync_operation_id, c.state, c.resolution, CAST(c.resolved_value AS text) AS resolved_json, c.resolved_by,
        c.resolved_at, c.created_at, c.source_device, c.version, c.server_seq
    """.trimIndent()

    private fun map(rs: java.sql.ResultSet): ConflictRow = ConflictRow(
        rs.uuid("id"), rs.getString("kind"), rs.getString("entity"), rs.uuid("entity_id"), rs.getString("field"),
        rs.getString("server_json")?.let { mapper.readTree(it) }, rs.getString("client_json")?.let { mapper.readTree(it) },
        rs.longOrNull("base_version"), rs.longOrNull("server_field_version"),
        rs.getString("competing_text")?.trim('{', '}')?.split(',')?.filter { it.isNotBlank() }?.map { UUID.fromString(it) } ?: emptyList(),
        rs.uuidOrNull("address_id"), rs.uuid("client_user_id"), rs.uuidOrNull("server_user_id"), rs.uuidOrNull("sync_operation_id"),
        rs.getString("state"), rs.getString("resolution"), rs.getString("resolved_json")?.let { mapper.readTree(it) }, rs.uuidOrNull("resolved_by"),
        rs.instantOrNull("resolved_at"), rs.instant("created_at"), rs.getString("source_device"), rs.getLong("version"), rs.getLong("server_seq"),
    )

    /**
     * Visibilidade de S1–S3 (contratos §8.3): ADMIN todos; VET os conflitos em que é o autor do lado do cliente ou do
     * servidor, dentro do escopo (`address_id` nulo, p. ex. tutor sem animal no escopo, só exige ser parte). Demais perfis: nada.
     */
    fun visibility(user: CurrentUser, alias: String = "c", param: String = "visAddressIds"): SqlFilter = when (user.profile) {
        Profile.ADMIN -> SqlFilter("TRUE")
        Profile.VET -> {
            val byAddress = ScopeService.addressFilter(user.scope, "$alias.address_id", param)
            SqlFilter(
                "(($alias.client_user_id = :visUserId OR $alias.server_user_id = :visUserId) AND ($alias.address_id IS NULL OR ${byAddress.sql}))",
                byAddress.params + ("visUserId" to user.id),
            )
        }
        else -> SqlFilter("FALSE")
    }

    fun insert(c: NewConflict, sourceDevice: SourceDevice): UUID {
        val id = Uuid7.generate()
        jdbc.sql(
            """
            INSERT INTO sync_conflict (id, created_by, updated_by, source_device, kind, entity, entity_id, field, server_value, client_value, base_version,
                server_field_version, competing_record_ids, address_id, client_user_id, server_user_id, sync_operation_id, state)
            VALUES (:id, :cu, :cu, :sd, :kind, :entity, :eid, :field, CAST(:sv AS jsonb), CAST(:cv AS jsonb), :bv, :sfv, CAST(:comp AS uuid[]), :addr, :cu, :su, :op, 'OPEN')
            """.trimIndent(),
        ).param("id", id).param("cu", c.clientUserId).param("sd", sourceDevice.name).param("kind", c.kind).param("entity", c.entity).param("eid", c.entityId)
            .param("field", c.field).param("sv", c.serverValue?.let { mapper.writeValueAsString(it) }).param("cv", c.clientValue?.let { mapper.writeValueAsString(it) })
            .param("bv", c.baseVersion).param("sfv", c.serverFieldVersion)
            .param("comp", if (c.competing.isEmpty()) null else c.competing.joinToString(",", "{", "}"))
            .param("addr", c.addressId).param("su", c.serverUserId).param("op", c.syncOperationId).update()
        return id
    }

    fun find(id: UUID, visible: SqlFilter, forUpdate: Boolean = false): ConflictRow? =
        jdbc.sql("SELECT $cols FROM sync_conflict c WHERE c.id = :id AND c.deleted_at IS NULL AND ${visible.sql}" + if (forUpdate) " FOR UPDATE OF c" else "")
            .param("id", id).params(visible.params).query { rs, _ -> map(rs) }.optional().orElse(null)

    fun findMany(ids: Collection<UUID>): List<ConflictRow> =
        if (ids.isEmpty()) emptyList() else jdbc.sql("SELECT $cols FROM sync_conflict c WHERE c.id IN (:ids)").param("ids", ids.toSet()).query { rs, _ -> map(rs) }.list()

    private val sorts = listOf(
        SortSpec("entity", "c.entity || '|' || CAST(c.entity_id AS text) || '|' || to_char(c.created_at AT TIME ZONE 'UTC', 'YYYY-MM-DD\"T\"HH24:MI:SS.US')"),
        SortSpec("-detectedAt", "c.created_at", desc = true, sqlType = "timestamptz"),
    )

    fun page(filter: ConflictFilter, user: CurrentUser, request: PageRequest): Page<ConflictRow> {
        val vis = visibility(user)
        val where = StringBuilder("WHERE c.deleted_at IS NULL AND ${vis.sql} AND c.state = :state")
        val params = LinkedHashMap<String, Any?>(vis.params)
        params["state"] = filter.state
        filter.kind?.let { where.append(" AND c.kind = :kind"); params["kind"] = it }
        filter.entity?.let { where.append(" AND c.entity = :entity"); params["entity"] = it }
        filter.addressId?.let { where.append(" AND c.address_id = :addressId"); params["addressId"] = it }
        filter.clientUserId?.let { where.append(" AND c.client_user_id = :clientUserId"); params["clientUserId"] = it }
        filter.sourceDevice?.let { where.append(" AND c.source_device = :sourceDevice"); params["sourceDevice"] = it }
        return paginator.page(cols, "FROM sync_conflict c $where", params, sorts, request, idExpr = "c.id") { rs, _ -> map(rs) }
    }

    fun openCount(user: CurrentUser): Int {
        val vis = visibility(user)
        return jdbc.sql("SELECT count(*) FROM sync_conflict c WHERE c.deleted_at IS NULL AND c.state = 'OPEN' AND ${vis.sql}")
            .params(vis.params).query(Int::class.java).single()
    }

    fun openFieldConflicts(user: CurrentUser, entity: String, entityId: UUID): List<OpenFieldConflict> {
        val vis = visibility(user)
        return jdbc.sql(
            "SELECT c.field, c.id FROM sync_conflict c WHERE c.deleted_at IS NULL AND c.state = 'OPEN' AND c.kind = 'FIELD' AND c.entity = :e AND c.entity_id = :id AND ${vis.sql} ORDER BY c.created_at, c.id",
        ).param("e", entity).param("id", entityId).params(vis.params).query { rs, _ -> OpenFieldConflict(rs.getString("field"), rs.uuid("id")) }.list()
    }

    /** Fecha o conflito; devolve `false` se já não estava `OPEN` (resolução concorrente). */
    fun markResolved(id: UUID, resolution: String, resolvedValue: JsonNode?, userId: UUID, device: SourceDevice): Boolean =
        jdbc.sql(
            "UPDATE sync_conflict SET state = 'RESOLVED', resolution = :r, resolved_value = CAST(:v AS jsonb), resolved_by = :u, resolved_at = now(), updated_by = :u, source_device = :d " +
                "WHERE id = :id AND state = 'OPEN'",
        ).param("r", resolution).param("v", resolvedValue?.let { mapper.writeValueAsString(it) }).param("u", userId).param("d", device.name).param("id", id).update() == 1

    // ---------------------------------------------------------------- pull de conflitos (VET: próprios)

    fun changesSince(user: CurrentUser, cursor: Long, limit: Int): List<ConflictRow> {
        val vis = visibility(user)
        return jdbc.sql(
            "SELECT $cols FROM sync_conflict c WHERE c.server_seq > :cursor AND c.server_txid < $SAFE_TXID AND ${vis.sql} ORDER BY c.server_seq LIMIT :limit",
        ).param("cursor", cursor).param("limit", limit).params(vis.params).query { rs, _ -> map(rs) }.list()
    }
}
