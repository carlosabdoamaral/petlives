package com.carlosamaral.petlives.shared.security

import com.carlosamaral.petlives.shared.domain.Problems
import com.carlosamaral.petlives.shared.domain.Profile
import com.carlosamaral.petlives.shared.persistence.localDateOrNull
import com.carlosamaral.petlives.shared.persistence.uuid
import com.carlosamaral.petlives.shared.persistence.uuidOrNull
import java.time.LocalDate
import java.util.UUID
import org.springframework.jdbc.core.simple.JdbcClient
import org.springframework.security.core.context.SecurityContextHolder
import org.springframework.stereotype.Component

/** Dados mínimos de um animal visível ao usuário (resultado de [ScopeService.requireAnimal]). */
data class AnimalAccess(
    val id: UUID,
    val addressId: UUID,
    val tutorId: UUID?,
    val speciesId: UUID,
    val sex: String,
    val birthDate: LocalDate?,
)

/**
 * Escopo de dados (regra de ouro 1, skill petlives-domain): `escopo = empresas do vínculo ∩ endereços do vínculo`;
 * ADMIN é global; TUTOR também filtra por `animal.tutor_id`. Violação de escopo responde 404 (nunca 403 com detalhe).
 *
 * Todo módulo deve filtrar suas consultas com [addressFilter]/[animalFilter] e validar escritas com [requireAddress]/[requireAnimal].
 * O escopo é calculado uma vez por requisição (no filtro JWT) e fica em [CurrentUser.scope].
 */
@Component
class ScopeService(private val jdbc: JdbcClient) {

    /** Usuário da requisição; 401 se não autenticado. */
    fun current(): CurrentUser =
        (SecurityContextHolder.getContext().authentication as? PetlivesAuthentication)?.principal
            ?: throw com.carlosamaral.petlives.shared.domain.ProblemException(com.carlosamaral.petlives.shared.domain.ProblemType.UNAUTHORIZED, "Sessão ausente ou inválida.")

    fun currentOrNull(): CurrentUser? = (SecurityContextHolder.getContext().authentication as? PetlivesAuthentication)?.principal

    fun scope(): Scope = current().scope
    fun isAdmin() = current().isAdmin
    fun isVet() = current().isVet
    fun isTutor() = current().isTutor

    /** Observador: nunca recebe dado pessoal de tutor (regra de ouro 2) nem autores TUTOR identificados. */
    fun isObserver() = current().profile == Profile.OBSERVER

    // ------------------------------------------------------------ endereços e empresas

    fun canSeeAddress(addressId: UUID): Boolean = when (val s = scope()) {
        Scope.Global -> jdbc.sql("SELECT EXISTS (SELECT 1 FROM address WHERE id = :id AND deleted_at IS NULL)").param("id", addressId).query(Boolean::class.java).single()
        is Scope.Restricted -> addressId in s.addressIds
    }

    /** Endereço de destino de uma escrita (S-WRITE): 404 se fora do escopo ou inexistente. */
    fun requireAddress(addressId: UUID): UUID {
        if (!canSeeAddress(addressId)) throw Problems.notFound("Endereço não encontrado.")
        return addressId
    }

    fun canSeeCompany(companyId: UUID): Boolean = when (val s = scope()) {
        Scope.Global -> jdbc.sql("SELECT EXISTS (SELECT 1 FROM company WHERE id = :id AND deleted_at IS NULL)").param("id", companyId).query(Boolean::class.java).single()
        is Scope.Restricted -> companyId in s.companyIds
    }

    /** S-COMPANY: 404 se a empresa não é do escopo. */
    fun requireCompany(companyId: UUID): UUID {
        if (!canSeeCompany(companyId)) throw Problems.notFound("Empresa não encontrada.")
        return companyId
    }

    /**
     * Endereços permitidos. Para ADMIN lista todos os endereços não excluídos (pode ser grande: prefira [addressFilter]).
     * Para os demais, a interseção empresa ∩ endereço dos vínculos.
     */
    fun allowedAddressIds(): Set<UUID> = when (val s = scope()) {
        Scope.Global -> jdbc.sql("SELECT id FROM address WHERE deleted_at IS NULL").query { rs, _ -> rs.uuid("id") }.set()
        is Scope.Restricted -> s.addressIds
    }

    // ------------------------------------------------------------ filtros SQL

    /** `coluna IN (:param)` | `TRUE` (global) | `FALSE` (escopo vazio). */
    fun addressFilter(column: String, param: String = "scopeAddressIds"): SqlFilter = addressFilter(scope(), column, param)

    /** Escopo de animais: filtro por endereço (+ `tutor_id` do usuário para o perfil TUTOR). `alias` é o alias da tabela `animal`. */
    fun animalFilter(alias: String = "a", param: String = "scopeAddressIds"): SqlFilter = animalFilter(scope(), alias, param)

    /** `coluna IN (:param)` para empresas vinculadas (S-COMPANY). */
    fun companyFilter(column: String, param: String = "scopeCompanyIds"): SqlFilter = when (val s = scope()) {
        Scope.Global -> SqlFilter("TRUE")
        is Scope.Restricted -> if (s.companyIds.isEmpty()) SqlFilter("FALSE") else SqlFilter("$column IN (:$param)", mapOf(param to s.companyIds))
    }

    // ------------------------------------------------------------ recursos

    /** Animal visível (S-TUTOR) ou 404. Exclui animais com `deleted_at`. */
    fun requireAnimal(animalId: UUID): AnimalAccess {
        val filter = animalFilter("a")
        return jdbc.sql(
            "SELECT a.id, a.address_id, a.tutor_id, a.species_id, a.sex, a.birth_date FROM animal a WHERE a.id = :animalId AND a.deleted_at IS NULL AND ${filter.sql}",
        ).param("animalId", animalId).params(filter.params).query { rs, _ ->
            AnimalAccess(rs.uuid("id"), rs.uuid("address_id"), rs.uuidOrNull("tutor_id"), rs.uuid("species_id"), rs.getString("sex"), rs.localDateOrNull("birth_date"))
        }.optional().orElseThrow { Problems.notFound("Animal não encontrado.") }
    }

    companion object {
        fun addressFilter(scope: Scope, column: String, param: String = "scopeAddressIds"): SqlFilter = when (scope) {
            Scope.Global -> SqlFilter("TRUE")
            is Scope.Restricted -> if (scope.addressIds.isEmpty()) SqlFilter("FALSE") else SqlFilter("$column IN (:$param)", mapOf(param to scope.addressIds))
        }

        fun animalFilter(scope: Scope, alias: String = "a", param: String = "scopeAddressIds"): SqlFilter = when (scope) {
            Scope.Global -> SqlFilter("TRUE")
            is Scope.Restricted -> {
                val byAddress = addressFilter(scope, "$alias.address_id", param)
                when {
                    byAddress.sql == "FALSE" -> byAddress
                    scope.tutorId != null -> SqlFilter("(${byAddress.sql} AND $alias.tutor_id = :scopeTutorId)", byAddress.params + ("scopeTutorId" to scope.tutorId))
                    else -> byAddress
                }
            }
        }
    }
}
