package com.carlosamaral.petlives.sync.adapter.registry

import com.carlosamaral.petlives.organization.adapter.persistence.OrganizationReader
import com.carlosamaral.petlives.registry.adapter.persistence.TutorReader
import com.carlosamaral.petlives.registry.application.AnimalService
import com.carlosamaral.petlives.registry.application.TutorDto
import com.carlosamaral.petlives.shared.audit.AuthorRefs
import com.carlosamaral.petlives.shared.domain.AuthorRef
import com.carlosamaral.petlives.shared.domain.CodeLabel
import com.carlosamaral.petlives.shared.integration.SyncChangeRow
import com.carlosamaral.petlives.shared.integration.SyncOp
import com.carlosamaral.petlives.shared.integration.SyncPullSource
import com.carlosamaral.petlives.shared.persistence.instant
import com.carlosamaral.petlives.shared.persistence.localDateOrNull
import com.carlosamaral.petlives.shared.persistence.uuid
import com.carlosamaral.petlives.shared.persistence.uuidOrNull
import com.carlosamaral.petlives.shared.security.ScopeService
import com.carlosamaral.petlives.sync.domain.SAFE_TXID
import java.time.Instant
import java.time.LocalDate
import java.util.UUID
import org.springframework.jdbc.core.simple.JdbcClient
import org.springframework.stereotype.Component

private class Candidate(val id: UUID, val seq: Long, val version: Long, val deleted: Boolean)

private fun JdbcClient.candidates(sql: String, params: Map<String, Any?>): List<Candidate> =
    sql(sql).params(params).query { rs, _ -> Candidate(rs.uuid("id"), rs.getLong("server_seq"), rs.getLong("version"), rs.getBoolean("is_deleted")) }.list()

/** `company`: empresas vinculadas ao usuário (S-COMPANY). */
@Component
class CompanyPullSource(private val jdbc: JdbcClient, private val scope: ScopeService, private val org: OrganizationReader) : SyncPullSource {
    override val entity = "company"
    override fun changesSince(cursor: Long, limit: Int): List<SyncChangeRow> {
        val f = scope.companyFilter("x.id")
        return jdbc.candidates(
            "SELECT x.id, x.server_seq, x.version, x.deleted_at IS NOT NULL AS is_deleted FROM company x WHERE x.server_seq > :cursor AND x.server_txid < $SAFE_TXID AND ${f.sql} ORDER BY x.server_seq LIMIT :limit",
            f.params + mapOf("cursor" to cursor, "limit" to limit),
        ).mapNotNull { c ->
            if (c.deleted) SyncChangeRow(entity, c.id, SyncOp.DELETE, c.seq, c.version, null)
            else org.company(c.id, false)?.let { SyncChangeRow(entity, c.id, SyncOp.UPSERT, c.seq, c.version, it) }
        }
    }
}

/** `address`: endereços do escopo (S-ADDR). */
@Component
class AddressPullSource(private val jdbc: JdbcClient, private val scope: ScopeService, private val org: OrganizationReader) : SyncPullSource {
    override val entity = "address"
    override fun changesSince(cursor: Long, limit: Int): List<SyncChangeRow> {
        val f = scope.addressFilter("x.id")
        return jdbc.candidates(
            "SELECT x.id, x.server_seq, x.version, x.deleted_at IS NOT NULL AS is_deleted FROM address x WHERE x.server_seq > :cursor AND x.server_txid < $SAFE_TXID AND ${f.sql} ORDER BY x.server_seq LIMIT :limit",
            f.params + mapOf("cursor" to cursor, "limit" to limit),
        ).mapNotNull { c ->
            if (c.deleted) SyncChangeRow(entity, c.id, SyncOp.DELETE, c.seq, c.version, null)
            else org.loadAddress(c.id)?.let { SyncChangeRow(entity, c.id, SyncOp.UPSERT, c.seq, c.version, org.addressOf(it)) }
        }
    }
}

/**
 * `animal`: ficha completa na variante do perfil (observador sem tutor; `AnimalService.get` já aplica S-TUTOR e a omissão
 * de dados pessoais). Animal excluído sai como tombstone.
 */
