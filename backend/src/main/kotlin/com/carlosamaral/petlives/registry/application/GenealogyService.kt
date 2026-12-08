package com.carlosamaral.petlives.registry.application

import com.carlosamaral.petlives.registry.adapter.persistence.AnimalReader
import com.carlosamaral.petlives.registry.adapter.persistence.AnimalRow
import com.carlosamaral.petlives.shared.domain.Problems
import com.carlosamaral.petlives.shared.security.ScopeService
import java.util.UUID
import org.springframework.jdbc.core.simple.JdbcClient
import org.springframework.stereotype.Service

/** N10: árvore genealógica até 3 gerações; ascendentes fora do escopo mostram só nome e espécie. */
@Service
class GenealogyService(private val reader: AnimalReader, private val scope: ScopeService, private val jdbc: JdbcClient) {

    fun tree(id: UUID, depth: Int?): GenealogyResponse {
        val levels = depth ?: 3
        if (levels !in 1..3) throw Problems.validation("depth", "OUT_OF_RANGE", "A profundidade deve estar entre 1 e 3.")
        scope.requireAnimal(id)

        val rows = HashMap<UUID, AnimalRow>()
        var frontier = setOf(id)
        repeat(levels + 1) {
            val fresh = reader.findUnscoped(frontier - rows.keys)
            fresh.forEach { rows[it.id] = it }
            frontier = fresh.flatMap { listOfNotNull(it.motherId, it.fatherId) }.toSet()
        }
        val visible = visibleIds(rows.keys)

        fun node(row: AnimalRow, generation: Int): GenealogyNodeDto {
            if (row.id !in visible) {
                return GenealogyNodeDto(GenealogyAnimalDto(row.id, row.name, row.speciesCode, row.speciesName, null, null, null), null, false, null, null)
            }
            fun parent(parentId: UUID?, externalName: String?, registry: String?): GenealogyNodeDto? {
                if (generation >= levels) return null
                if (parentId != null) return rows[parentId]?.let { node(it, generation + 1) }
                if (externalName != null) return GenealogyNodeDto(null, ExternalParentDto(externalName, registry), false, null, null)
                return null
            }
            return GenealogyNodeDto(
                GenealogyAnimalDto(row.id, row.name, row.speciesCode, row.speciesName, row.sex, row.birthDate, row.breedName), null, true,
                parent(row.motherId, row.motherExternalName, row.motherExternalRegistry),
                parent(row.fatherId, row.fatherExternalName, row.fatherExternalRegistry),
            )
        }
        val root = node(rows.getValue(id), 0)
        return GenealogyResponse(root, levels, reader.offspring(id))
    }

    private fun visibleIds(ids: Collection<UUID>): Set<UUID> {
        if (ids.isEmpty()) return emptySet()
        val filter = scope.animalFilter("a")
        return jdbc.sql("SELECT a.id FROM animal a WHERE a.id IN (:ids) AND a.deleted_at IS NULL AND ${filter.sql}")
            .param("ids", ids.toSet()).params(filter.params)
            .query { rs, _ -> rs.getObject("id", UUID::class.java) }.set()
    }
}
