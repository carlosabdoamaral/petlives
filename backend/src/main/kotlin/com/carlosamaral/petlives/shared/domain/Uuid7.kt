package com.carlosamaral.petlives.shared.domain

import java.security.SecureRandom
import java.util.UUID

/**
 * Gerador de UUID v7 (RFC 9562, ADR-005): 48 bits de milissegundos Unix + versão 7 + 12 bits de contador
 * (monotônico dentro do mesmo milissegundo) + variante + 62 bits aleatórios. Ordenável por tempo.
 */
object Uuid7 {
    private val random = SecureRandom()
    private var lastMillis = -1L
    private var counter = 0

    @Synchronized
    fun generate(nowMillis: Long = System.currentTimeMillis()): UUID {
        var millis = nowMillis
        if (millis <= lastMillis) {
            // Mesmo milissegundo (ou relógio recuou): continua a sequência para manter a ordem.
            millis = lastMillis
            counter++
            if (counter > 0xFFF) {
                millis++
                counter = random.nextInt(0x100)
            }
        } else {
            counter = random.nextInt(0x100)
        }
        lastMillis = millis
        val msb = ((millis and 0xFFFF_FFFF_FFFFL) shl 16) or (0x7L shl 12) or (counter.toLong() and 0xFFF)
        val lsb = (random.nextLong() and 0x3FFF_FFFF_FFFF_FFFFL) or (0x2L shl 62)
        return UUID(msb, lsb)
    }

    fun isV7(uuid: UUID): Boolean = uuid.version() == 7

    /** Milissegundos Unix embutidos em um UUID v7. */
    fun timestampMillis(uuid: UUID): Long = uuid.mostSignificantBits ushr 16
}

/** Validação de ids enviados pelo cliente (ADR-005): formato canônico RFC 4122/9562, versão 1..8, não nulo. */
object ClientIds {
    private val FORMAT = Regex("^[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[1-8][0-9a-fA-F]{3}-[89abAB][0-9a-fA-F]{3}-[0-9a-fA-F]{12}$")

    fun isValid(raw: String?): Boolean = raw != null && FORMAT.matches(raw)

    /** UUID quando [raw] é válido; `null` caso contrário. */
    fun parseOrNull(raw: String?): UUID? = if (isValid(raw)) UUID.fromString(raw) else null
}