@Component
class AnimalPullSource(private val jdbc: JdbcClient, private val scope: ScopeService, private val animals: AnimalService) : SyncPullSource {
    override val entity = "animal"
    override fun changesSince(cursor: Long, limit: Int): List<SyncChangeRow> {
        val f = scope.animalFilter("a")
        return jdbc.candidates(
            "SELECT a.id, a.server_seq, a.version, a.deleted_at IS NOT NULL AS is_deleted FROM animal a WHERE a.server_seq > :cursor AND a.server_txid < $SAFE_TXID AND ${f.sql} ORDER BY a.server_seq LIMIT :limit",
            f.params + mapOf("cursor" to cursor, "limit" to limit),
        ).mapNotNull { c ->
            if (c.deleted) SyncChangeRow(entity, c.id, SyncOp.DELETE, c.seq, c.version, null)
            else runCatching { animals.get(c.id) }.getOrNull()?.let { SyncChangeRow(entity, c.id, SyncOp.UPSERT, c.seq, c.version, it) }
        }
    }
}

/** `AnimalIdentifierDto` + `animalId` (o DTO da API web não traz o animal, que o app precisa para ligar a linha). */
data class SyncIdentifierData(val id: UUID, val animalId: UUID, val type: String, val value: String, val appliedAt: LocalDate?, val status: String)

@Component
class AnimalIdentifierPullSource(private val jdbc: JdbcClient, private val scope: ScopeService) : SyncPullSource {
    override val entity = "animal_identifier"
    override fun changesSince(cursor: Long, limit: Int): List<SyncChangeRow> {
        val f = scope.animalFilter("a")
        return jdbc.sql(
            """
            SELECT x.id, x.animal_id, x.type, x.value, x.applied_at, x.status, x.server_seq, x.version, x.deleted_at IS NOT NULL AS is_deleted
            FROM animal_identifier x JOIN animal a ON a.id = x.animal_id
            WHERE x.server_seq > :cursor AND x.server_txid < $SAFE_TXID AND ${f.sql} ORDER BY x.server_seq LIMIT :limit
            """.trimIndent(),
        ).params(f.params + mapOf("cursor" to cursor, "limit" to limit)).query { rs, _ ->
            val id = rs.uuid("id")
            val deleted = rs.getBoolean("is_deleted")
            SyncChangeRow(
                entity, id, if (deleted) SyncOp.DELETE else SyncOp.UPSERT, rs.getLong("server_seq"), rs.getLong("version"),
                if (deleted) null else SyncIdentifierData(id, rs.uuid("animal_id"), rs.getString("type"), rs.getString("value"), rs.localDateOrNull("applied_at"), rs.getString("status")),
            )
        }.list()
    }
}

/** `CoatHistoryDto` + `animalId`. */
data class SyncCoatData(
    val id: UUID, val animalId: UUID, val coatColor: CodeLabel?, val coatPattern: String?, val hairType: String?,
    val markingsDescription: String?, val changedAt: LocalDate, val note: String?, val author: AuthorRef?, val recordedAt: Instant,
)

@Component
class CoatHistoryPullSource(private val jdbc: JdbcClient, private val scope: ScopeService, private val authors: AuthorRefs) : SyncPullSource {
    override val entity = "coat_history"
    override fun changesSince(cursor: Long, limit: Int): List<SyncChangeRow> {
        val f = scope.animalFilter("a")
        class Raw(val id: UUID, val seq: Long, val version: Long, val deleted: Boolean, val data: SyncCoatData?, val authorId: UUID?)
        val raws = jdbc.sql(
            """
            SELECT x.id, x.animal_id, x.coat_color_id, cc.code AS cc_code, cc.name AS cc_name, x.coat_pattern, x.hair_type, x.markings_description,
                   x.changed_at, x.note, x.created_by, x.created_at, x.server_seq, x.version, x.deleted_at IS NOT NULL AS is_deleted
            FROM coat_history x JOIN animal a ON a.id = x.animal_id LEFT JOIN coat_color cc ON cc.id = x.coat_color_id
            WHERE x.server_seq > :cursor AND x.server_txid < $SAFE_TXID AND ${f.sql} ORDER BY x.server_seq LIMIT :limit
            """.trimIndent(),
        ).params(f.params + mapOf("cursor" to cursor, "limit" to limit)).query { rs, _ ->
            val deleted = rs.getBoolean("is_deleted")
            val data = if (deleted) null else SyncCoatData(
                rs.uuid("id"), rs.uuid("animal_id"), rs.uuidOrNull("coat_color_id")?.let { CodeLabel(rs.getString("cc_code"), rs.getString("cc_name")) },
                rs.getString("coat_pattern"), rs.getString("hair_type"), rs.getString("markings_description"), rs.localDateOrNull("changed_at")!!,
                rs.getString("note"), null, rs.instant("created_at"),
            )
            Raw(rs.uuid("id"), rs.getLong("server_seq"), rs.getLong("version"), deleted, data, rs.uuidOrNull("created_by"))
        }.list()
        val refs = authors.byIds(raws.mapNotNull { it.authorId }, scope.isObserver())
        return raws.map { r ->
            SyncChangeRow(entity, r.id, if (r.deleted) SyncOp.DELETE else SyncOp.UPSERT, r.seq, r.version, r.data?.copy(author = r.authorId?.let { refs[it] }))
        }
    }
}

