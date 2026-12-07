package com.carlosamaral.petlives.shared.security

import com.carlosamaral.petlives.shared.config.PetlivesProperties
import com.carlosamaral.petlives.shared.domain.Profile
import com.nimbusds.jose.jwk.source.ImmutableSecret
import com.nimbusds.jose.proc.SecurityContext
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.util.Base64
import java.util.UUID
import javax.crypto.spec.SecretKeySpec
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator
import org.springframework.security.oauth2.core.OAuth2Error
import org.springframework.security.oauth2.core.OAuth2TokenValidator
import org.springframework.security.oauth2.core.OAuth2TokenValidatorResult
import org.springframework.security.oauth2.jose.jws.MacAlgorithm
import org.springframework.security.oauth2.jwt.Jwt
import org.springframework.security.oauth2.jwt.JwtClaimsSet
import org.springframework.security.oauth2.jwt.JwtDecoder
import org.springframework.security.oauth2.jwt.JwtEncoder
import org.springframework.security.oauth2.jwt.JwtEncoderParameters
import org.springframework.security.oauth2.jwt.JwsHeader
import org.springframework.security.oauth2.jwt.JwtValidators
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder
import org.springframework.stereotype.Service

data class IssuedAccessToken(val token: String, val expiresAt: Instant)

/**
 * JWT de acesso HS256 (ADR-006): `sub` = id do usuário, `profile`, `pwdAt` (epoch ms da última troca de senha; tokens
 * emitidos antes dela deixam de valer) e `sid` (id da família do refresh token: família revogada = token de acesso morto,
 * ver JwtAuthenticationConverter e ADR-021). Validade `petlives.access-token-hours` (1..24 h).
 */
@Service
class JwtService(private val props: PetlivesProperties, private val clock: Clock) {
    private val encoder: JwtEncoder
    private val decoder: JwtDecoder
    private val validity: Duration = Duration.ofHours(props.accessTokenHours.coerceIn(1L, 24L))

    init {
        val bytes = try {
            Base64.getDecoder().decode(props.jwtSecret.trim())
        } catch (e: IllegalArgumentException) {
            throw IllegalStateException("petlives.jwt-secret (JWT_SECRET) deve estar em Base64 (gere com: openssl rand -base64 48).")
        }
        check(bytes.size >= 32) { "petlives.jwt-secret (JWT_SECRET) deve ter pelo menos 32 bytes decodificados." }
        val key = SecretKeySpec(bytes, "HmacSHA256")
        encoder = NimbusJwtEncoder(ImmutableSecret<SecurityContext>(key))
        val nimbus = NimbusJwtDecoder.withSecretKey(key).macAlgorithm(MacAlgorithm.HS256).build()
        nimbus.setJwtValidator(
            DelegatingOAuth2TokenValidator<Jwt>(
                JwtValidators.createDefaultWithIssuer(ISSUER),
                OAuth2TokenValidator<Jwt> { jwt ->
                    if (jwt.audience?.contains(AUDIENCE) == true) OAuth2TokenValidatorResult.success()
                    else OAuth2TokenValidatorResult.failure(OAuth2Error("invalid_token", "Audiência não aceita.", null))
                },
            ),
        )
        decoder = nimbus
    }

    fun decoder(): JwtDecoder = decoder

    fun issue(userId: UUID, profile: Profile, passwordChangedAt: Instant?, sessionId: UUID): IssuedAccessToken {
        val now = clock.instant()
        val expires = now.plus(validity)
        val claims = JwtClaimsSet.builder()
            .issuer(ISSUER)
            .audience(listOf(AUDIENCE))
            .subject(userId.toString())
            .issuedAt(now)
            .expiresAt(expires)
            .claim("profile", profile.name)
            .claim("pwdAt", passwordChangedAt?.toEpochMilli() ?: 0L)
            .claim("sid", sessionId.toString())
            .build()
        val token = encoder.encode(JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS256).build(), claims)).tokenValue
        return IssuedAccessToken(token, expires)
    }

    companion object {
        const val ISSUER = "petlives"
        const val AUDIENCE = "petlives-api"
    }
}
