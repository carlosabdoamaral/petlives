package com.carlosamaral.petlives.shared.config

import org.junit.jupiter.api.Assertions.assertDoesNotThrow
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.support.DefaultListableBeanFactory
import org.springframework.mock.env.MockEnvironment

class DevContextGuardTest {
    @Test
    fun `contexto dev com APP_URL publica derruba a subida`() {
        val e = assertThrows(IllegalStateException::class.java) { DevContextRules.check("default,dev", "https://homolog.petlives.com.br") }
        assertTrue(e.message!!.contains("LIQUIBASE_CONTEXTS") && e.message!!.contains("APP_URL"))
        assertThrows(IllegalStateException::class.java) { DevContextRules.check("dev", "") }
        assertThrows(IllegalStateException::class.java) { DevContextRules.check("default, dev", "nao-e-url") }
        assertThrows(IllegalStateException::class.java) { DevContextRules.check("dev", "http://localhost.evil.com") }
    }

    @Test
    fun `contexto dev com APP_URL local passa`() {
        listOf("http://localhost:5173", "http://127.0.0.1:8081", "http://[::1]:5173", "http://app.localhost").forEach {
            assertDoesNotThrow { DevContextRules.check("default,dev", it) }
        }
    }

    @Test
    fun `sem contexto dev qualquer URL passa`() {
        assertDoesNotThrow { DevContextRules.check("default", "https://petlives.com.br") }
        assertDoesNotThrow { DevContextRules.check(null, "https://petlives.com.br") }
        assertFalse(DevContextRules.hasDevContext("default,developer,devx"))
    }

    @Test
    fun `o guard le as propriedades do ambiente antes de criar beans`() {
        val guard = DevContextGuard()
        guard.setEnvironment(MockEnvironment().withProperty("spring.liquibase.contexts", "default,dev").withProperty("petlives.app-url", "https://prod.exemplo.com"))
        assertThrows(IllegalStateException::class.java) { guard.postProcessBeanFactory(DefaultListableBeanFactory()) }
        guard.setEnvironment(MockEnvironment().withProperty("spring.liquibase.contexts", "default,dev").withProperty("petlives.app-url", "http://localhost:5173"))
        assertDoesNotThrow { guard.postProcessBeanFactory(DefaultListableBeanFactory()) }
    }
}
