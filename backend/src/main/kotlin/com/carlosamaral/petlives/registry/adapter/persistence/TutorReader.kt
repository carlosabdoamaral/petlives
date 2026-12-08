package com.carlosamaral.petlives.registry.adapter.persistence

import com.carlosamaral.petlives.registry.application.TutorDto
import com.carlosamaral.petlives.shared.domain.Page
import com.carlosamaral.petlives.shared.domain.PageRequest
import com.carlosamaral.petlives.shared.persistence.KeysetPaginator
import com.carlosamaral.petlives.shared.persistence.SortSpec
import com.carlosamaral.petlives.shared.persistence.escapeLike
import com.carlosamaral.petlives.shared.persistence.uuid
import com.carlosamaral.petlives.shared.security.Scope
import com.carlosamaral.petlives.shared.security.ScopeService
import java.util.UUID
import org.springframework.jdbc.core.simple.JdbcClient
import org.springframework.stereotype.Component

/** Consultas de tutor com a visibilidade S-TUTORREC (contratos §1.4). */
@Component
class TutorReader(private val jdbc: JdbcClient, private val paginator: KeysetPaginator, private val scope: ScopeService) {

    private val sorts = listOf(
        SortSpec("name", "lower(t.name)"),
        SortSpec("-createdAt", "t.created_at", desc = true, sqlType = "timestamptz"),
    )

    /**
     * S-TUTORREC: visível se há animal ativo do tutor num endereço permitido; tutor sem nenhum animal é visível
     * às empresas vinculadas. ADMIN vê todos.
     */
    private fun visibility(): Pair<String, Map<String, Any?>> {
        if (scope.scope() is Scope.Global) return "TRUE" to emptyMap()
        val byAddress = scope.addressFilter("x.address_id")
        val byCompany = scope.companyFilter("t.company_id")
        val sql = "((EXISTS (SELECT 1 FROM animal x WHERE x.tutor_id = t.id AND x.deleted_at IS NULL AND x.status = 'ACTIVE' AND ${byAddress.sql})) " +
            "OR (NOT EXISTS (SELECT 1 FROM animal y WHERE y.tutor_id = t.id AND y.deleted_at IS NULL) AND ${byCompany.sql}))"
        return sql to (byAddress.params + byCompany.params)
    }

    private fun countExpr(): Pair<String, Map<String, Any?>> {
        val byAddress = scope.addressFilter("c.address_id")
        return "(SELECT count(*) FROM animal c WHERE c.tutor_id = t.id AND c.deleted_at IS NULL AND ${byAddress.sql})" to byAddress.params
    }

    private val columns = "t.id, t.company_id, t.name, t.phone, t.email, t.version, t.anonymized_at IS NOT NULL AS anonymized"

    private fun map(rs: java.sql.ResultSet) = TutorDto(
        rs.uuid("id"), rs.uuid("company_id"), rs.getString("name"), rs.getString("phone"), rs.getString("email"),
        rs.getLong("animal_count"), rs.getBoolean("anonymized"), rs.getLong("version"),
    )

    fun page(q: String?, companyId: UUID?, request: PageRequest): Page<TutorDto> {
        val (vis, visParams) = visibility()
        val (count, countParams) = countExpr()
        val where = StringBuilder("WHERE t.deleted_at IS NULL AND $vis")
        val params = LinkedHashMap<String, Any?>(visParams + countParams)
        companyId?.let { where.append(" AND t.company_id = :companyId"); params["companyId"] = it }
        q?.takeIf { it.isNotBlank() }?.let {
            where.append(" AND (lower(t.name) LIKE :q ESCAPE '\\' OR lower(COALESCE(t.email, '')) LIKE :q ESCAPE '\\' OR COALESCE(t.phone, '') LIKE :q ESCAPE '\\')")
            params["q"] = "%" + escapeLike(it.trim().lowercase()) + "%"
        }
        return paginator.page("$columns, $count AS animal_count", "FROM tutor t $where", params, sorts, request, idExpr = "t.id") { rs, _ -> map(rs) }
    }

    /** `null` quando o tutor não existe ou está fora do S-TUTORREC (o chamador responde 404). */
    fun find(id: UUID): TutorDto? {
        val (vis, visParams) = visibility()
        val (count, countParams) = countExpr()
        return jdbc.sql("SELECT $columns, $count AS animal_count FROM tutor t WHERE t.id = :id AND t.deleted_at IS NULL AND $vis")
            .param("id", id).params(visParams + countParams).query { rs, _ -> map(rs) }.optional().orElse(null)
    }

    fun isAnonymized(id: UUID): Boolean =
        jdbc.sql("SELECT anonymized_at IS NOT NULL FROM tutor WHERE id = :id").param("id", id).query(Boolean::class.java).optional().orElse(false)

    fun hasAnimals(id: UUID): Boolean =
        jdbc.sql("SELECT EXISTS (SELECT 1 FROM animal WHERE tutor_id = :id AND deleted_at IS NULL)").param("id", id).query(Boolean::class.java).single()
}
