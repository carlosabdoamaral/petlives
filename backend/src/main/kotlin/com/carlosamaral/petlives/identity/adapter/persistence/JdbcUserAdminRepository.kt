package com.carlosamaral.petlives.identity.adapter.persistence

import com.carlosamaral.petlives.identity.application.NewUser
import com.carlosamaral.petlives.identity.application.UserAdminRepository
import com.carlosamaral.petlives.identity.application.UserDto
import com.carlosamaral.petlives.identity.application.UserFilter
import com.carlosamaral.petlives.identity.application.UserPatch
import com.carlosamaral.petlives.shared.domain.AddressRef
import com.carlosamaral.petlives.shared.domain.CompanyRef
import com.carlosamaral.petlives.shared.domain.Page
import com.carlosamaral.petlives.shared.domain.PageRequest
import com.carlosamaral.petlives.shared.domain.Profile
import com.carlosamaral.petlives.shared.domain.SourceDevice
import com.carlosamaral.petlives.shared.domain.Uuid7
import com.carlosamaral.petlives.shared.persistence.KeysetPaginator
import com.carlosamaral.petlives.shared.persistence.SortSpec
import com.carlosamaral.petlives.shared.persistence.escapeLike
import com.carlosamaral.petlives.shared.persistence.instantOrNull
import com.carlosamaral.petlives.shared.persistence.sql
import com.carlosamaral.petlives.shared.persistence.uuid
import com.carlosamaral.petlives.shared.persistence.uuidOrNull
import java.time.Instant
import java.util.UUID
import org.springframework.jdbc.core.simple.JdbcClient
import org.springframework.stereotype.Repository

@Repository
class JdbcUserAdminRepository(private val jdbc: JdbcClient, private val paginator: KeysetPaginator) : UserAdminRepository {

    private val sorts = listOf(
        SortSpec("name", "lower(a.name)"),
        SortSpec("-createdAt", "a.created_at", desc = true, sqlType = "timestamptz"),
    )

    private class Row(
        val id: UUID, val name: String, val email: String, val profile: Profile, val status: String, val tutorId: UUID?,
        val lockedUntil: Instant?, val lastLoginAt: Instant?, val version: Long,
    )

    private fun row(rs: java.sql.ResultSet) = Row(
        rs.uuid("id"), rs.getString("name"), rs.getString("email"), Profile.valueOf(rs.getString("profile")), rs.getString("status"),
        rs.uuidOrNull("tutor_id"), rs.instantOrNull("locked_until"), rs.instantOrNull("last_login_at"), rs.getLong("version"),
    )

    private val columns = "a.id, a.name, a.email, a.profile, a.status, a.tutor_id, a.locked_until, a.last_login_at, a.version"

    override fun page(filter: UserFilter, request: PageRequest): Page<UserDto> {
        val where = StringBuilder("WHERE a.deleted_at IS NULL")
        val params = LinkedHashMap<String, Any?>()
        filter.q?.takeIf { it.isNotBlank() }?.let {
            where.append(" AND (lower(a.name) LIKE :q ESCAPE '\\' OR lower(a.email) LIKE :q ESCAPE '\\')")
            params["q"] = "%" + escapeLike(it.trim().lowercase()) + "%"
        }
        filter.profile?.let { where.append(" AND a.profile = :profile"); params["profile"] = it.name }
        filter.status?.let { where.append(" AND a.status = :status"); params["status"] = it }
        filter.companyId?.let {
            where.append(" AND EXISTS (SELECT 1 FROM user_company_link l WHERE l.user_id = a.id AND l.deleted_at IS NULL AND l.company_id = :companyId)")
            params["companyId"] = it
        }
        val rows = paginator.page(columns, "FROM app_user a $where", params, sorts, request) { rs, _ -> row(rs) }
        val links = linksOf(rows.items.map { it.id })
        return rows.map { toDto(it, links) }
    }

    override fun find(id: UUID): UserDto? {
        val row = jdbc.sql("SELECT $columns FROM app_user a WHERE a.id = :id AND a.deleted_at IS NULL").param("id", id)
            .query { rs, _ -> row(rs) }.optional().orElse(null) ?: return null
        return toDto(row, linksOf(listOf(id)))
    }

