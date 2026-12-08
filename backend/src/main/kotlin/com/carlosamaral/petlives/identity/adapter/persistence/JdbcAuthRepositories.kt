package com.carlosamaral.petlives.identity.adapter.persistence

import com.carlosamaral.petlives.identity.application.AuthUser
import com.carlosamaral.petlives.identity.application.AuthThrottleRepository
import com.carlosamaral.petlives.identity.application.AuthUserRepository
import com.carlosamaral.petlives.identity.domain.LockoutPolicy
import com.carlosamaral.petlives.identity.application.RefreshTokenRow
import com.carlosamaral.petlives.identity.application.ResetTokenRow
import com.carlosamaral.petlives.identity.application.TokenRepository
import com.carlosamaral.petlives.shared.domain.Profile
import com.carlosamaral.petlives.shared.domain.SourceDevice
import com.carlosamaral.petlives.shared.persistence.instantOrNull
import com.carlosamaral.petlives.shared.persistence.instant
import com.carlosamaral.petlives.shared.persistence.sql
import com.carlosamaral.petlives.shared.persistence.uuid
import com.carlosamaral.petlives.shared.persistence.uuidOrNull
import java.time.Instant
import java.time.temporal.ChronoUnit
import java.util.UUID
import org.springframework.jdbc.core.simple.JdbcClient
import org.springframework.stereotype.Repository

@Repository
class JdbcAuthUserRepository(private val jdbc: JdbcClient) : AuthUserRepository {

    private fun select(where: String) =
        "SELECT id, email, name, password_hash, profile, status, tutor_id, failed_login_count, locked_until, password_changed_at " +
            "FROM app_user WHERE $where AND deleted_at IS NULL"

    private fun map(rs: java.sql.ResultSet) = AuthUser(
        id = rs.uuid("id"), email = rs.getString("email"), name = rs.getString("name"), passwordHash = rs.getString("password_hash"),
        profile = Profile.valueOf(rs.getString("profile")), status = rs.getString("status"), tutorId = rs.uuidOrNull("tutor_id"),
        failedLoginCount = rs.getInt("failed_login_count"), lockedUntil = rs.instantOrNull("locked_until"),
        passwordChangedAt = rs.instantOrNull("password_changed_at"),
    )

    override fun findByEmail(email: String): AuthUser? =
        jdbc.sql(select("lower(email) = lower(:email)")).param("email", email).query { rs, _ -> map(rs) }.optional().orElse(null)

    override fun findById(id: UUID): AuthUser? =
        jdbc.sql(select("id = :id")).param("id", id).query { rs, _ -> map(rs) }.optional().orElse(null)

    override fun registerFailedLogin(userId: UUID, now: Instant, lockUntil: Instant): Instant? {
        val lock = lockUntil.truncatedTo(ChronoUnit.MICROS)
        return jdbc.sql(
            """
            UPDATE app_user SET
                failed_login_count = CASE WHEN failed_login_count + 1 >= :max THEN 0 ELSE failed_login_count + 1 END,
                locked_until = CASE WHEN failed_login_count + 1 >= :max THEN CAST(:lock AS timestamptz) ELSE locked_until END
            WHERE id = :id
            RETURNING (locked_until = CAST(:lock AS timestamptz)) AS triggered
            """.trimIndent(),
        ).param("max", LockoutPolicy.MAX_FAILURES).param("lock", lock.sql()).param("id", userId)
            .query { rs, _ -> rs.getBoolean("triggered") }.optional().orElse(false).let { if (it) lock else null }
    }

    override fun registerSuccessfulLogin(userId: UUID, now: Instant) {
        jdbc.sql("UPDATE app_user SET failed_login_count = 0, locked_until = NULL, last_login_at = :now WHERE id = :id")
            .param("now", now.sql()).param("id", userId).update()
    }

    override fun changePassword(userId: UUID, passwordHash: String, at: Instant) {
        jdbc.sql(
            "UPDATE app_user SET password_hash = :hash, password_changed_at = :at, failed_login_count = 0, locked_until = NULL, updated_by = :id WHERE id = :id",
        ).param("hash", passwordHash).param("at", at.truncatedTo(ChronoUnit.MILLIS).sql()).param("id", userId).update()
    }

    override fun recordLoginAttempt(userId: UUID?, emailHash: String, success: Boolean, ipHash: String?, device: SourceDevice, at: Instant) {
        jdbc.sql(
            "INSERT INTO login_attempt (user_id, email_hash, success, ip_hash, source_device, attempted_at) VALUES (:u, :e, :s, :ip, :d, :at)",
        ).param("u", userId).param("e", emailHash).param("s", success).param("ip", ipHash).param("d", device.name).param("at", at.sql()).update()
    }
}

@Repository
class JdbcAuthThrottleRepository(private val jdbc: JdbcClient) : AuthThrottleRepository {

