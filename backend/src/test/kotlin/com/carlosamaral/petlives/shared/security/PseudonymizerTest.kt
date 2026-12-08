package com.carlosamaral.petlives.shared.security

import com.carlosamaral.petlives.shared.config.PetlivesProperties
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class PseudonymizerTest {
    private fun props(salt: String) = PetlivesProperties(jwtSecret = "x", pseudonymizationSalt = salt)

    @Test
    fun `salt curto derruba a subida com mensagem clara`() {
        val e = assertThrows(IllegalStateException::class.java) { Pseudonymizer(props("petlives")) }
        assertTrue(e.message!!.contains("PSEUDONYMIZATION_SALT") && e.message!!.contains("openssl rand -hex 32"))
        assertThrows(IllegalStateException::class.java) { Pseudonymizer(props("a".repeat(31))) }
    }

    @Test
    fun `salt de 32 caracteres ou mais e aceito e o hash depende do salt`() {
        val a = Pseudonymizer(props("a".repeat(32)))
        val b = Pseudonymizer(props("b".repeat(64)))
        assertEquals(64, a.hash("x@y.com").length)
        assertEquals(a.hash("x@y.com"), a.hash("x@y.com"))
        assertNotEquals(a.hash("x@y.com"), b.hash("x@y.com"))
    }
}
