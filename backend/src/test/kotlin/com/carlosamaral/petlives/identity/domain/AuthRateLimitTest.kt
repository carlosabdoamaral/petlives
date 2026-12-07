package com.carlosamaral.petlives.identity.domain

import java.time.Duration
import java.time.Instant
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class AuthRateLimitTest {
    private val t0 = Instant.parse("2026-12-07T10:00:00Z")
    private fun fails(n: Int, start: Instant = t0, step: Duration = Duration.ofSeconds(1)) = (0 until n).map { start.plus(step.multipliedBy(it.toLong())) }

    @Test
    fun `quatro falhas nao bloqueiam e a quinta bloqueia por 15 minutos a partir dela`() {
        val four = fails(4)
        assertNull(LockoutPolicy.simulatedLock(four, four.last()))
        val five = fails(5)
        assertEquals(five.last().plus(Duration.ofMinutes(15)), LockoutPolicy.simulatedLock(five, five.last()))
    }

    @Test
    fun `tentativas durante o bloqueio mantem o mesmo lockedUntil e nao contam`() {
        val five = fails(5)
        val locked = five.last().plus(Duration.ofMinutes(15))
        val sixth = five + five.last().plusSeconds(30)
        assertEquals(locked, LockoutPolicy.simulatedLock(sixth, five.last().plusSeconds(30)))
        // Passado o bloqueio, as falhas ocorridas durante ele não reacendem um novo bloqueio (conta real zera ao bloquear).
        val many = five + (1..10).map { five.last().plusSeconds(it * 10L) }
        assertNull(LockoutPolicy.simulatedLock(many, locked.plusSeconds(1)))
    }

    @Test
    fun `depois do bloqueio sao necessarias mais cinco falhas`() {
        val five = fails(5)
        val afterLock = five.last().plus(Duration.ofMinutes(16))
        val next = five + fails(4, afterLock)
        assertNull(LockoutPolicy.simulatedLock(next, next.last()))
        val relocked = five + fails(5, afterLock)
        assertEquals(relocked.last().plus(Duration.ofMinutes(15)), LockoutPolicy.simulatedLock(relocked, relocked.last()))
    }

    @Test
    fun `lockedUntil sai em microssegundos como o da conta real`() {
        val nanos = Instant.parse("2026-12-07T10:00:00.123456789Z")
        val five = (0 until 5).map { nanos.plusSeconds(it.toLong()) }
        assertEquals(0, LockoutPolicy.simulatedLock(five, five.last())!!.nano % 1000)
    }

    @Test
    fun `limites por IP e por e-mail`() {
        assertFalse(AuthRateLimit.loginBlocked(19))
        assertTrue(AuthRateLimit.loginBlocked(20))
        assertFalse(AuthRateLimit.forgotBlockedByIp(9))
        assertTrue(AuthRateLimit.forgotBlockedByIp(10))
        assertFalse(AuthRateLimit.forgotIgnoredForEmail(2))
        assertTrue(AuthRateLimit.forgotIgnoredForEmail(3))
    }
}
