package com.carlosamaral.petlives.environment.domain

import java.math.BigDecimal
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

class EnvironmentRulesTest {
    private val config = EnvironmentIndexConfig(
        points = mapOf("ADEQUATE" to 2, "PARTIAL" to 1, "INADEQUATE" to 0, "NOT_APPLICABLE" to null),
        bands = listOf(IndexBand(BigDecimal(80), "Bom"), IndexBand(BigDecimal(50), "Regular"), IndexBand(BigDecimal(0), "Crítico")),
        minimumItemsForIndex = 8,
    )

    private fun ratings(adequate: Int = 0, partial: Int = 0, inadequate: Int = 0, na: Int = 0) =
        List(adequate) { "ADEQUATE" } + List(partial) { "PARTIAL" } + List(inadequate) { "INADEQUATE" } + List(na) { "NOT_APPLICABLE" }

    @Test
    fun `todos adequados dao 100 e faixa Bom`() {
        val r = EnvironmentRules.index(ratings(adequate = 8), config)!!
        assertEquals(BigDecimal("100.0"), r.score)
        assertEquals("Bom", r.band)
    }

    @Test
    fun `indice usa 100 vezes pontos sobre 2 vezes itens avaliados e ignora nao se aplica`() {
        // 5 adequados (10) + 2 parciais (2) + 1 inadequado (0) = 12 pontos / (2 * 8) = 75,0
        val r = EnvironmentRules.index(ratings(adequate = 5, partial = 2, inadequate = 1, na = 4), config)!!
        assertEquals(BigDecimal("75.0"), r.score)
        assertEquals("Regular", r.band)
    }

    @Test
    fun `abaixo de 50 e Critico e o limite inferior da faixa e inclusivo`() {
        assertEquals("Crítico", EnvironmentRules.index(ratings(adequate = 3, inadequate = 5), config)!!.band)
        assertEquals("Regular", EnvironmentRules.index(ratings(adequate = 4, inadequate = 4), config)!!.band) // 50,0
        assertEquals("Bom", EnvironmentRules.index(ratings(adequate = 8, partial = 0), config)!!.band)
    }

    @Test
    fun `arredonda para uma casa decimal`() {
        // 17 pontos de 18 itens avaliados -> 100*17/36 = 47,2222...
        val r = EnvironmentRules.index(ratings(adequate = 8, partial = 1, inadequate = 9), config)!!
        assertEquals(BigDecimal("47.2"), r.score)
    }

    @Test
    fun `sem itens avaliados suficientes nao ha indice`() {
        assertNull(EnvironmentRules.index(ratings(adequate = 7), config))
        assertNull(EnvironmentRules.index(ratings(adequate = 7, na = 10), config))
        assertNull(EnvironmentRules.index(emptyList(), config))
    }

    @Test
    fun `o minimo vem da configuracao`() {
        val low = config.copy(minimumItemsForIndex = 2)
        assertEquals(BigDecimal("50.0"), EnvironmentRules.index(ratings(adequate = 1, inadequate = 1), low)!!.score)
    }

    @Test
    fun `resumo conta por classificacao`() {
        val s = EnvironmentRules.summary(ratings(adequate = 3, partial = 2, inadequate = 1, na = 4))
        assertEquals(EnvironmentSummary(3, 2, 1, 4), s)
    }
}
