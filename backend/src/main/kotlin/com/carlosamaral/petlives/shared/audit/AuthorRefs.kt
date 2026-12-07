package com.carlosamaral.petlives.shared.audit

import com.carlosamaral.petlives.shared.domain.AuthorRef
import com.carlosamaral.petlives.shared.domain.Profile
import com.carlosamaral.petlives.shared.persistence.uuid
import java.util.UUID
import org.springframework.jdbc.core.simple.JdbcClient
import org.springframework.stereotype.Component

/**
 * Resolve `AuthorRef` (contratos §2.1). Para observador, usuários de perfil TUTOR saem como
 * `{id: null, name: null, profile: TUTOR}` (§2.2): o backend omite, o frontend nunca decide.
 */
@Component
class AuthorRefs(private val jdbc: JdbcClient) {

    fun byIds(ids: Collection<UUID>, redactTutors: Boolean): Map<UUID, AuthorRef> {
        if (ids.isEmpty()) return emptyMap()
        return jdbc.sql("SELECT id, name, profile FROM app_user WHERE id IN (:ids)").param("ids", ids.toSet())
            .query { rs, _ ->
                val profile = Profile.valueOf(rs.getString("profile"))
                val id = rs.uuid("id")
                id to if (redactTutors && profile == Profile.TUTOR) AuthorRef(null, null, Profile.TUTOR) else AuthorRef(id, rs.getString("name"), profile)
            }.list().toMap()
    }

    fun one(id: UUID?, redactTutors: Boolean): AuthorRef? = if (id == null) null else byIds(listOf(id), redactTutors)[id]
}
