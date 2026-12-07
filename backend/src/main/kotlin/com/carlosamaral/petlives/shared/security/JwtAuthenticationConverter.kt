package com.carlosamaral.petlives.shared.security

import org.springframework.core.convert.converter.Converter
import org.springframework.security.authentication.AbstractAuthenticationToken
import org.springframework.security.authentication.BadCredentialsException
import org.springframework.security.oauth2.jwt.Jwt
import org.springframework.stereotype.Component
import java.util.UUID

/**
 * A cada requisição confirma no banco que o usuário do token existe, não foi excluído, está ACTIVE e que a senha não
 * mudou depois da emissão (`pwdAt`). Qualquer falha vira 401 (entry point). Carrega vínculos e escopo uma única vez.
 */
@Component
class JwtAuthenticationConverter(private val loader: CurrentUserLoader) : Converter<Jwt, AbstractAuthenticationToken> {

    override fun convert(jwt: Jwt): AbstractAuthenticationToken {
        val userId = try {
            UUID.fromString(jwt.subject)
        } catch (e: IllegalArgumentException) {
            throw BadCredentialsException("Token sem usuário válido.")
        }
        val user = loader.loadActive(userId) ?: throw BadCredentialsException("Usuário do token inexistente ou inativo.")
        val tokenPwdAt = (jwt.claims["pwdAt"] as? Number)?.toLong() ?: 0L
        if (tokenPwdAt != (user.passwordChangedAt?.toEpochMilli() ?: 0L)) {
            throw BadCredentialsException("Token anterior à última troca de senha.")
        }
        return PetlivesAuthentication(jwt, user)
    }
}