    private class Links(val companies: Map<UUID, List<CompanyRef>>, val addresses: Map<UUID, List<AddressRef>>)

    private fun linksOf(userIds: List<UUID>): Links {
        if (userIds.isEmpty()) return Links(emptyMap(), emptyMap())
        val companies = jdbc.sql(
            """
            SELECT l.user_id, c.id, COALESCE(c.trade_name, c.legal_name) AS name
            FROM user_company_link l JOIN company c ON c.id = l.company_id
            WHERE l.user_id IN (:ids) AND l.deleted_at IS NULL ORDER BY lower(COALESCE(c.trade_name, c.legal_name)), c.id
            """.trimIndent(),
        ).param("ids", userIds).query { rs, _ -> rs.uuid("user_id") to CompanyRef(rs.uuid("id"), rs.getString("name")) }.list()
            .groupBy({ it.first }, { it.second })
        val addresses = jdbc.sql(
            """
            SELECT l.user_id, a.id, a.name, a.company_id
            FROM user_address_link l JOIN address a ON a.id = l.address_id
            WHERE l.user_id IN (:ids) AND l.deleted_at IS NULL ORDER BY lower(a.name), a.id
            """.trimIndent(),
        ).param("ids", userIds).query { rs, _ -> rs.uuid("user_id") to AddressRef(rs.uuid("id"), rs.getString("name"), rs.uuid("company_id")) }.list()
            .groupBy({ it.first }, { it.second })
        return Links(companies, addresses)
    }

    private fun toDto(r: Row, links: Links) = UserDto(
        r.id, r.name, r.email, r.profile, r.status, r.tutorId, links.companies[r.id] ?: emptyList(), links.addresses[r.id] ?: emptyList(),
        r.lockedUntil, r.lastLoginAt, r.version,
    )

    override fun emailTaken(email: String, exceptId: UUID?): Boolean =
        jdbc.sql("SELECT EXISTS (SELECT 1 FROM app_user WHERE lower(email) = lower(:e) AND (CAST(:x AS uuid) IS NULL OR id <> CAST(:x AS uuid)))")
            .param("e", email).param("x", exceptId?.toString()).query(Boolean::class.java).single()

    override fun idTaken(id: UUID): Boolean =
        jdbc.sql("SELECT EXISTS (SELECT 1 FROM app_user WHERE id = :id)").param("id", id).query(Boolean::class.java).single()

    override fun insert(user: NewUser) {
        jdbc.sql(
            """
            INSERT INTO app_user (id, created_by, updated_by, source_device, email, name, password_hash, profile, status, tutor_id)
            VALUES (:id, :by, :by, :device, :email, :name, :hash, :profile, 'ACTIVE', :tutor)
            """.trimIndent(),
        ).param("id", user.id).param("by", user.createdBy).param("device", user.device.name).param("email", user.email)
            .param("name", user.name).param("hash", user.passwordHash).param("profile", user.profile.name).param("tutor", user.tutorId).update()
    }

    override fun update(id: UUID, patch: UserPatch, by: UUID?, device: SourceDevice) {
        val sets = arrayListOf("updated_by = :by", "source_device = :device")
        val params = LinkedHashMap<String, Any?>()
        params["by"] = by; params["device"] = device.name; params["id"] = id
        patch.name?.let { sets += "name = :name"; params["name"] = it }
        patch.email?.let { sets += "email = :email"; params["email"] = it }
        patch.status?.let { sets += "status = :status"; params["status"] = it }
        if (patch.tutorIdPresent) { sets += "tutor_id = :tutor"; params["tutor"] = patch.tutorId }
        jdbc.sql("UPDATE app_user SET ${sets.joinToString(", ")} WHERE id = :id").params(params).update()
    }

    override fun softDelete(id: UUID, by: UUID?, device: SourceDevice) {
        jdbc.sql("UPDATE app_user SET deleted_at = now(), status = 'INACTIVE', updated_by = :by, source_device = :device WHERE id = :id")
            .param("by", by).param("device", device.name).param("id", id).update()
    }

