package com.carlosamaral.petlives.identity.application

import com.carlosamaral.petlives.shared.domain.Profile
import com.carlosamaral.petlives.shared.security.CurrentUser
import com.carlosamaral.petlives.shared.security.Scope
import org.springframework.stereotype.Component

@Component
class UserMeFactory {
    fun of(user: CurrentUser): UserMe {
        val scope = user.scope
        val effective = when (scope) {
            Scope.Global -> EffectiveScope(true, emptyList(), emptyList())
            is Scope.Restricted -> EffectiveScope(false, user.companies.map { it.id }, user.addresses.map { it.id })
        }
        val profileLabel = when (user.profile) {
            Profile.ADMIN -> "Administrador"
            Profile.VET -> "Veterinário"
            Profile.OBSERVER -> "Observador"
            Profile.TUTOR -> "Tutor"
        }
        val subtitle = user.companies.firstOrNull()?.let { "$profileLabel · ${it.name}" } ?: profileLabel
        return UserMe(
            id = user.id, name = user.name, email = user.email, profile = user.profile, tutorId = user.tutorId,
            companies = user.companies, addresses = user.addresses, effectiveScope = effective,
            // O contador de conflitos de sincronização chega com o módulo sync (tabela sync_conflict ainda não existe).
            counters = MeCounters(openSyncConflicts = 0),
            displaySubtitle = subtitle,
        )
    }
}