    override fun countLoginFailuresByIp(ipHash: String, since: Instant): Int =
        jdbc.sql("SELECT count(*) FROM login_attempt WHERE ip_hash = :ip AND NOT success AND attempted_at > :since")
            .param("ip", ipHash).param("since", since.sql()).query(Int::class.java).single()

    override fun unknownEmailFailures(emailHash: String, since: Instant): List<Instant> =
        jdbc.sql(
            "SELECT attempted_at FROM login_attempt WHERE email_hash = :e AND user_id IS NULL AND NOT success AND attempted_at > :since ORDER BY attempted_at, id",
        ).param("e", emailHash).param("since", since.sql()).query { rs, _ -> rs.instant("attempted_at") }.list()

    override fun countForgotByIp(ipHash: String, since: Instant): Int =
        jdbc.sql("SELECT count(*) FROM forgot_password_request WHERE ip_hash = :ip AND requested_at > :since")
            .param("ip", ipHash).param("since", since.sql()).query(Int::class.java).single()

    override fun countForgotByEmail(emailHash: String, since: Instant): Int =
        jdbc.sql("SELECT count(*) FROM forgot_password_request WHERE email_hash = :e AND requested_at > :since")
            .param("e", emailHash).param("since", since.sql()).query(Int::class.java).single()

    override fun recordForgot(emailHash: String, ipHash: String?, at: Instant) {
        jdbc.sql("INSERT INTO forgot_password_request (email_hash, ip_hash, requested_at) VALUES (:e, :ip, :at)")
            .param("e", emailHash).param("ip", ipHash).param("at", at.sql()).update()
    }
}

@Repository
class JdbcTokenRepository(private val jdbc: JdbcClient) : TokenRepository {

    override fun insertRefresh(id: UUID, userId: UUID, tokenHash: String, familyId: UUID, deviceId: String?, device: SourceDevice, issuedAt: Instant, expiresAt: Instant) {
        jdbc.sql(
            """
            INSERT INTO refresh_token (id, user_id, token_hash, family_id, device_id, source_device, issued_at, expires_at)
            VALUES (:id, :u, :h, :f, :dev, :sd, :iat, :exp)
            """.trimIndent(),
        ).param("id", id).param("u", userId).param("h", tokenHash).param("f", familyId).param("dev", deviceId)
            .param("sd", device.name).param("iat", issuedAt.sql()).param("exp", expiresAt.sql()).update()
    }

    override fun findRefresh(tokenHash: String): RefreshTokenRow? =
        jdbc.sql("SELECT id, user_id, family_id, device_id, expires_at, revoked_at FROM refresh_token WHERE token_hash = :h")
            .param("h", tokenHash).query { rs, _ ->
                RefreshTokenRow(rs.uuid("id"), rs.uuid("user_id"), rs.uuid("family_id"), rs.getString("device_id"), rs.instant("expires_at"), rs.instantOrNull("revoked_at"))
            }.optional().orElse(null)

    override fun rotate(oldId: UUID, newId: UUID, now: Instant): Boolean =
        jdbc.sql("UPDATE refresh_token SET revoked_at = :now, replaced_by_id = :new WHERE id = :old AND revoked_at IS NULL")
            .param("now", now.sql()).param("new", newId).param("old", oldId).update() == 1

    override fun revokeFamily(familyId: UUID, now: Instant) {
        jdbc.sql("UPDATE refresh_token SET revoked_at = :now WHERE family_id = :f AND revoked_at IS NULL").param("now", now.sql()).param("f", familyId).update()
    }

    override fun revokeAllForUser(userId: UUID, now: Instant) {
        jdbc.sql("UPDATE refresh_token SET revoked_at = :now WHERE user_id = :u AND revoked_at IS NULL").param("now", now.sql()).param("u", userId).update()
    }

    override fun insertReset(id: UUID, userId: UUID, tokenHash: String, expiresAt: Instant, createdAt: Instant) {
        jdbc.sql("INSERT INTO password_reset_token (id, user_id, token_hash, expires_at, created_at) VALUES (:id, :u, :h, :exp, :c)")
            .param("id", id).param("u", userId).param("h", tokenHash).param("exp", expiresAt.sql()).param("c", createdAt.sql()).update()
    }

    override fun findReset(tokenHash: String): ResetTokenRow? =
        jdbc.sql("SELECT id, user_id, expires_at, used_at FROM password_reset_token WHERE token_hash = :h").param("h", tokenHash)
            .query { rs, _ -> ResetTokenRow(rs.uuid("id"), rs.uuid("user_id"), rs.instant("expires_at"), rs.instantOrNull("used_at")) }
            .optional().orElse(null)

    override fun markResetUsed(id: UUID, at: Instant): Boolean =
        jdbc.sql("UPDATE password_reset_token SET used_at = :at WHERE id = :id AND used_at IS NULL").param("at", at.sql()).param("id", id).update() == 1
}
