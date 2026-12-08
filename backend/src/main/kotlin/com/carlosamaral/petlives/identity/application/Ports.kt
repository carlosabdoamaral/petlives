package com.carlosamaral.petlives.identity.application

import com.carlosamaral.petlives.shared.domain.Profile
import com.carlosamaral.petlives.shared.domain.SourceDevice
import java.time.Instant
import java.util.UUID

/** Usuário como o login o enxerga. */
data class AuthUser(
    val id: UUID,
    val email: String,
    val name: String,
    val passwordHash: String,
    val profile: Profile,
    val status: String,
    val tutorId: UUID?,
    val failedLoginCount: Int,
    val lockedUntil: Instant?,
    val passwordChangedAt: Instant?,
)

data class RefreshTokenRow(
    val id: UUID,
    val userId: UUID,
    val familyId: UUID,
    val deviceId: String?,
    val expiresAt: Instant,
    val revokedAt: Instant?,
)

data class ResetTokenRow(val id: UUID, val userId: UUID, val expiresAt: Instant, val usedAt: Instant?)

/** Porta de usuários para o fluxo de autenticação (implementada em adapter/persistence). */
interface AuthUserRepository {
    fun findByEmail(email: String): AuthUser?
    fun findById(id: UUID): AuthUser?

    /** Soma uma falha de forma atômica; devolve `lockedUntil` quando ESTA falha acionou o bloqueio. */
    fun registerFailedLogin(userId: UUID, now: Instant, lockUntil: Instant): Instant?
    fun registerSuccessfulLogin(userId: UUID, now: Instant)
    fun changePassword(userId: UUID, passwordHash: String, at: Instant)
    fun recordLoginAttempt(userId: UUID?, emailHash: String, success: Boolean, ipHash: String?, device: SourceDevice, at: Instant)
}

/** Contadores do limite de taxa (ADR-021). Só hashes: nenhuma consulta recebe e-mail ou IP em claro. */
interface AuthThrottleRepository {
    /** Falhas de login (qualquer conta, existente ou não) gravadas para o IP desde [since]. */
    fun countLoginFailuresByIp(ipHash: String, since: Instant): Int

    /** Instantes das falhas de login de um e-mail SEM conta, em ordem crescente (insumo de `LockoutPolicy.simulatedLock`). */
    fun unknownEmailFailures(emailHash: String, since: Instant): List<Instant>

    fun countForgotByIp(ipHash: String, since: Instant): Int
    fun countForgotByEmail(emailHash: String, since: Instant): Int
    fun recordForgot(emailHash: String, ipHash: String?, at: Instant)
}

interface TokenRepository {
    fun insertRefresh(id: UUID, userId: UUID, tokenHash: String, familyId: UUID, deviceId: String?, device: SourceDevice, issuedAt: Instant, expiresAt: Instant)
    fun findRefresh(tokenHash: String): RefreshTokenRow?

    /** Revoga o token antigo apontando para o novo; `false` se já estava revogado (corrida = reuso). */
    fun rotate(oldId: UUID, newId: UUID, now: Instant): Boolean
    fun revokeFamily(familyId: UUID, now: Instant)
    fun revokeAllForUser(userId: UUID, now: Instant)

    fun insertReset(id: UUID, userId: UUID, tokenHash: String, expiresAt: Instant, createdAt: Instant)
    fun findReset(tokenHash: String): ResetTokenRow?
    fun markResetUsed(id: UUID, at: Instant): Boolean
}
