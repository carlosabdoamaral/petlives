package com.carlosamaral.petlives.identity.application

import com.carlosamaral.petlives.shared.domain.Profile
import com.carlosamaral.petlives.shared.integration.OpenConflictQuery
import com.carlosamaral.petlives.shared.security.CurrentUser
import com.carlosamaral.petlives.shared.security.Scope
import org.springframework.beans.factory.ObjectProvider
import org.springframework.stereotype.Component

@Component
class UserMeFactory(private val openConflicts: ObjectProvider<OpenConflictQuery>) {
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
            // Selo "Sincronização N": ADMIN e VET; os demais perfis ficam em 0 (o módulo sync implementa a porta).
            counters = MeCounters(openSyncConflicts = openConflicts.getIfAvailable()?.openCount(user) ?: 0),
            displaySubtitle = subtitle,
        )
    }
}
