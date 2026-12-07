package com.carlosamaral.petlives.sync.application

import com.carlosamaral.petlives.shared.domain.Profile
import com.carlosamaral.petlives.shared.integration.SyncChangeRow
import com.carlosamaral.petlives.shared.integration.SyncOp
import com.carlosamaral.petlives.shared.integration.SyncPullSource
import com.carlosamaral.petlives.shared.persistence.uuid
import com.carlosamaral.petlives.shared.security.Scope
import com.carlosamaral.petlives.shared.security.ScopeService
import com.carlosamaral.petlives.sync.domain.PullMerger
import com.carlosamaral.petlives.sync.domain.SAFE_TXID
import com.carlosamaral.petlives.sync.domain.SyncEntities
import java.time.Clock
import java.time.Instant
import java.util.TreeMap
import java.util.UUID
import org.springframework.jdbc.core.simple.JdbcClient
import org.springframework.stereotype.Component
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Isolation
import org.springframework.transaction.annotation.Transactional

/** `SyncPullResponse` (contratos §9.3). */
data class SyncPullResponse(val changes: List<SyncChangeRow>, val nextCursor: Long, val hasMore: Boolean, val serverTime: Instant, val catalogVersion: Long)

/**
 * Tombstones de saída de escopo (contratos §9.3 a e b). O pull envia `DELETE` do animal, dos seus registros e do tutor que
 * ficou sem animal no escopo, para o aparelho apagar os dados locais.
 * - (a) vínculo de endereço (ou de empresa) removido: linha de `user_address_link`/`user_company_link` com `deleted_at`;
 * - (b) animal transferido para endereço fora do escopo: o `audit_log` da transferência guarda `transferFromAddressId`
 *   (usamos isso, em vez de mandar tombstone de todo animal fora do escopo, que vazaria ids de outras empresas).
 * Todas as linhas de um mesmo evento levam o `server_seq` do evento; o [PullMerger] não as separa.
 * (c) tutor anonimizado sai na própria fonte `tutor`.
 */
@Component
class ScopeExitTombstones(private val jdbc: JdbcClient, private val scope: ScopeService) {

    /** Tabelas com `animal_id` que o aparelho guarda; só as que existem neste banco entram (módulos clínicos entram no merge). */
    private val childTables: List<String> by lazy {
        listOf("animal_identifier", "coat_history", "encounter", "measurement", "anamnesis", "vaccination", "reproductive_event", "feeding_plan", "feeding_execution")
            .filter { jdbc.sql("SELECT to_regclass(:t) IS NOT NULL").param("t", it).query(Boolean::class.java).single() }
    }