/**
 * `tutor`: VET vê os tutores de S-TUTORREC; TUTOR só o próprio; OBSERVER nunca (o framework nem chama esta fonte).
 * Tutor anonimizado ou excluído sai como tombstone (contratos §9.3 c).
 */
@Component
class TutorPullSource(private val jdbc: JdbcClient, private val scope: ScopeService, private val tutors: TutorReader) : SyncPullSource {
    override val entity = "tutor"

    override fun changesSince(cursor: Long, limit: Int): List<SyncChangeRow> {
        val user = scope.current()
        if (user.isObserver) return emptyList()
        val result = ArrayList<SyncChangeRow>()
        var last = cursor
        while (result.size < limit) {
            val batch = batch(last, limit)
            if (batch.isEmpty()) break
            for (c in batch) {
                last = c.seq
                val row = when {
                    c.deleted || c.anonymized -> SyncChangeRow(entity, c.id, SyncOp.DELETE, c.seq, c.version, null)
                    user.isTutor -> ownDto(c.id)?.let { SyncChangeRow(entity, c.id, SyncOp.UPSERT, c.seq, c.version, it) }
                    else -> tutors.find(c.id)?.let { SyncChangeRow(entity, c.id, SyncOp.UPSERT, c.seq, c.version, it) }
                }
                if (row != null) result += row
                if (result.size >= limit) break
            }
        }
        return result
    }

    private class Cand(val id: UUID, val seq: Long, val version: Long, val deleted: Boolean, val anonymized: Boolean)

    private fun batch(cursor: Long, limit: Int): List<Cand> {
        val user = scope.current()
        val where: String
        val params = LinkedHashMap<String, Any?>()
        if (user.isTutor) {
            where = "x.id = :ownTutor"
            params["ownTutor"] = user.tutorId
        } else {
            val f = scope.companyFilter("x.company_id")
            where = f.sql
            params.putAll(f.params)
        }
        params["cursor"] = cursor
        params["limit"] = limit
        return jdbc.sql(
            "SELECT x.id, x.server_seq, x.version, x.deleted_at IS NOT NULL AS is_deleted, x.anonymized_at IS NOT NULL AS anonymized FROM tutor x " +
                "WHERE x.server_seq > :cursor AND x.server_txid < $SAFE_TXID AND $where ORDER BY x.server_seq LIMIT :limit",
        ).params(params).query { rs, _ -> Cand(rs.uuid("id"), rs.getLong("server_seq"), rs.getLong("version"), rs.getBoolean("is_deleted"), rs.getBoolean("anonymized")) }.list()
    }

    /** O tutor enxerga o próprio registro mesmo sem animal no escopo. */
    private fun ownDto(id: UUID): TutorDto? {
        val f = scope.addressFilter("c.address_id")
        return jdbc.sql(
            "SELECT t.id, t.company_id, t.name, t.phone, t.email, t.version, " +
                "(SELECT count(*) FROM animal c WHERE c.tutor_id = t.id AND c.deleted_at IS NULL AND ${f.sql}) AS animal_count FROM tutor t WHERE t.id = :id AND t.deleted_at IS NULL",
        ).param("id", id).params(f.params).query { rs, _ ->
            TutorDto(rs.uuid("id"), rs.uuid("company_id"), rs.getString("name"), rs.getString("phone"), rs.getString("email"), rs.getLong("animal_count"), false, rs.getLong("version"))
        }.optional().orElse(null)
    }
}
