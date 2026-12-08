package com.carlosamaral.petlives.shared.security

import com.carlosamaral.petlives.shared.config.PetlivesProperties
import com.carlosamaral.petlives.shared.domain.ProblemType
import com.carlosamaral.petlives.shared.web.ProblemWriter
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.http.HttpMethod
import org.springframework.security.config.Customizer
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity
import org.springframework.security.config.annotation.web.builders.HttpSecurity
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity
import org.springframework.security.config.http.SessionCreationPolicy
import org.springframework.security.oauth2.jwt.JwtDecoder
import org.springframework.security.web.AuthenticationEntryPoint
import org.springframework.security.web.SecurityFilterChain
import org.springframework.security.web.access.AccessDeniedHandler
import org.springframework.web.cors.CorsConfiguration
import org.springframework.web.cors.CorsConfigurationSource
import org.springframework.web.cors.UrlBasedCorsConfigurationSource

/**
 * Segurança stateless com JWT (resource server). `/actuator/health` e as rotas públicas de autenticação são abertas;
 * `/api/admin/v1` só ADMIN; o restante exige autenticação e cada rota declara seus perfis com `@PreAuthorize`.
 */
@Configuration
@EnableWebSecurity
@EnableMethodSecurity
class SecurityConfig(
    private val props: PetlivesProperties,
    private val problems: ProblemWriter,
    private val authConverter: JwtAuthenticationConverter,
) {

    @Bean
    fun jwtDecoder(jwtService: JwtService): JwtDecoder = jwtService.decoder()

    @Bean
    fun corsConfigurationSource(): CorsConfigurationSource {
        val cors = CorsConfiguration().apply {
            allowedOrigins = props.corsOrigins.map { it.trim() }.filter { it.isNotEmpty() }
            allowedMethods = listOf("GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS")
            allowedHeaders = listOf("Authorization", "Content-Type", "X-Correlation-Id", "X-Device-Id", "X-Device-Platform", "If-None-Match")
            exposedHeaders = listOf("X-Correlation-Id", "ETag", "Retry-After")
            allowCredentials = false
            maxAge = 3600
        }
        return UrlBasedCorsConfigurationSource().apply { registerCorsConfiguration("/api/**", cors) }
    }

    @Bean
    fun securityFilterChain(http: HttpSecurity): SecurityFilterChain {
        val unauthenticated = AuthenticationEntryPoint { request, response, exception ->
            val expired = exception.message?.contains("expired", ignoreCase = true) == true ||
                exception.cause?.message?.contains("expired", ignoreCase = true) == true
            if (expired) problems.write(request, response, ProblemType.TOKEN_EXPIRED, "Sua sessão expirou. Faça login novamente.")
            else problems.write(request, response, ProblemType.UNAUTHORIZED, "Sessão ausente ou inválida. Faça login novamente.")
        }
        val denied = AccessDeniedHandler { request, response, _ ->
            problems.write(request, response, ProblemType.FORBIDDEN, "Seu perfil não permite esta operação.")
        }
        val publicAuth = listOf("login", "refresh", "forgot-password", "reset-password")
            .flatMap { listOf("/api/web/v1/auth/$it", "/api/mobile/v1/auth/$it") }
            .toTypedArray()

        http
            .csrf { it.disable() }
            .cors(Customizer.withDefaults())
            .sessionManagement { it.sessionCreationPolicy(SessionCreationPolicy.STATELESS) }
            .authorizeHttpRequests {
                it.requestMatchers("/actuator/health", "/actuator/health/**").permitAll()
                    .requestMatchers(HttpMethod.POST, *publicAuth).permitAll()
                    .requestMatchers("/api/admin/v1/**").hasRole("ADMIN")
                    // O administrador usa o portal: catálogos e sync do app são só para VET, OBSERVER e TUTOR (contratos §9).
                    .requestMatchers("/api/mobile/v1/catalogs", "/api/mobile/v1/sync/**").hasAnyRole("VET", "OBSERVER", "TUTOR")
                    .anyRequest().authenticated()
            }
            .exceptionHandling {
                it.authenticationEntryPoint(unauthenticated)
                it.accessDeniedHandler(denied)
            }
            .oauth2ResourceServer {
                it.jwt { jwt -> jwt.jwtAuthenticationConverter(authConverter) }
                it.authenticationEntryPoint(unauthenticated)
                it.accessDeniedHandler(denied)
            }
        return http.build()
    }
}
