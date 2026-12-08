package com.carlosamaral.petlives.organization.domain

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class OrgRulesTest {
    @Test fun `CNPJ tem 14 digitos e CPF 11`() {
        assertTrue(OrgRules.validateDocument("CNPJ", "12345678000199").isEmpty())
        assertEquals("documentNumber", OrgRules.validateDocument("CNPJ", "123").single().field)
        assertTrue(OrgRules.validateDocument("CPF", "12345678901").isEmpty())
        assertEquals(1, OrgRules.validateDocument("CPF", "1234567890").size)
        assertTrue(OrgRules.validateDocument("OTHER", "QUALQUER-1").isEmpty())
        assertTrue(OrgRules.validateDocument(null, null).isEmpty())
    }

    @Test fun `tipo e numero do documento andam juntos`() {
        assertEquals("documentType", OrgRules.validateDocument(null, "123").single().field)
        assertEquals("documentNumber", OrgRules.validateDocument("CNPJ", null).single().field)
    }

    @Test fun `normaliza so digitos para CNPJ e CPF`() {
        assertEquals("12345678000199", OrgRules.normalizeDocument("12.345.678/0001-99", "CNPJ"))
        assertEquals("AB-1", OrgRules.normalizeDocument(" AB-1 ", "OTHER"))
    }

    @Test fun `UF e CEP so sao exigidos para o Brasil`() {
        assertTrue(OrgRules.validateAddress("BR", "SC", "88701-000").isEmpty())
        assertTrue(OrgRules.validateAddress("BR", "SC", "88701000").isEmpty())
        assertEquals("state", OrgRules.validateAddress("BR", "XX", null).single().field)
        assertEquals("postalCode", OrgRules.validateAddress("BR", "SC", "8870-000").single().field)
        assertTrue(OrgRules.validateAddress("AR", "Cordoba", "X5000").isEmpty())
        assertEquals(27, OrgRules.UFS.size)
    }
}
