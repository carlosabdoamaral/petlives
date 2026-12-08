package com.carlosamaral.petlives.registry.domain

import java.time.LocalDate
import java.util.UUID
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class GenealogyRulesTest {
    private val species = UUID.randomUUID()
    private val animal = UUID.randomUUID()
    private val today = LocalDate.of(2026, 6, 1)
    private fun parent(sex: String, species: UUID = this.species, born: LocalDate? = today.minusYears(8)) = ParentInfo(UUID.randomUUID(), sex, species, born)
    private fun codes(vararg p: ParentInfo?, birth: LocalDate? = today.minusYears(1), motherAnc: Set<UUID> = emptySet(), fatherAnc: Set<UUID> = emptySet()) =
        GenealogyRules.validate(animal, species, birth, p.getOrNull(0), p.getOrNull(1), motherAnc, fatherAnc).map { it.code }

    @Test fun `pais coerentes nao geram erro`() = assertTrue(codes(parent("FEMALE"), parent("MALE")).isEmpty())

    @Test fun `mae precisa ser femea e pai macho`() {
        assertEquals(listOf("MOTHER_NOT_FEMALE"), codes(parent("MALE"), null))
        assertEquals(listOf("MOTHER_NOT_FEMALE"), codes(parent("UNKNOWN"), null))
        assertEquals(listOf("FATHER_NOT_MALE"), codes(null, parent("FEMALE")))
    }

    @Test fun `especie diferente e recusada`() = assertEquals(listOf("SPECIES_MISMATCH"), codes(parent("FEMALE", species = UUID.randomUUID()), null))

    @Test fun `nascer antes do ascendente e recusado, mesma data e sem data nao`() {
        assertEquals(listOf("BIRTH_BEFORE_PARENT"), codes(parent("FEMALE", born = today), null))
        assertTrue(codes(parent("FEMALE", born = today.minusYears(1)), null).isEmpty())
        assertTrue(codes(parent("FEMALE", born = null), null).isEmpty())
        assertTrue(codes(parent("FEMALE", born = today), null, birth = null).isEmpty())
    }

    @Test fun `animal nao pode ser ascendente de si mesmo nem de um ascendente seu`() {
        val self = ParentInfo(animal, "FEMALE", species, today.minusYears(8))
        assertTrue("SELF_ANCESTOR" in codes(self, null))
        val mother = parent("FEMALE")
        assertEquals(listOf("SELF_ANCESTOR"), codes(mother, null, motherAnc = setOf(mother.id, animal)))
        assertTrue(codes(mother, null, motherAnc = setOf(mother.id)).isEmpty())
    }

    @Test fun `erros apontam o campo do ascendente`() {
        val errors = GenealogyRules.validate(animal, species, null, parent("MALE"), parent("FEMALE"))
        assertEquals(setOf("motherId", "fatherId"), errors.map { it.field }.toSet())
    }
}

class IdentifierRulesTest {
    @Test fun `microchip e SISBOV exigem 15 digitos e tolera espacos`() {
        assertEquals("123456789012345", IdentifierRules.normalize("MICROCHIP", " 123 456 789 012 345 ", "v").first)
        assertEquals("INVALID_FORMAT", IdentifierRules.normalize("MICROCHIP", "12345", "v").second!!.code)
        assertEquals("INVALID_FORMAT", IdentifierRules.normalize("SISBOV", "12345678901234a", "v").second!!.code)
    }

    @Test fun `outros tipos aceitam texto livre ate 60 caracteres`() {
        assertEquals("BR-001", IdentifierRules.normalize("EAR_TAG", " BR-001 ", "v").first)
        assertEquals("INVALID_FORMAT", IdentifierRules.normalize("NAME", "x".repeat(61), "v").second!!.code)
        assertEquals("REQUIRED", IdentifierRules.normalize("NAME", "  ", "v").second!!.code)
    }
}

class AgeRulesTest {
    private val today = LocalDate.of(2026, 6, 15)
    @Test fun `idade em meses completos`() {
        assertEquals(26, AgeRules.ageMonths(LocalDate.of(2024, 4, 15), today))
        assertEquals(25, AgeRules.ageMonths(LocalDate.of(2024, 4, 16), today))
        assertEquals(0, AgeRules.ageMonths(today, today))
    }
    @Test fun `sem data ou com data futura nao ha idade`() {
        assertNull(AgeRules.ageMonths(null, today))
        assertNull(AgeRules.ageMonths(today.plusDays(1), today))
    }
}
