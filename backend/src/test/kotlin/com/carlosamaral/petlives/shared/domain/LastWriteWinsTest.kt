package com.carlosamaral.petlives.shared.domain

import java.math.BigDecimal
import java.time.Instant
import java.util.UUID
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class LastWriteWinsTest {
    private val at = Instant.parse("2026-09-30T12:14:00Z")
    private val author = UUID.randomUUID()

    private fun fv(v: Long) = FieldVersion(v, at, author)

    @Test
    fun `aplica campo cuja versao nao passou da base`() {
        val result = LastWriteWins.resolve(
            serverValues = mapOf("name" to "Thor", "phone" to "1"),
            fieldVersions = mapOf("name" to fv(3)),
            baseVersion = 3,
            changes = mapOf("name" to "Thor II"),
        )
        assertEquals(mapOf("name" to "Thor II"), result.applied)
        assertTrue(result.conflicts.isEmpty())
    }

    @Test
    fun `detecta conflito quando o campo mudou depois da base e o valor difere`() {
        val result = LastWriteWins.resolve(
            serverValues = mapOf("name" to "Servidor"),
            fieldVersions = mapOf("name" to fv(7)),
            baseVersion = 5,
            changes = mapOf("name" to "Cliente"),
        )
        assertTrue(result.applied.isEmpty())
        assertEquals(1, result.conflicts.size)
        val c = result.conflicts.single()
        assertEquals("name", c.field)
        assertEquals("Servidor", c.serverValue)
        assertEquals("Cliente", c.clientValue)
        assertEquals(7L, c.serverFieldVersion)
    }

    @Test
    fun `baseVersion antiga em campo que nao mudou nao conflita`() {
        val result = LastWriteWins.resolve(
            serverValues = mapOf("name" to "A", "phone" to "1"),
            fieldVersions = mapOf("name" to fv(9)),
            baseVersion = 2,
            changes = mapOf("phone" to "2"),
        )
        assertEquals(mapOf("phone" to "2"), result.applied)
        assertTrue(result.conflicts.isEmpty())
    }

    @Test
    fun `valor igual ao do servidor nao e conflito nem escrita`() {
        val result = LastWriteWins.resolve(
            serverValues = mapOf("weight" to BigDecimal("32.10")),
            fieldVersions = mapOf("weight" to fv(8)),
            baseVersion = 1,
            changes = mapOf("weight" to 32.1),
        )
        assertTrue(result.applied.isEmpty())
        assertTrue(result.conflicts.isEmpty())
        assertEquals(setOf("weight"), result.unchanged)
    }

    @Test
    fun `campo sem entrada em field_versions vale versao 1`() {
        val ok = LastWriteWins.resolve(mapOf("name" to "A"), emptyMap(), baseVersion = 1, changes = mapOf("name" to "B"))
        assertEquals(mapOf("name" to "B"), ok.applied)
    }

    @Test
    fun `aplica parte e reporta conflito apenas dos campos em disputa`() {
        val result = LastWriteWins.resolve(
            serverValues = mapOf("name" to "A", "email" to null),
            fieldVersions = mapOf("name" to fv(4)),
            baseVersion = 3,
            changes = mapOf("name" to "B", "email" to "x@y.z"),
        )
        assertEquals(mapOf("email" to "x@y.z"), result.applied)
        assertEquals(listOf("name"), result.conflicts.map { it.field })
    }

    @Test
    fun `carimba campos aplicados com a nova versao da linha`() {
        val stamped = LastWriteWins.stamp(mapOf("name" to fv(2)), listOf("phone"), 8, at, author)
        assertEquals(2L, stamped.getValue("name").v)
        assertEquals(8L, stamped.getValue("phone").v)
    }

    @Test
    fun `igualdade tolera tipos numericos e trata nulos`() {
        assertTrue(LastWriteWins.sameValue(1, 1.0))
        assertTrue(LastWriteWins.sameValue(null, null))
        assertEquals(false, LastWriteWins.sameValue(null, ""))
    }
}
