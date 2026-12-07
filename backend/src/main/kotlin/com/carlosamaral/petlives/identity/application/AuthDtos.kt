package com.carlosamaral.petlives.identity.application

import com.carlosamaral.petlives.shared.domain.AddressRef
import com.carlosamaral.petlives.shared.domain.CompanyRef
import com.carlosamaral.petlives.shared.domain.Profile
import java.time.Instant
import java.util.UUID

data class LoginRequest(val email: String? = null, val password: String? = null, val deviceId: String? = null)
data class RefreshRequest(val refreshToken: String? = null)
data class LogoutRequest(val refreshToken: String? = null)
data class ForgotPasswordRequest(val email: String? = null)
data class ResetPasswordRequest(val token: String? = null, val newPassword: String? = null)

data class EffectiveScope(val global: Boolean, val companyIds: List<UUID>, val addressIds: List<UUID>)
data class MeCounters(val openSyncConflicts: Int)

/** `UserMe` (contratos §3). */
data class UserMe(
    val id: UUID,
    val name: String,
    val email: String,
    val profile: Profile,
    val tutorId: UUID?,
    val companies: List<CompanyRef>,
    val addresses: List<AddressRef>,
    val effectiveScope: EffectiveScope,
    val counters: MeCounters,
    val displaySubtitle: String,
)

data class TokenResponse(
    val accessToken: String,
    val accessTokenExpiresAt: Instant,
    val refreshToken: String,
    val refreshTokenExpiresAt: Instant,
    val user: UserMe,
)
