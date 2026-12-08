package com.carlosamaral.petlives.registry.adapter.persistence

import com.carlosamaral.petlives.registry.domain.ParentInfo
import com.carlosamaral.petlives.shared.persistence.localDateOrNull
import com.carlosamaral.petlives.shared.persistence.uuid
import com.carlosamaral.petlives.shared.security.ScopeService
import java.util.UUID
import org.springframework.jdbc.core.simple.JdbcClient
import org.springframework.stereotype.Component

/** Consultas de apoio às regras de escrita de animal, tutor e identificações. */
@Component
class RegistryQueries(private val jdbc: JdbcClient, private val scope: ScopeService) {

    data class TutorInfo(val id: UUID, val companyId: UUID, val anonymized: Boolean)
    data class AddressInfo(val id: UUID, val companyId: UUID)

    fun breedSpecies(breedId: UUID): UUID? =
        jdbc.sql("SELECT species_id FROM breed WHERE id = :id AND active").param("id", breedId).query { rs, _ -> rs.uuid("species_id") }.optional().orElse(null)

    fun coatColorSpecies(id: UUID): UUID? =
        jdbc.sql("SELECT species_id FROM coat_color WHERE id = :id AND active").param("id", id).query { rs, _ -> rs.uuid("species_id") }.optional().orElse(null)

    fun speciesExists(id: UUID): Boolean =
        jdbc.sql("SELECT EXISTS (SELECT 1 FROM species WHERE id = :id AND active)").param("id", id).query(Boolean::class.java).single()

    fun tutor(id: UUID): TutorInfo? =
        jdbc.sql("SELECT id, company_id, anonymized_at IS NOT NULL AS anon FROM tutor WHERE id = :id AND deleted_at IS NULL").param("id", id)
            .query { rs, _ -> TutorInfo(rs.uuid("id"), rs.uuid("company_id"), rs.getBoolean("anon")) }.optional().orElse(null)

    fun address(id: UUID): AddressInfo? =
        jdbc.sql("SELECT id, company_id FROM address WHERE id = :id AND deleted_at IS NULL").param("id", id)
            .query { rs, _ -> AddressInfo(rs.uuid("id"), rs.uuid("company_id")) }.optional().orElse(null)

    /** Ascendente candidato: precisa estar num endereço do escopo (S-ADDR); fora dele, tratado como inexistente. */
    fun parent(id: UUID): ParentInfo? {
        val filter = scope.addressFilter("a.address_id")
        return jdbc.sql("SELECT a.id, a.sex, a.species_id, a.birth_date FROM animal a WHERE a.id = :id AND a.deleted_at IS NULL AND ${filter.sql}")
            .param("id", id).params(filter.params).query { rs, _ ->
                ParentInfo(rs.uuid("id"), rs.getString("sex"), rs.uuid("species_id"), rs.localDateOrNull("birth_date"))
            }.optional().orElse(null)
    }

    /** O próprio animal e todos os seus ascendentes (profundidade máxima 10), incluindo excluídos, para evitar ciclos. */
    fun ancestorsInclusive(id: UUID): Set<UUID> =
        jdbc.sql(
            """
            WITH RECURSIVE anc(id, depth) AS (
                SELECT CAST(:id AS uuid), 0
                UNION
                SELECT x.pid, anc.depth + 1
                FROM anc JOIN animal a ON a.id = anc.id
                CROSS JOIN LATERAL (VALUES (a.mother_id), (a.father_id)) AS x(pid)
                WHERE x.pid IS NOT NULL AND anc.depth < 10
            )
            SELECT id FROM anc
            """.trimIndent(),
        ).param("id", id).query { rs, _ -> rs.uuid("id") }.set()

    fun identifierTaken(type: String, value: String, exceptId: UUID? = null): Boolean =
        jdbc.sql(
            "SELECT EXISTS (SELECT 1 FROM animal_identifier WHERE type = :t AND value = :v AND deleted_at IS NULL AND (CAST(:x AS uuid) IS NULL OR id <> CAST(:x AS uuid)))",
        ).param("t", type).param("v", value).param("x", exceptId?.toString()).query(Boolean::class.java).single()
}
