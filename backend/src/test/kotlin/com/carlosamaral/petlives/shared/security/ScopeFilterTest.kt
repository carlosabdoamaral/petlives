package com.carlosamaral.petlives.shared.security

import java.util.UUID
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class ScopeFilterTest {
    private val a1 = UUID.randomUUID(); private val a2 = UUID.randomUUID(); private val tutor = UUID.randomUUID()
    private val c1 = UUID.randomUUID()

    @Test fun `administrador nao filtra`() {
        assertEquals("TRUE", ScopeService.addressFilter(Scope.Global, "a.address_id").sql)
        assertEquals("TRUE", ScopeService.animalFilter(Scope.Global, "a").sql)
    }

    @Test fun `escopo vazio nunca devolve linhas`() {
        val empty = Scope.Restricted(emptySet(), setOf(c1), null)
        assertEquals("FALSE", ScopeService.addressFilter(empty, "a.address_id").sql)
        assertEquals("FALSE", ScopeService.animalFilter(empty, "a").sql)
        assertEquals("FALSE", ScopeService.animalFilter(Scope.Restricted(emptySet(), emptySet(), tutor), "a").sql)
    }

    @Test fun `escopo restrito filtra por enderecos efetivos`() {
        val f = ScopeService.addressFilter(Scope.Restricted(setOf(a1, a2), setOf(c1), null), "x.address_id", "ids")
        assertEquals("x.address_id IN (:ids)", f.sql)
        assertEquals(setOf(a1, a2), f.params["ids"])
    }

    @Test fun `tutor tambem filtra pelo proprio tutor_id`() {
        val f = ScopeService.animalFilter(Scope.Restricted(setOf(a1), setOf(c1), tutor), "a")
        assertTrue(f.sql.contains("a.address_id IN (:scopeAddressIds)") && f.sql.contains("a.tutor_id = :scopeTutorId"))
        assertEquals(tutor, f.params["scopeTutorId"])
        val vet = ScopeService.animalFilter(Scope.Restricted(setOf(a1), setOf(c1), null), "a")
        assertTrue(!vet.sql.contains("tutor_id"))
    }
}
