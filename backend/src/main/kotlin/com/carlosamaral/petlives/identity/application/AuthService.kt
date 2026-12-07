package com.carlosamaral.petlives.identity.application

import com.carlosamaral.petlives.identity.domain.AuthRateLimit
import com.carlosamaral.petlives.identity.domain.LockoutPolicy
import com.carlosamaral.petlives.identity.domain.PasswordPolicy
import com.carlosamaral.petlives.shared.audit.AuditAction
import com.carlosamaral.petlives.shared.audit.AuditActor
import com.carlosamaral.petlives.shared.audit.AuditWriter
import com.carlosamaral.petlives.shared.config.PetlivesProperties
import com.carlosamaral.petlives.shared.domain.FieldError
import com.carlosamaral.petlives.shared.domain.ProblemException
import com.carlosamaral.petlives.shared.domain.ProblemType
import com.carlosamaral.petlives.shared.domain.Profile
import com.carlosamaral.petlives.shared.domain.Problems
import com.carlosamaral.petlives.shared.domain.Uuid7
import com.carlosamaral.petlives.shared.security.CurrentUserLoader
import com.carlosamaral.petlives.shared.security.JwtService
import com.carlosamaral.petlives.shared.security.Pseudonymizer
import com.carlosamaral.petlives.shared.security.ScopeService
import com.carlosamaral.petlives.shared.web.SourceDeviceResolver
import java.security.SecureRandom
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.temporal.ChronoUnit
import java.util.Base64
import java.util.UUID
import org.slf4j.LoggerFactory
import org.springframework.security.crypto.password.PasswordEncoder
import org.springframework.stereotype.Service
import org.springframework.transaction.support.TransactionTemplate

