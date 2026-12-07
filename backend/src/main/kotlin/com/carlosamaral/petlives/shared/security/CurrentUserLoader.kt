package com.carlosamaral.petlives.shared.security

import com.carlosamaral.petlives.shared.domain.AddressRef
import com.carlosamaral.petlives.shared.domain.CompanyRef
import com.carlosamaral.petlives.shared.domain.Profile
import com.carlosamaral.petlives.shared.persistence.instantOrNull
import com.carlosamaral.petlives.shared.persistence.uuid
import com.carlosamaral.petlives.shared.persistence.uuidOrNull
import java.util.UUID
import org.springframework.jdbc.core.simple.JdbcClient
import org.springframework.stereotype.Component

/** Carrega o usuário ativo com vínculos e escopo efetivo (empresas vinculadas ∩ endereços vinculados, ativos). */
@Component
class CurrentUserLoader(private val jdbc: JdbcClient) {

    /**
     * A sessão (família do refresh token) segue viva: existe ao menos um refresh token da família sem revogação. A rotação
     * revoga o token antigo mas cria o novo na mesma transação, então uma sessão que renovou continua viva; logout, reuso
     * detectado, troca de senha e anonimização revogam a família inteira.
     */
    fun isSessionActive(sessionId: UUID): Boolean =
        jdbc.sql("SELECT EXISTS (SELECT 1 FROM refresh_token WHERE family_id = :f AND revoked_at IS NULL)")
            .param("f", sessionId).query(Boolean::class.java).single()

    /** Usuário existente, não excluído e ACTIVE; senão `null`. */
    fun loadActive(userId: UUID): CurrentUser? {
        val base = jdbc.sql(
            "SELECT id, name, email, profile, tutor_id, password_changed_at FROM app_user WHERE id = :id AND deleted_at IS NULL AND status = 'ACTIVE'",
        ).param("id", userId).query { rs, _ ->
            arrayOf<Any?>(
                rs.uuid("id"), rs.getString("name"), rs.getString("email"), Profile.valueOf(rs.getString("profile")),
                rs.uuidOrNull("tutor_id"), rs.instantOrNull("password_changed_at"),
            )
        }.optional().orElse(null) ?: return null
        val profile = base[3] as Profile
        val companies: List<CompanyRef>
        val addresses: List<AddressRef>
        if (profile == Profile.ADMIN) {
            companies = emptyList()
            addresses = emptyList()
        } else {
            companies = jdbc.sql(
                """
                SELECT c.id, COALESCE(c.trade_name, c.legal_name) AS name
                FROM user_company_link l JOIN company c ON c.id = l.company_id
                WHERE l.user_id = :u AND l.deleted_at IS NULL AND c.deleted_at IS NULL AND c.status = 'ACTIVE'
                ORDER BY lower(COALESCE(c.trade_name, c.legal_name)), c.id
                """.trimIndent(),
            ).param("u", userId).query { rs, _ -> CompanyRef(rs.uuid("id"), rs.getString("name")) }.list()
            addresses = jdbc.sql(
                """
                SELECT a.id, a.name, a.company_id
                FROM user_address_link l
                JOIN address a ON a.id = l.address_id
                JOIN company c ON c.id = a.company_id
                JOIN user_company_link cl ON cl.company_id = a.company_id AND cl.user_id = l.user_id AND cl.deleted_at IS NULL
                WHERE l.user_id = :u AND l.deleted_at IS NULL
                  AND a.deleted_at IS NULL AND a.status = 'ACTIVE' AND c.deleted_at IS NULL AND c.status = 'ACTIVE'
                ORDER BY lower(a.name), a.id
                """.trimIndent(),
            ).param("u", userId).query { rs, _ -> AddressRef(rs.uuid("id"), rs.getString("name"), rs.uuid("company_id")) }.list()
        }
        @Suppress("UNCHECKED_CAST")
        return CurrentUser(
            id = base[0] as UUID, name = base[1] as String, email = base[2] as String, profile = profile,
            tutorId = base[4] as UUID?, companies = companies, addresses = addresses,
            passwordChangedAt = base[5] as java.time.Instant?,
        )
    }
}
