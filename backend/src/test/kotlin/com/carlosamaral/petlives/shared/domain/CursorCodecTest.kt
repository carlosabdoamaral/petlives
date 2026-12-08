package com.carlosamaral.petlives.shared.domain

import java.util.Base64
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Test

class CursorCodecTest {
    @Test
    fun `codifica e decodifica ida e volta`() {
        val key = CursorKey("-updatedAt", "2026-09-30 11:52:00.123456+00", "0192f0c2-7b5a-7c3e-9a2b-3c4d5e6f7a8b")
        val cursor = CursorCodec.encode(key)
        assertEquals(key, CursorCodec.decode(cursor))
    }

    @Test
    fun `preserva acentos e valor nulo`() {
        val key = CursorKey("name", "Ção ã", "1")
        assertEquals(key, CursorCodec.decode(CursorCodec.encode(key)))
        assertNull(CursorCodec.decode(CursorCodec.encode(CursorKey("name", null, "1"))).value)
    }

    @Test
    fun `cursor e opaco e seguro para URL`() {
        val cursor = CursorCodec.encode(CursorKey("name", "a b/c+d", "x"))
        assertEquals(cursor, cursor.filter { it.isLetterOrDigit() || it == '-' || it == '_' })
    }

    @Test
    fun `rejeita cursor adulterado ou mal formado`() {
        listOf("", "!!!", "abc", Base64.getUrlEncoder().encodeToString("v2\u001Fa\u001FV\u001Fb\u001Fc".toByteArray()),
            Base64.getUrlEncoder().encodeToString("lixo".toByteArray())).forEach {
            assertThrows(InvalidCursorException::class.java) { CursorCodec.decode(it) }
        }
    }

    @Test
    fun `limite e normalizado entre 1 e 100 com padrao 20`() {
        assertEquals(20, PageRequest.of(null, null, null).limit)
        assertEquals(100, PageRequest.of(null, 5000, null).limit)
        assertEquals(1, PageRequest.of(null, 0, null).limit)
        assertNull(PageRequest.of("  ", 10, " ").cursor)
    }
}
