package com.carlosamaral.petlives.catalog.domain

import java.math.BigDecimal
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class CatalogRulesTest {
    @Test fun `codigo aceita letras, numeros, ponto, hifen e sublinhado`() {
        assertNull(CatalogRules.validateCode("TEMP-REF-01"))
        assertNull(CatalogRules.validateCode("a.b_c-1"))
        assertNotNull(CatalogRules.validateCode("x"))
        assertNotNull(CatalogRules.validateCode("com espaço"))
        assertNotNull(CatalogRules.validateCode("-comeca-mal"))
    }

    @Test fun `minimo nao pode passar do maximo`() {
        assertNull(CatalogRules.validateMinMax(BigDecimal("1"), BigDecimal("1")))
        assertNull(CatalogRules.validateMinMax(null, BigDecimal("1")))
        assertNotNull(CatalogRules.validateMinMax(BigDecimal("2"), BigDecimal("1")))
    }

    @Test fun `unidade segue o SI da grandeza (regra de ouro 8)`() {
        assertNull(CatalogRules.validateUnit("TEMPERATURE", "degC"))
        assertNotNull(CatalogRules.validateUnit("TEMPERATURE", "F"))
        assertNotNull(CatalogRules.validateUnit("WEIGHT", "g"))
        assertNull(CatalogRules.validateUnit("BCS", "pontos"))
        assertNull(CatalogRules.validateUnit(null, "x"))
    }

    @Test fun `grandeza desconhecida e recusada`() {
        assertNull(CatalogRules.validateQuantity("HEART_RATE"))
        assertNotNull(CatalogRules.validateQuantity("ALTURA"))
        assertNull(CatalogRules.validateQuantity(null))
    }

    @Test fun `params de regra de alerta so aceitam o vocabulario conhecido`() {
        assertTrue(CatalogRules.unknownParamKeys(listOf("operator", "threshold", "downgradeToOnContext")).isEmpty())
        val errors = CatalogRules.unknownParamKeys(listOf("operator", "inventada"))
        assertEquals(listOf("params.inventada"), errors.map { it.field })
    }
}
