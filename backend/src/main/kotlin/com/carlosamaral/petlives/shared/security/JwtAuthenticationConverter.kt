package com.carlosamaral.petlives.shared.security

import org.springframework.core.convert.converter.Converter
import org.springframework.security.authentication.AbstractAuthenticationToken
import org.springframework.security.authentication.BadCredentialsException
import org.springframework.security.oauth2.jwt.Jwt
import org.springframework.stereotype.Component
import java.util.UUID

/**
 * A cada requisição confirma no banco que o usuário do token existe, não foi excluído, está ACTIVE e que a senha não
 * mudou depois da emissão (`pwdAt`) e que a sessão do token (`sid`, família do refresh) não foi revogada: o logout e a detecção
 * de reuso derrubam também o token de acesso. Qualquer falha vira 401 (entry point). Carrega vínculos e escopo uma única vez.
 */
@Component
class JwtAuthenticationConverter(private val loader: CurrentUserLoader) : Converter<Jwt, AbstractAuthenticationToken> {

    override fun convert(jwt: Jwt): AbstractAuthenticationToken {
        val userId = try {
            UUID.fromString(jwt.subject)
        } catch (e: IllegalArgumentException) {
            throw BadCredentialsException("Token sem usuário válido.")
        }
        val sessionId = (jwt.claims["sid"] as? String)?.let { runCatching { UUID.fromString(it) }.getOrNull() }
            ?: throw BadCredentialsException("Token sem sessão válida.")
        val user = loader.loadActive(userId) ?: throw BadCredentialsException("Usuário do token inexistente ou inativo.")
        val tokenPwdAt = (jwt.claims["pwdAt"] as? Number)?.toLong() ?: 0L
        if (tokenPwdAt != (user.passwordChangedAt?.toEpochMilli() ?: 0L)) {
            throw BadCredentialsException("Token anterior à última troca de senha.")
        }
        if (!loader.isSessionActive(sessionId)) throw BadCredentialsException("Sessão encerrada.")
        return PetlivesAuthentication(jwt, user)
    }
}
