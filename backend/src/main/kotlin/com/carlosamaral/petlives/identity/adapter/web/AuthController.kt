package com.carlosamaral.petlives.identity.adapter.web

import com.carlosamaral.petlives.identity.application.AuthService
import com.carlosamaral.petlives.identity.application.ForgotPasswordRequest
import com.carlosamaral.petlives.identity.application.LoginRequest
import com.carlosamaral.petlives.identity.application.LogoutRequest
import com.carlosamaral.petlives.identity.application.RefreshRequest
import com.carlosamaral.petlives.identity.application.ResetPasswordRequest
import com.carlosamaral.petlives.identity.application.TokenResponse
import com.carlosamaral.petlives.identity.application.UserMe
import jakarta.servlet.http.HttpServletRequest
import org.springframework.http.HttpStatus
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.ResponseStatus
import org.springframework.web.bind.annotation.RestController

/**
 * A1–A6 com contrato idêntico em `/api/web/v1` e `/api/mobile/v1` (ADR-017): o mesmo controlador atende os dois
 * prefixos; o prefixo e os cabeçalhos `X-Device-*` definem o `source_device` (ver SourceDeviceResolver).
 */
@RestController
@RequestMapping("/api/web/v1", "/api/mobile/v1")
class AuthController(private val auth: AuthService) {

    @PostMapping("/auth/login")
    fun login(@RequestBody body: LoginRequest, request: HttpServletRequest): TokenResponse = auth.login(body, request.remoteAddr)

    @PostMapping("/auth/refresh")
    fun refresh(@RequestBody body: RefreshRequest): TokenResponse = auth.refresh(body)

    @PostMapping("/auth/logout")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    fun logout(@RequestBody body: LogoutRequest) = auth.logout(body)

    @PostMapping("/auth/forgot-password")
    @ResponseStatus(HttpStatus.ACCEPTED)
    fun forgotPassword(@RequestBody body: ForgotPasswordRequest, request: HttpServletRequest) = auth.forgotPassword(body, request.remoteAddr)

    @PostMapping("/auth/reset-password")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    fun resetPassword(@RequestBody body: ResetPasswordRequest) = auth.resetPassword(body)

    @GetMapping("/me")
    fun me(): UserMe = auth.me()
}
