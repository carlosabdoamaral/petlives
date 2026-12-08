package com.carlosamaral.petlives.reports.domain

import java.math.BigDecimal
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/**
 * Formato da exportação G2 (contratos §8.4): separador `;`, decimal com vírgula, datas pt-BR, fim de linha CRLF.
 * Texto que começa com `=`, `+`, `-`, `@`, tabulação ou retorno de carro recebe `'` na frente (injeção de fórmula em planilhas).
 */
object Csv {
    const val SEPARATOR = ';'
    private const val EOL = "\r\n"
    /** Marca de ordem de bytes UTF-8: o Excel em português só reconhece os acentos com ela. */
    const val BOM = "﻿"

    private val DATE = DateTimeFormatter.ofPattern("dd/MM/yyyy")
    private val DATE_TIME = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm:ss")

    fun cell(value: Any?, zone: ZoneId): String = when (value) {
        null -> ""
        is BigDecimal -> value.stripTrailingZeros().toPlainString().replace('.', ',')
        is Number -> value.toString().replace('.', ',')
        is Boolean -> if (value) "sim" else "não"
        is Instant -> DATE_TIME.format(value.atZone(zone))
        is LocalDate -> DATE.format(value)
        else -> guard(value.toString())
    }

    private fun guard(text: String): String =
        if (text.isNotEmpty() && text[0] in "=+-@\t\r") "'$text" else text

    /** Aspas só quando preciso: separador, aspas, quebra de linha. */
    fun escape(text: String): String =
        if (text.any { it == SEPARATOR || it == '"' || it == '\n' || it == '\r' }) "\"" + text.replace("\"", "\"\"") + "\"" else text

    fun line(cells: List<String>): String = cells.joinToString(SEPARATOR.toString()) { escape(it) } + EOL

    fun document(headers: List<String>, rows: List<List<Any?>>, zone: ZoneId): String {
        val out = StringBuilder(BOM)
        out.append(line(headers))
        rows.forEach { row -> out.append(line(row.map { cell(it, zone) })) }
        return out.toString()
    }
}
