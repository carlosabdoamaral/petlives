package com.carlosamaral.petlives.shared.config

import org.springframework.boot.context.properties.ConfigurationProperties

/** Propriedades `petlives.*` (ver application.yml e .env.example). Segredos só por variável de ambiente. */
@ConfigurationProperties(prefix = "petlives")
data class PetlivesProperties(
    /** Segredo HMAC do JWT em Base64 (>= 32 bytes decodificados). */
    val jwtSecret: String,
    val accessTokenHours: Long = 24,
    val refreshTokenDays: Long = 8,
    val corsOrigins: List<String> = listOf("http://localhost:5173"),
    val appUrl: String = "http://localhost:5173",
    val mailFrom: String = "",
    val pseudonymizationSalt: String,
    val exportDir: String = "./exports",
    val timezone: String = "America/Sao_Paulo",
)