    override fun existingCompanies(ids: Collection<UUID>): Set<UUID> =
        if (ids.isEmpty()) emptySet()
        else jdbc.sql("SELECT id FROM company WHERE id IN (:ids) AND deleted_at IS NULL").param("ids", ids.toSet()).query { rs, _ -> rs.uuid("id") }.set()

    override fun addressCompanies(ids: Collection<UUID>): Map<UUID, UUID> =
        if (ids.isEmpty()) emptyMap()
        else jdbc.sql("SELECT id, company_id FROM address WHERE id IN (:ids) AND deleted_at IS NULL").param("ids", ids.toSet())
            .query { rs, _ -> rs.uuid("id") to rs.uuid("company_id") }.list().toMap()

    override fun tutorCompany(tutorId: UUID): UUID? =
        jdbc.sql("SELECT company_id FROM tutor WHERE id = :id AND deleted_at IS NULL").param("id", tutorId).query { rs, _ -> rs.uuid("company_id") }.optional().orElse(null)

    override fun tutorLinkedToOtherUser(tutorId: UUID, exceptUserId: UUID?): Boolean =
        jdbc.sql("SELECT EXISTS (SELECT 1 FROM app_user WHERE tutor_id = :t AND (CAST(:x AS uuid) IS NULL OR id <> CAST(:x AS uuid)))")
            .param("t", tutorId).param("x", exceptUserId?.toString()).query(Boolean::class.java).single()

    override fun linkedCompanyIds(userId: UUID): Set<UUID> =
        jdbc.sql("SELECT company_id FROM user_company_link WHERE user_id = :u AND deleted_at IS NULL").param("u", userId).query { rs, _ -> rs.uuid("company_id") }.set()

    override fun replaceLinks(userId: UUID, companyIds: Set<UUID>, addressIds: Set<UUID>, by: UUID?, device: SourceDevice) {
        // Vínculos removidos viram tombstone (deleted_at); os que continuam não são tocados.
        jdbc.sql(
            "UPDATE user_company_link SET deleted_at = now(), updated_by = :by, source_device = :d WHERE user_id = :u AND deleted_at IS NULL" +
                if (companyIds.isEmpty()) "" else " AND company_id NOT IN (:keep)",
        ).param("by", by).param("d", device.name).param("u", userId).apply { if (companyIds.isNotEmpty()) param("keep", companyIds) }.update()
        jdbc.sql(
            "UPDATE user_address_link SET deleted_at = now(), updated_by = :by, source_device = :d WHERE user_id = :u AND deleted_at IS NULL" +
                if (addressIds.isEmpty()) "" else " AND address_id NOT IN (:keep)",
        ).param("by", by).param("d", device.name).param("u", userId).apply { if (addressIds.isNotEmpty()) param("keep", addressIds) }.update()
        val currentCompanies = linkedCompanyIds(userId)
        companyIds.filter { it !in currentCompanies }.forEach {
            jdbc.sql("INSERT INTO user_company_link (id, created_by, updated_by, source_device, user_id, company_id) VALUES (:id, :by, :by, :d, :u, :c)")
                .param("id", Uuid7.generate()).param("by", by).param("d", device.name).param("u", userId).param("c", it).update()
        }
        val currentAddresses = jdbc.sql("SELECT address_id FROM user_address_link WHERE user_id = :u AND deleted_at IS NULL").param("u", userId).query { rs, _ -> rs.uuid("address_id") }.set()
        addressIds.filter { it !in currentAddresses }.forEach {
            jdbc.sql("INSERT INTO user_address_link (id, created_by, updated_by, source_device, user_id, address_id) VALUES (:id, :by, :by, :d, :u, :a)")
                .param("id", Uuid7.generate()).param("by", by).param("d", device.name).param("u", userId).param("a", it).update()
        }
    }

    override fun revokeTokens(userId: UUID, now: Instant) {
        jdbc.sql("UPDATE refresh_token SET revoked_at = :now WHERE user_id = :u AND revoked_at IS NULL").param("now", now.sql()).param("u", userId).update()
    }
}
