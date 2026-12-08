package com.carlosamaral.petlives.shared.web

import com.carlosamaral.petlives.shared.domain.FieldError
import com.carlosamaral.petlives.shared.domain.ProblemException
import com.carlosamaral.petlives.shared.domain.ProblemType
import com.carlosamaral.petlives.shared.domain.Profile
import com.carlosamaral.petlives.shared.domain.SourceDevice
import jakarta.servlet.http.HttpServletRequest
import org.springframework.stereotype.Component
import org.springframework.web.context.request.RequestContextHolder
import org.springframework.web.context.request.ServletRequestAttributes

/**
 * Origem da escrita (`source_device`, modelo-dados §2.3) e id do aparelho.
 * Rotas web/admin: WEB_PORTAL, ou TUTOR_PORTAL para o perfil TUTOR. Rotas mobile: `X-Device-Platform` (ANDROID|IOS).
 * Fora de uma requisição (jobs): SYSTEM.
 */
@Component
class SourceDeviceResolver {

    fun currentRequest(): HttpServletRequest? = (RequestContextHolder.getRequestAttributes() as? ServletRequestAttributes)?.request

    fun resolve(profile: Profile?): SourceDevice {
        val request = currentRequest() ?: return SourceDevice.SYSTEM
        if (request.requestURI.startsWith("/api/mobile/")) {
            return when (request.getHeader("X-Device-Platform")?.trim()?.uppercase()) {
                "ANDROID" -> SourceDevice.APP_ANDROID
                "IOS" -> SourceDevice.APP_IOS
                else -> throw ProblemException(
                    ProblemType.VALIDATION_ERROR,
                    "Cabeçalho X-Device-Platform obrigatório (ANDROID ou IOS).",
                    listOf(FieldError("X-Device-Platform", "REQUIRED", "Informe ANDROID ou IOS.")),
                )
            }
        }
        return if (profile == Profile.TUTOR) SourceDevice.TUTOR_PORTAL else SourceDevice.WEB_PORTAL
    }

    /** `X-Device-Id` (até 64 caracteres) ou nulo. */
    fun deviceId(): String? = currentRequest()?.getHeader("X-Device-Id")?.trim()?.takeIf { it.isNotEmpty() }?.take(64)
}
