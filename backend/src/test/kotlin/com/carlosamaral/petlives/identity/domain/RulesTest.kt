package com.carlosamaral.petlives.identity.domain

import com.carlosamaral.petlives.shared.domain.Profile
import java.time.Instant
import java.util.UUID
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class LinkRulesTest {
    private val c1 = UUID.randomUUID(); private val c2 = UUID.randomUUID()
    private val a1 = UUID.randomUUID(); private val a2 = UUID.randomUUID()
    private fun codes(errors: List<com.carlosamaral.petlives.shared.domain.FieldError>) = errors.map { "${it.field}:${it.code}" }

    @Test fun `admin nao tem vinculos`() {
        assertTrue(LinkRules.validate(Profile.ADMIN, emptySet(), emptyMap()).isEmpty())
        assertEquals(listOf("companyIds:NOT_ALLOWED"), codes(LinkRules.validate(Profile.ADMIN, setOf(c1), emptyMap())))
    }

    @Test fun `veterinario precisa de empresa e endereco e pode ter varias empresas`() {
        assertEquals(listOf("companyIds:REQUIRED", "addressIds:REQUIRED"), codes(LinkRules.validate(Profile.VET, emptySet(), emptyMap())))
        assertTrue(LinkRules.validate(Profile.VET, setOf(c1, c2), mapOf(a1 to c1, a2 to c2)).isEmpty())
    }

    @Test fun `observador e tutor exigem exatamente uma empresa`() {
        assertTrue("companyIds:EXACTLY_ONE" in codes(LinkRules.validate(Profile.OBSERVER, setOf(c1, c2), mapOf(a1 to c1))))
        assertTrue(LinkRules.validate(Profile.OBSERVER, setOf(c1), mapOf(a1 to c1)).isEmpty())
    }

    @Test fun `endereco precisa pertencer a uma empresa informada e existir`() {
        assertTrue("addressIds:COMPANY_MISMATCH" in codes(LinkRules.validate(Profile.VET, setOf(c1), mapOf(a1 to c2))))
        assertTrue("addressIds:NOT_FOUND" in codes(LinkRules.validate(Profile.VET, setOf(c1), mapOf(a1 to null))))
        assertTrue("companyIds:NOT_FOUND" in codes(LinkRules.validate(Profile.VET, setOf(c1), mapOf(a1 to c1), unknownCompanyIds = setOf(c1))))
    }

    @Test fun `tutor exige tutor da mesma empresa e os demais perfis nao aceitam tutor`() {
        val t = UUID.randomUUID()
        assertTrue("tutorId:REQUIRED" in codes(LinkRules.validate(Profile.TUTOR, setOf(c1), mapOf(a1 to c1))))
        assertTrue("tutorId:NOT_FOUND" in codes(LinkRules.validate(Profile.TUTOR, setOf(c1), mapOf(a1 to c1), tutorId = t)))
        assertTrue("tutorId:COMPANY_MISMATCH" in codes(LinkRules.validate(Profile.TUTOR, setOf(c1), mapOf(a1 to c1), tutorId = t, tutorCompanyId = c2)))
        assertTrue(LinkRules.validate(Profile.TUTOR, setOf(c1), mapOf(a1 to c1), tutorId = t, tutorCompanyId = c1).isEmpty())
        assertTrue("tutorId:NOT_ALLOWED" in codes(LinkRules.validate(Profile.VET, setOf(c1), mapOf(a1 to c1), tutorId = t)))
    }
}

class PasswordPolicyTest {
    @Test fun `exige 10 caracteres com letras e numeros`() {
        assertTrue(PasswordPolicy.violations("Senha12345").isEmpty())
        assertEquals(1, PasswordPolicy.violations("Curta1a").size)
        assertTrue(PasswordPolicy.violations("somenteletras").isNotEmpty())
        assertTrue(PasswordPolicy.violations("1234567890").isNotEmpty())
        assertTrue(PasswordPolicy.violations(null).isNotEmpty())
    }
}

class LockoutPolicyTest {
    private val now = Instant.parse("2026-01-01T12:00:00Z")

    @Test fun `quinta falha aciona o bloqueio e zera o contador`() {
        assertFalse(LockoutPolicy.triggersLock(3))
        assertTrue(LockoutPolicy.triggersLock(4))
        assertEquals(4, LockoutPolicy.failuresAfter(3))
        assertEquals(0, LockoutPolicy.failuresAfter(4))
    }

    @Test fun `bloqueio vale por 15 minutos`() {
        val until = now.plus(LockoutPolicy.LOCK_DURATION)
        assertEquals(15 * 60, LockoutPolicy.LOCK_DURATION.seconds)
        assertTrue(LockoutPolicy.isLocked(until, now))
        assertFalse(LockoutPolicy.isLocked(until, until.plusSeconds(1)))
        assertFalse(LockoutPolicy.isLocked(null, now))
    }
}
