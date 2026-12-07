package com.carlosamaral.petlives.reports.domain

import java.math.BigDecimal
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class CsvTest {
    private val zone = ZoneId.of("America/Sao_Paulo")

    @Test
    fun `decimal usa virgula e sem zeros a direita, booleano e data em pt-BR`() {
        assertEquals("38,5", Csv.cell(BigDecimal("38.500"), zone))
        assertEquals("7", Csv.cell(BigDecimal("7.000"), zone))
        assertEquals("-0,5", Csv.cell(BigDecimal("-0.5"), zone))
        assertEquals("sim", Csv.cell(true, zone))
        assertEquals("não", Csv.cell(false, zone))
        assertEquals("07/12/2026", Csv.cell(LocalDate.of(2026, 12, 7), zone))
        assertEquals("07/12/2026 09:30:00", Csv.cell(Instant.parse("2026-12-07T12:30:00Z"), zone))
        assertEquals("", Csv.cell(null, zone))
    }

    @Test
    fun `texto com separador, aspas ou quebra de linha vai entre aspas`() {
        assertEquals("a;b\r\n", Csv.line(listOf("a", "b")))
        assertEquals("\"a;b\";c\r\n", Csv.line(listOf("a;b", "c")))
        assertEquals("\"diz \"\"oi\"\"\"\r\n", Csv.line(listOf("diz \"oi\"")))
        assertEquals("\"l1\nl2\"\r\n", Csv.line(listOf("l1\nl2")))
    }

    @Test
    fun `texto que parece formula e neutralizado e numero negativo nao`() {
        assertEquals("'=SOMA(A1)", Csv.cell("=SOMA(A1)", zone))
        assertEquals("'@x", Csv.cell("@x", zone))
        assertEquals("'-cmd", Csv.cell("-cmd", zone))
        assertEquals("-3", Csv.cell(-3, zone))
    }

    @Test
    fun `documento comeca com BOM e cabecalho e termina cada linha com CRLF`() {
        val doc = Csv.document(listOf("id", "valor"), listOf(listOf("x", BigDecimal("1.5")), listOf("y", null)), zone)
        assertTrue(doc.startsWith(Csv.BOM + "id;valor\r\n"))
        assertEquals(listOf("x;1,5", "y;"), doc.removePrefix(Csv.BOM).split("\r\n").drop(1).filter { it.isNotEmpty() })
    }
}