/** Casos de uso de autenticação (A1–A6, ADR-006 e ADR-017). Sem dados pessoais em log. */
@Service
class AuthService(
    private val users: AuthUserRepository,
    private val tokens: TokenRepository,
    private val loader: CurrentUserLoader,
    private val jwt: JwtService,
    private val encoder: PasswordEncoder,
    private val pseudonymizer: Pseudonymizer,
    private val audit: AuditWriter,
    private val devices: SourceDeviceResolver,
    private val throttle: AuthThrottleRepository,
    private val links: PasswordLinkSender,
    private val meFactory: UserMeFactory,
    private val scope: ScopeService,
    private val props: PetlivesProperties,
    private val clock: Clock,
    private val tx: TransactionTemplate,
) {
    private val log = LoggerFactory.getLogger(AuthService::class.java)
    private val random = SecureRandom()

    /** Hash fictício para gastar o mesmo tempo de BCrypt quando o e-mail não existe. */
    private val dummyHash: String by lazy { encoder.encode("senha-fictícia-sem-uso")!! }

    // ------------------------------------------------------------------ A1 login

    fun login(request: LoginRequest, clientIp: String?): TokenResponse {
        val errors = ArrayList<FieldError>()
        if (request.email.isNullOrBlank()) errors += FieldError("email", "REQUIRED", "Informe o e-mail.")
        if (request.password.isNullOrEmpty()) errors += FieldError("password", "REQUIRED", "Informe a senha.")
        if (errors.isNotEmpty()) throw Problems.validation(errors)
        val email = request.email!!.trim().lowercase()
        // Microssegundos, como o banco: `lockedUntil` de e-mail inexistente (lido do banco) e de conta real saem idênticos.
        val now = Instant.now(clock).truncatedTo(ChronoUnit.MICROS)
        val emailHash = pseudonymizer.hash(email)
        val ipHash = clientIp?.let { pseudonymizer.hash(it) }
        val device = devices.resolve(null)

        // Limite por IP antes de qualquer BCrypt ou consulta de usuário; a tentativa barrada não é gravada (a janela não se estende).
        if (ipHash != null && AuthRateLimit.loginBlocked(throttle.countLoginFailuresByIp(ipHash, now.minus(AuthRateLimit.LOGIN_WINDOW)))) {
            throw tooManyRequests(AuthRateLimit.LOGIN_WINDOW)
        }

        val user = users.findByEmail(email)
        if (user == null) {
            encoder.matches(request.password, dummyHash)
            users.recordLoginAttempt(null, emailHash, false, ipHash, device, now)
            audit.record(AuditAction.LOGIN_FAILED, "app_user", null, metadata = mapOf("emailHash" to emailHash), actor = AuditActor(null, null), sourceDevice = device)
            // Mesma regra de uma conta real (5 falhas, 15 min): a resposta não revela se o e-mail existe.
            val simulated = LockoutPolicy.simulatedLock(throttle.unknownEmailFailures(emailHash, now.minus(LockoutPolicy.UNKNOWN_EMAIL_HISTORY)), now)
            if (simulated != null) throw locked(simulated)
            throw invalidCredentials()
        }
        if (LockoutPolicy.isLocked(user.lockedUntil, now)) {
            users.recordLoginAttempt(user.id, emailHash, false, ipHash, device, now)
            audit.record(AuditAction.LOGIN_FAILED, "app_user", user.id, metadata = mapOf("reason" to "LOCKED"), actor = AuditActor(user.id, user.profile), sourceDevice = device)
            throw locked(user.lockedUntil!!)
        }
        if (!encoder.matches(request.password, user.passwordHash)) {
            val lockedUntil = users.registerFailedLogin(user.id, now, now.plus(LockoutPolicy.LOCK_DURATION))
            users.recordLoginAttempt(user.id, emailHash, false, ipHash, device, now)
            audit.record(AuditAction.LOGIN_FAILED, "app_user", user.id, metadata = mapOf("reason" to "BAD_PASSWORD"), actor = AuditActor(user.id, user.profile), sourceDevice = device)
            if (lockedUntil != null) throw locked(lockedUntil)
            throw invalidCredentials()
        }
        if (user.status != "ACTIVE") {
            users.recordLoginAttempt(user.id, emailHash, false, ipHash, device, now)
            audit.record(AuditAction.LOGIN_FAILED, "app_user", user.id, metadata = mapOf("reason" to "INACTIVE"), actor = AuditActor(user.id, user.profile), sourceDevice = device)
            throw ProblemException(ProblemType.ACCOUNT_INACTIVE, "Esta conta está inativa. Procure o administrador.")
        }

        val sourceDevice = devices.resolve(user.profile)
        users.registerSuccessfulLogin(user.id, now)
        users.recordLoginAttempt(user.id, emailHash, true, ipHash, sourceDevice, now)
        audit.record(AuditAction.LOGIN, "app_user", user.id, actor = AuditActor(user.id, user.profile), sourceDevice = sourceDevice)
        return issue(user, UUID.randomUUID(), request.deviceId?.trim()?.take(64) ?: devices.deviceId(), sourceDevice, now)
    }

    // ------------------------------------------------------------------ A2 refresh (rotação)

    fun refresh(request: RefreshRequest): TokenResponse {
        val raw = request.refreshToken?.takeIf { it.isNotBlank() } ?: throw Problems.validation("refreshToken", "REQUIRED", "Informe o refresh token.")
        val now = Instant.now(clock)
        val row = tokens.findRefresh(Pseudonymizer.sha256Hex(raw)) ?: throw ProblemException(ProblemType.INVALID_REFRESH_TOKEN, "Refresh token inválido.")
        if (row.revokedAt != null) {
            // Reuso de token já rotacionado ou revogado: derruba a família inteira (possível roubo).
            tokens.revokeFamily(row.familyId, now)
            throw ProblemException(ProblemType.REFRESH_TOKEN_REUSED, "Este refresh token já foi usado. Faça login novamente.")
        }
        if (!row.expiresAt.isAfter(now)) throw ProblemException(ProblemType.INVALID_REFRESH_TOKEN, "Refresh token expirado.")
        val user = users.findById(row.userId)
        if (user == null || user.status != "ACTIVE") throw ProblemException(ProblemType.INVALID_REFRESH_TOKEN, "Refresh token inválido.")

        val sourceDevice = devices.resolve(user.profile)
        val newToken = newOpaqueToken()
        val newId = Uuid7.generate()
        val rotated = tx.execute {
            tokens.insertRefresh(newId, user.id, Pseudonymizer.sha256Hex(newToken), row.familyId, row.deviceId, sourceDevice, now, now.plus(Duration.ofDays(props.refreshTokenDays)))
            tokens.rotate(row.id, newId, now)
        } ?: false
        if (!rotated) {
            tokens.revokeFamily(row.familyId, now)
            throw ProblemException(ProblemType.REFRESH_TOKEN_REUSED, "Este refresh token já foi usado. Faça login novamente.")
        }
        return respond(user, newToken, row.familyId, now.plus(Duration.ofDays(props.refreshTokenDays)))
    }

    // ------------------------------------------------------------------ A3 logout

    fun logout(request: LogoutRequest) {
        val current = scope.current()
        val raw = request.refreshToken?.takeIf { it.isNotBlank() } ?: throw Problems.validation("refreshToken", "REQUIRED", "Informe o refresh token.")
        val row = tokens.findRefresh(Pseudonymizer.sha256Hex(raw))
        // Só revoga famílias do próprio usuário; token desconhecido ou alheio é ignorado (204 idempotente).
        if (row != null && row.userId == current.id) tokens.revokeFamily(row.familyId, Instant.now(clock))
        audit.record(AuditAction.LOGOUT, "app_user", current.id)
    }

    // ------------------------------------------------------------------ A4 / A5 senha

    /** Sempre devolve sem revelar se o e-mail existe. */
    fun forgotPassword(request: ForgotPasswordRequest, clientIp: String?) {
        val email = request.email?.trim()?.lowercase()?.takeIf { it.isNotEmpty() } ?: throw Problems.validation("email", "REQUIRED", "Informe o e-mail.")
        val now = Instant.now(clock).truncatedTo(ChronoUnit.MICROS)
        val since = now.minus(AuthRateLimit.FORGOT_WINDOW)
        val emailHash = pseudonymizer.hash(email)
        val ipHash = clientIp?.let { pseudonymizer.hash(it) }
        if (ipHash != null && AuthRateLimit.forgotBlockedByIp(throttle.countForgotByIp(ipHash, since))) throw tooManyRequests(AuthRateLimit.FORGOT_WINDOW)
        // Acima do limite por e-mail o pedido é aceito (202) e ignorado: não enche a caixa do usuário nem revela nada.
        val ignored = AuthRateLimit.forgotIgnoredForEmail(throttle.countForgotByEmail(emailHash, since))
        throttle.recordForgot(emailHash, ipHash, now)
        // Busca, token e envio rodam fora da requisição: o tempo de resposta não depende de a conta existir.
        if (!ignored) links.requestAsync(email)
    }

    /** Cria o token de redefinição (1 h) e envia o e-mail com o link, de forma síncrona; usado na criação de usuário (U3). */
    fun sendPasswordLink(userId: UUID, email: String, subject: String, intro: String) = links.send(userId, email, subject, intro)

    fun resetPassword(request: ResetPasswordRequest) {
        val errors = ArrayList<FieldError>()
        if (request.token.isNullOrBlank()) errors += FieldError("token", "REQUIRED", "Informe o token.")
        PasswordPolicy.violations(request.newPassword).forEach { errors += FieldError("newPassword", "WEAK_PASSWORD", it) }
        if (errors.isNotEmpty()) throw Problems.validation(errors)
        val now = Instant.now(clock)
        val row = tokens.findReset(Pseudonymizer.sha256Hex(request.token!!))
        if (row == null || row.usedAt != null || !row.expiresAt.isAfter(now)) {
            throw ProblemException(ProblemType.RESET_TOKEN_EXPIRED, "Este link de redefinição expirou ou já foi usado. Peça um novo.")
        }
        val hash = encoder.encode(request.newPassword)!!
        val ok = tx.execute {
            val used = tokens.markResetUsed(row.id, now)
            if (used) {
                users.changePassword(row.userId, hash, now)
                tokens.revokeAllForUser(row.userId, now)
            }
            used
        } ?: false
        if (!ok) throw ProblemException(ProblemType.RESET_TOKEN_EXPIRED, "Este link de redefinição expirou ou já foi usado. Peça um novo.")
        val user = users.findById(row.userId)
        audit.record(AuditAction.PASSWORD_RESET, "app_user", row.userId, actor = AuditActor(row.userId, user?.profile))
    }

    // ------------------------------------------------------------------ A6 me

    fun me(): UserMe = meFactory.of(scope.current())

    // ------------------------------------------------------------------ internos

    private fun issue(user: AuthUser, familyId: UUID, deviceId: String?, sourceDevice: com.carlosamaral.petlives.shared.domain.SourceDevice, now: Instant): TokenResponse {
        val refresh = newOpaqueToken()
        val expires = now.plus(Duration.ofDays(props.refreshTokenDays))
        tokens.insertRefresh(Uuid7.generate(), user.id, Pseudonymizer.sha256Hex(refresh), familyId, deviceId, sourceDevice, now, expires)
        return respond(user, refresh, familyId, expires)
    }

    /** O access token leva `sid` = família do refresh: revogar a família (logout, reuso) derruba também o token de acesso. */
    private fun respond(user: AuthUser, refreshToken: String, familyId: UUID, refreshExpiresAt: Instant): TokenResponse {
        val fresh = users.findById(user.id) ?: user
        val access = jwt.issue(fresh.id, fresh.profile, fresh.passwordChangedAt, familyId)
        val current = loader.loadActive(fresh.id) ?: throw ProblemException(ProblemType.ACCOUNT_INACTIVE, "Esta conta está inativa.")
        return TokenResponse(access.token, access.expiresAt, refreshToken, refreshExpiresAt, meFactory.of(current))
    }

    private fun newOpaqueToken(): String {
        val bytes = ByteArray(32)
        random.nextBytes(bytes)
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)
    }

    private fun tooManyRequests(window: Duration) = ProblemException(
        ProblemType.TOO_MANY_REQUESTS,
        "Muitas tentativas a partir desta rede. Aguarde alguns minutos e tente novamente.",
        extras = mapOf("retryAfterSeconds" to window.seconds),
    )

    private fun invalidCredentials() = ProblemException(ProblemType.INVALID_CREDENTIALS, "E-mail ou senha incorretos.")

    private fun locked(until: Instant) = ProblemException(
        ProblemType.ACCOUNT_LOCKED,
        "Muitas tentativas de login. Tente novamente após o horário informado.",
        extras = mapOf("lockedUntil" to until),
    )
}
