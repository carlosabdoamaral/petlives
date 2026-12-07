package com.carlosamaral.petlives.shared.security

import org.springframework.security.authentication.AbstractAuthenticationToken
import org.springframework.security.core.authority.SimpleGrantedAuthority
import org.springframework.security.oauth2.jwt.Jwt

/** Autenticação da requisição: o principal é o [CurrentUser] carregado do banco; a autoridade é `ROLE_<perfil>`. */
class PetlivesAuthentication(private val jwt: Jwt, private val user: CurrentUser) :
    AbstractAuthenticationToken(listOf(SimpleGrantedAuthority("ROLE_${user.profile.name}"))) {

    init {
        isAuthenticated = true
    }

    override fun getPrincipal(): CurrentUser = user
    override fun getCredentials(): Any = jwt.tokenValue
    override fun getName(): String = user.id.toString()
}
