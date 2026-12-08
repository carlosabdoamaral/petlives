package com.carlosamaral.petlives.identity.application

import com.carlosamaral.petlives.shared.domain.AddressRef
import com.carlosamaral.petlives.shared.domain.CompanyRef
import com.carlosamaral.petlives.shared.domain.Page
import com.carlosamaral.petlives.shared.domain.PageRequest
import com.carlosamaral.petlives.shared.domain.Profile
import com.carlosamaral.petlives.shared.domain.SourceDevice
import java.time.Instant
import java.util.UUID

/** `UserDto` (contratos §5.1). */
data class UserDto(
    val id: UUID,
    val name: String,
    val email: String,
    val profile: Profile,
    val status: String,
    val tutorId: UUID?,
    val companies: List<CompanyRef>,
    val addresses: List<AddressRef>,
    val lockedUntil: Instant?,
    val lastLoginAt: Instant?,
    val version: Long,
)

data class UserFilter(val q: String?, val profile: Profile?, val status: String?, val companyId: UUID?)

data class NewUser(
    val id: UUID, val name: String, val email: String, val passwordHash: String,
    val profile: Profile, val tutorId: UUID?, val createdBy: UUID?, val device: SourceDevice,
)

data class UserPatch(val name: String?, val email: String?, val status: String?, val tutorId: UUID?, val tutorIdPresent: Boolean)

/** Porta de persistência da administração de usuários e vínculos (implementada em adapter/persistence). */
interface UserAdminRepository {
    fun page(filter: UserFilter, request: PageRequest): Page<UserDto>
    fun find(id: UUID): UserDto?
    fun emailTaken(email: String, exceptId: UUID? = null): Boolean
    fun idTaken(id: UUID): Boolean
    fun insert(user: NewUser)
    fun update(id: UUID, patch: UserPatch, by: UUID?, device: SourceDevice)
    fun softDelete(id: UUID, by: UUID?, device: SourceDevice)

    /** Empresas existentes e não excluídas entre [ids]. */
    fun existingCompanies(ids: Collection<UUID>): Set<UUID>

    /** Empresa de cada endereço existente e não excluído (endereço inexistente fica fora do mapa). */
    fun addressCompanies(ids: Collection<UUID>): Map<UUID, UUID>

    /** Empresa do tutor (não excluído) ou `null`. */
    fun tutorCompany(tutorId: UUID): UUID?
    fun tutorLinkedToOtherUser(tutorId: UUID, exceptUserId: UUID?): Boolean

    fun linkedCompanyIds(userId: UUID): Set<UUID>
    fun replaceLinks(userId: UUID, companyIds: Set<UUID>, addressIds: Set<UUID>, by: UUID?, device: SourceDevice)
    fun revokeTokens(userId: UUID, now: Instant)
}
