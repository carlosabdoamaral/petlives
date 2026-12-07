package com.carlosamaral.petlives.sync.adapter

import com.carlosamaral.petlives.registry.application.TutorSpecs
import com.carlosamaral.petlives.shared.domain.FieldVersion
import com.carlosamaral.petlives.shared.persistence.CadastroRow
import com.carlosamaral.petlives.sync.adapter.registry.LwwPlanner
import java.time.Instant
import java.util.UUID
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import tools.jackson.databind.ObjectMapper

class LwwPlannerTest {
    private val mapper = ObjectMapper()
    private val other = UUID.randomUUID()

    private fun row(nameVersion: Long, phoneVersion: Long) = CadastroRow(
        UUID.randomUUID(), 5,
        mapOf("name" to FieldVersion(nameVersion, Instant.now(), other), "phone" to FieldVersion(phoneVersion, Instant.now(), other)),
        mapOf("name" to "Servidor", "phone" to "(48) 99999-0000", "email" to null), false,
    )

    @Test
    fun `campo alterado no servidor depois da base vira conflito e os demais seguem`() {
        val payload = mapper.readTree("""{"name":"Cliente","phone":"(48) 98888-1111"}""")
        val plan = LwwPlanner.plan(TutorSpecs.fields, row(nameVersion = 4, phoneVersion = 2), payload, listOf("name", "phone"), 3, mapper)
        assertEquals(listOf("name"), plan.conflicts.map { it.field })
        assertEquals("Servidor", plan.conflicts.single().serverValue)
        assertEquals(other, plan.conflicts.single().serverUserId)
        assertTrue(plan.hasWork)
        assertFalse(plan.patchBody.has("name"))
        assertEquals("(48) 98888-1111", plan.patchBody.get("phone").stringValue())
        assertEquals(3, plan.patchBody.get("baseVersion").asInt())
    }

    @Test
    fun `mesmo valor do servidor nao e conflito`() {
        val payload = mapper.readTree("""{"name":"Servidor"}""")
        val plan = LwwPlanner.plan(TutorSpecs.fields, row(nameVersion = 4, phoneVersion = 2), payload, listOf("name"), 3, mapper)
        assertTrue(plan.conflicts.isEmpty())
    }

    @Test
    fun `so changedFields entram no plano`() {
        val payload = mapper.readTree("""{"name":"Cliente","phone":"(48) 98888-1111"}""")
        val plan = LwwPlanner.plan(TutorSpecs.fields, row(nameVersion = 1, phoneVersion = 1), payload, listOf("phone"), 3, mapper)
        assertTrue(plan.conflicts.isEmpty())
        assertFalse(plan.patchBody.has("name"))
    }
}
