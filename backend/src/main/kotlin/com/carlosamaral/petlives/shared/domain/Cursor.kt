package com.carlosamaral.petlives.shared.domain

import java.util.Base64

/** Resposta de toda listagem (ADR-008). */
data class Page<T>(val items: List<T>, val nextCursor: String?, val totalCount: Long) {
    fun <R> map(transform: (T) -> R): Page<R> = Page(items.map(transform), nextCursor, totalCount)
}

/** Posição de uma página por chave composta: valor de ordenação + id, amarrada ao critério de ordenação. */
data class CursorKey(val sort: String, val value: String?, val id: String)

class InvalidCursorException(message: String) : RuntimeException(message)

/** Cursor opaco (ADR-008): Base64 URL de `v1 US sort US (N|V) US valor US id`. O cliente nunca interpreta o conteúdo. */
object CursorCodec {
    private const val SEP = '\u001F'
    private const val VERSION = "v1"

    fun encode(key: CursorKey): String {
        val raw = listOf(VERSION, key.sort, if (key.value == null) "N" else "V", key.value ?: "", key.id).joinToString(SEP.toString())
        return Base64.getUrlEncoder().withoutPadding().encodeToString(raw.toByteArray(Charsets.UTF_8))
    }

    fun decode(cursor: String): CursorKey {
        val raw = try {
            String(Base64.getUrlDecoder().decode(cursor), Charsets.UTF_8)
        } catch (e: IllegalArgumentException) {
            throw InvalidCursorException("Cursor inválido.")
        }
        val parts = raw.split(SEP)
        if (parts.size != 5 || parts[0] != VERSION || (parts[2] != "N" && parts[2] != "V") || parts[4].isEmpty()) {
            throw InvalidCursorException("Cursor inválido.")
        }
        return CursorKey(sort = parts[1], value = if (parts[2] == "N") null else parts[3], id = parts[4])
    }
}

/** Parâmetros comuns de listagem: `cursor`, `limit` (padrão 20, máx. 100), `sort`. */
data class PageRequest(val cursor: String?, val limit: Int, val sort: String?) {
    companion object {
        const val DEFAULT_LIMIT = 20
        const val MAX_LIMIT = 100

        fun of(cursor: String?, limit: Int?, sort: String?): PageRequest =
            PageRequest(cursor?.takeIf { it.isNotBlank() }, (limit ?: DEFAULT_LIMIT).coerceIn(1, MAX_LIMIT), sort?.takeIf { it.isNotBlank() })
    }
}
