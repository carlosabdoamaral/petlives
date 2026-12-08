package com.carlosamaral.petlives.shared.security

import com.carlosamaral.petlives.shared.domain.AddressRef
import com.carlosamaral.petlives.shared.domain.CompanyRef
import com.carlosamaral.petlives.shared.domain.Profile
import java.time.Instant
import java.util.UUID

/** Fragmento SQL de escopo + parâmetros nomeados a anexar à consulta. */
data class SqlFilter(val sql: String, val params: Map<String, Any?> = emptyMap())

/**
 * Escopo de dados do usuário (regra de ouro 1): global (ADMIN) ou restrito a endereços.
 * Lista vazia de endereços significa "nada visível", nunca "sem filtro".
 */
sealed interface Scope {
    data object Global : Scope

    /** @property addressIds endereços efetivos = empresas vinculadas ∩ endereços vinculados (ativos). */
    data class Restricted(val addressIds: Set<UUID>, val companyIds: Set<UUID>, val tutorId: UUID?) : Scope
}

/**
 * Usuário autenticado na requisição, com vínculos e escopo carregados do banco uma única vez (no filtro JWT).
 * Não imprime nome nem e-mail em `toString` (LGPD).
 */
class CurrentUser(
    val id: UUID,
    val name: String,
    val email: String,
    val profile: Profile,
    val tutorId: UUID?,
    /** Empresas vinculadas e ativas (ADMIN: vazio). */
    val companies: List<CompanyRef>,
    /** Endereços efetivos: vinculados, ativos e de empresa vinculada (ADMIN: vazio, o escopo é global). */
    val addresses: List<AddressRef>,
    val passwordChangedAt: Instant?,
) {
    val scope: Scope = if (profile == Profile.ADMIN) {
        Scope.Global
    } else {
        Scope.Restricted(addresses.map { it.id }.toSet(), companies.map { it.id }.toSet(), if (profile == Profile.TUTOR) tutorId else null)
    }

    val isAdmin: Boolean get() = profile == Profile.ADMIN
    val isVet: Boolean get() = profile == Profile.VET
    val isObserver: Boolean get() = profile == Profile.OBSERVER
    val isTutor: Boolean get() = profile == Profile.TUTOR

    override fun toString(): String = "CurrentUser(id=$id, profile=$profile)"
}
