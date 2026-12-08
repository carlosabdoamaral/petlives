package com.carlosamaral.petlives.clinical.adapter.persistence

import com.carlosamaral.petlives.clinical.application.ClinicalMapper
import com.carlosamaral.petlives.shared.integration.SyncChangeRow
import com.carlosamaral.petlives.shared.integration.SyncOp
import com.carlosamaral.petlives.shared.integration.SyncPullSource
import com.carlosamaral.petlives.shared.persistence.uuid
import com.carlosamaral.petlives.shared.security.ScopeService
import java.util.UUID
import org.springframework.jdbc.core.simple.JdbcClient
import org.springframework.stereotype.Component

/**
 * Base das fontes de pull clínicas (Y3, ADR-012): só linhas com `server_txid < pg_snapshot_xmin(pg_current_snapshot())`,
 * no escopo do usuário (S-TUTOR: endereço atual do animal ∩ tutor do TUTOR). O DTO é o mesmo da web, na variante do perfil.
 */
abstract class ClinicalPullSource(private val jdbc: JdbcClient, private val scope: ScopeService, private val table: String) : SyncPullSource {

    private data class Head(val id: UUID, val seq: Long, val version: Long)

    protected abstract fun dtos(ids: List<UUID>): Map<UUID, Any>

    override fun changesSince(cursor: Long, limit: Int): List<SyncChangeRow> {
        val f = scope.animalFilter("a")
        val heads = jdbc.sql(
            """
            SELECT t.id, t.server_seq, t.version FROM $table t JOIN animal a ON a.id = t.animal_id
            WHERE t.server_seq > :cursor AND t.server_txid < pg_snapshot_xmin(pg_current_snapshot()) AND a.deleted_at IS NULL AND ${f.sql}
            ORDER BY t.server_seq LIMIT :limit
            """.trimIndent(),
        ).param("cursor", cursor).param("limit", limit).params(f.params).query { rs, _ -> Head(rs.uuid("id"), rs.getLong("server_seq"), rs.getLong("version")) }.list()
        val data = dtos(heads.map { it.id })
        return heads.mapNotNull { h -> data[h.id]?.let { SyncChangeRow(entity, h.id, SyncOp.UPSERT, h.seq, h.version, it) } }
    }
}

/** `encounter`: DTO enxuto (sem aferições, anamnese, alertas e referências, que chegam como entidades próprias). */
@Component
class EncounterPullSource(jdbc: JdbcClient, scope: ScopeService, private val repo: ClinicalRepository, private val mapper: ClinicalMapper) :
    ClinicalPullSource(jdbc, scope, "encounter") {
    override val entity: String = "encounter"
    override fun dtos(ids: List<UUID>): Map<UUID, Any> = mapper.encountersLight(repo.encountersByIds(ids)).associateBy { it.id }
}

@Component
class MeasurementPullSource(jdbc: JdbcClient, scope: ScopeService, private val repo: ClinicalRepository, private val mapper: ClinicalMapper) :
    ClinicalPullSource(jdbc, scope, "measurement") {
    override val entity: String = "measurement"
    override fun dtos(ids: List<UUID>): Map<UUID, Any> = mapper.measurements(repo.measurementsByIds(ids)).associateBy { it.id }
}

@Component
class AnamnesisPullSource(jdbc: JdbcClient, scope: ScopeService, private val repo: ClinicalRepository, private val mapper: ClinicalMapper) :
    ClinicalPullSource(jdbc, scope, "anamnesis") {
    override val entity: String = "anamnesis"
    override fun dtos(ids: List<UUID>): Map<UUID, Any> = mapper.anamneses(repo.anamnesesByIds(ids)).associateBy { it.id }
}
