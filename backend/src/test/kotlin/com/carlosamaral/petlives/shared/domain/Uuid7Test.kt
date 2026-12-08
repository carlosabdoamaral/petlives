package com.carlosamaral.petlives.shared.domain

import java.util.UUID
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class Uuid7Test {
    @Test
    fun `gera uuid versao 7 com variante RFC e timestamp embutido`() {
        val before = System.currentTimeMillis()
        val uuid = Uuid7.generate()
        assertEquals(7, uuid.version())
        assertEquals(2, uuid.variant())
        assertTrue(Uuid7.timestampMillis(uuid) in before..(System.currentTimeMillis() + 5000))
        assertTrue(Uuid7.isV7(uuid))
    }

    @Test
    fun `ids gerados em sequencia sao unicos e ordenados no tempo`() {
        val ids = (1..5000).map { Uuid7.generate() }
        assertEquals(ids.size, ids.toSet().size)
        val millis = ids.map { Uuid7.timestampMillis(it) }
        assertEquals(millis.sorted(), millis)
        // Dentro do mesmo milissegundo a ordem lexicografica do texto acompanha a geracao.
        assertEquals(ids.map { it.toString() }.sorted(), ids.map { it.toString() })
    }

    @Test
    fun `valida id enviado pelo cliente`() {
        assertTrue(ClientIds.isValid(Uuid7.generate().toString()))
        assertTrue(ClientIds.isValid(UUID.randomUUID().toString().uppercase()))
        assertFalse(ClientIds.isValid(null))
        assertFalse(ClientIds.isValid(""))
        assertFalse(ClientIds.isValid("nao-e-uuid"))
        assertFalse(ClientIds.isValid("00000000-0000-0000-0000-000000000000"))
        assertFalse(ClientIds.isValid("0192f0c2-7b5a-7c3e-1a2b-3c4d5e6f7a8b"), "variante invalida")
        assertFalse(ClientIds.isValid(" ${UUID.randomUUID()}"))
        assertNull(ClientIds.parseOrNull("xyz"))
        val id = Uuid7.generate()
        assertEquals(id, ClientIds.parseOrNull(id.toString()))
    }
}