    fun since(cursor: Long): List<SyncChangeRow> {
        if (cursor <= 0) return emptyList() // primeira carga: o aparelho não tem nada a apagar
        val user = scope.current()
        val restricted = user.scope as? Scope.Restricted ?: return emptyList()
        val groups = TreeMap<Long, MutableMap<Pair<String, UUID>, SyncChangeRow>>()
        fun add(seq: Long, entity: String, id: UUID) {
            groups.getOrPut(seq) { LinkedHashMap() }.putIfAbsent(entity to id, SyncChangeRow(entity, id, SyncOp.DELETE, seq, 0, null))
        }

        fun exitAnimals(seq: Long, animalIds: List<UUID>, tutorIds: Set<UUID>) {
            if (animalIds.isEmpty()) return
            animalIds.forEach { add(seq, "animal", it) }
            childTables.forEach { table ->
                jdbc.sql("SELECT id FROM $table WHERE animal_id IN (:ids)").param("ids", animalIds).query { rs, _ -> rs.uuid("id") }.list()
                    .forEach { add(seq, table, it) }
            }
            if (!user.isTutor && tutorIds.isNotEmpty()) {
                // tutor que não tem mais nenhum animal no escopo atual
                val remaining = restricted.addressIds
                val orphans = jdbc.sql(
                    "SELECT t.id FROM tutor t WHERE t.id IN (:ids) AND NOT EXISTS (SELECT 1 FROM animal x WHERE x.tutor_id = t.id AND x.deleted_at IS NULL" +
                        (if (remaining.isEmpty()) " AND FALSE" else " AND x.address_id IN (:remaining)") + ")",
                ).param("ids", tutorIds).apply { if (remaining.isNotEmpty()) param("remaining", remaining) }.query { rs, _ -> rs.uuid("id") }.list()
                orphans.forEach { add(seq, "tutor", it) }
            }
        }

        fun exitAddress(seq: Long, addressId: UUID) {
            if (addressId in restricted.addressIds) return
            add(seq, "address", addressId)
            val sql = "SELECT id, tutor_id FROM animal WHERE address_id = :a" + if (user.isTutor) " AND tutor_id = :t" else ""
            val spec = jdbc.sql(sql).param("a", addressId).apply { if (user.isTutor) param("t", user.tutorId) }
            val rows = spec.query { rs, _ -> rs.uuid("id") to rs.getObject("tutor_id", UUID::class.java) }.list()
            exitAnimals(seq, rows.map { it.first }, rows.mapNotNull { it.second }.toSet())
        }

        // (a) vínculos de endereço removidos
        jdbc.sql(
            "SELECT l.address_id, l.server_seq FROM user_address_link l WHERE l.user_id = :u AND l.deleted_at IS NOT NULL AND l.server_seq > :c " +
                "AND l.server_txid < $SAFE_TXID ORDER BY l.server_seq",
        ).param("u", user.id).param("c", cursor).query { rs, _ -> rs.uuid("address_id") to rs.getLong("server_seq") }.list()
            .forEach { (address, seq) -> exitAddress(seq, address) }

        // (a') vínculos de empresa removidos: a interseção empresa ∩ endereço derruba todos os endereços da empresa
        jdbc.sql(
            "SELECT l.company_id, l.server_seq FROM user_company_link l WHERE l.user_id = :u AND l.deleted_at IS NOT NULL AND l.server_seq > :c " +
                "AND l.server_txid < $SAFE_TXID ORDER BY l.server_seq",
        ).param("u", user.id).param("c", cursor).query { rs, _ -> rs.uuid("company_id") to rs.getLong("server_seq") }.list()
            .filter { (company, _) -> company !in restricted.companyIds }
            .forEach { (company, seq) ->
                add(seq, "company", company)
                jdbc.sql("SELECT id FROM address WHERE company_id = :c").param("c", company).query { rs, _ -> rs.uuid("id") }.list()
                    .forEach { exitAddress(seq, it) }
            }

        // (b) transferência de animal para fora do escopo
        if (restricted.addressIds.isNotEmpty()) {
            val inScope = ScopeService.addressFilter(restricted, "a.address_id")
            val tutorClause = if (user.isTutor) " AND a.tutor_id = :ownTutor" else ""
            val rows = jdbc.sql(
                """
                SELECT a.id, a.tutor_id, a.server_seq FROM animal a
                WHERE a.server_seq > :c AND a.server_txid < $SAFE_TXID AND a.deleted_at IS NULL AND NOT (${inScope.sql})$tutorClause
                  AND EXISTS (SELECT 1 FROM audit_log l WHERE l.entity = 'animal' AND l.entity_id = a.id
                              AND l.metadata ->> 'transferFromAddressId' IN (:allowedText))
                ORDER BY a.server_seq
                """.trimIndent(),
            ).param("c", cursor).params(inScope.params).param("allowedText", restricted.addressIds.map { it.toString() })
                .apply { if (user.isTutor) param("ownTutor", user.tutorId) }
                .query { rs, _ -> Triple(rs.uuid("id"), rs.getObject("tutor_id", UUID::class.java), rs.getLong("server_seq")) }.list()
            rows.forEach { (animal, tutor, seq) -> exitAnimals(seq, listOf(animal), setOfNotNull(tutor)) }
        }
        return groups.values.flatMap { it.values }
    }
}

/**
 * Y3: pull por cursor `server_seq`. Junta todas as fontes permitidas ao perfil (§9.3), corta em `limit` sem separar grupos de
 * mesmo `server_seq` e devolve `nextCursor`/`hasMore`. Roda numa transação REPEATABLE READ somente leitura: o snapshot
 * (e portanto `pg_snapshot_xmin`, ADR-012) é o mesmo para todas as fontes, senão o cursor poderia pular linha.
 */
@Service
class SyncPullService(
    private val sources: List<SyncPullSource>,
    private val tombstones: ScopeExitTombstones,
    private val scope: ScopeService,
    private val jdbc: JdbcClient,
    private val clock: Clock,
) {
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    fun pull(cursor: Long, requestedLimit: Int?): SyncPullResponse {
        val limit = (requestedLimit ?: DEFAULT_LIMIT).coerceIn(1, MAX_LIMIT)
        val profile = scope.current().profile
        val allowed = SyncEntities.pullFor(profile)
        val lists = ArrayList<List<SyncChangeRow>>()
        sources.filter { it.entity in allowed }.forEach { lists += it.changesSince(cursor, limit + 1) }
        lists += tombstones.since(cursor).filter { it.entity in allowed }
        val merged = PullMerger.merge(lists, limit)
        val next = merged.rows.lastOrNull()?.serverSeq ?: cursor
        val catalogVersion = jdbc.sql("SELECT current_version FROM catalog_version WHERE id = 1").query(Long::class.java).single()
        return SyncPullResponse(merged.rows, next, merged.hasMore, Instant.now(clock), catalogVersion)
    }

    companion object {
        const val DEFAULT_LIMIT = 500
        const val MAX_LIMIT = 1000
    }
}
