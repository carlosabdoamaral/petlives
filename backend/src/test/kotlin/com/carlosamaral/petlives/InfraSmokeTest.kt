package com.carlosamaral.petlives

import com.carlosamaral.petlives.support.AbstractIntegrationTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.jdbc.core.JdbcTemplate

class InfraSmokeTest : AbstractIntegrationTest() {
    @Autowired lateinit var jt: JdbcTemplate

    private fun count(table: String) = jt.queryForObject("SELECT count(*) FROM $table", Long::class.java)

    // Contagens mínimas: o contexto é compartilhado e outros testes criam linhas nos catálogos.
    private fun assertAtLeast(min: Long, actual: Long?) = assertTrue(actual!! >= min, "esperado >= $min mas foi $actual")

    @Test
    fun `seed do catalogo carregado conforme a semente`() {
        assertAtLeast(9L, count("species"))
        assertAtLeast(63L, count("breed"))
        assertAtLeast(93L, count("reference_range"))
        assertAtLeast(21L, count("hard_limit"))
        assertAtLeast(106L, count("alert_rule"))
        assertAtLeast(29L, count("vaccine"))
        assertAtLeast(13L, count("dismiss_reason"))
        assertAtLeast(19L, count("food"))
        assertEquals("0.1.0", jt.queryForObject("SELECT seed_version FROM catalog_version", String::class.java))
        // O gatilho de versão é por comando: a carga inteira não pode ter somado uma versão por linha (centenas).
        // O contexto é compartilhado e outros testes editam catálogos, então só há limite superior frouxo.
        val versao = jt.queryForObject("SELECT current_version FROM catalog_version", Long::class.java)!!
        assertTrue(versao in 2L..100L, "versão do catálogo fora do esperado: $versao")
    }

    @Test
    fun `gatilho de sincronizacao preenche colunas do servidor`() {
        val seq = jt.queryForObject("SELECT server_seq FROM species WHERE code = 'DOG'", Long::class.java)!!
        assert(seq > 0)
    }
}
