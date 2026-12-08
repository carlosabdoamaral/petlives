package com.carlosamaral.petlives.audit

import com.carlosamaral.petlives.support.AbstractIntegrationTest
import java.util.UUID
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** L1: consulta do log de auditoria (contratos §5.5). */
class AuditQueryIntegrationTest : AbstractIntegrationTest() {

    private fun setup(): Triple<UUID, UUID, com.carlosamaral.petlives.support.TestUser> {
        val c = fx.company(); val a = fx.address(c)
        val vet = fx.vet(listOf(c), listOf(a))
        val animal = fx.animal(a)
        patch("/api/web/v1/animals/$animal", vet, mapOf("baseVersion" to 1, "name" to "Auditado ${fx.next()}")).expect(200)
        return Triple(animal, a, vet)
    }

    @Test
    fun `filtra por entidade e id, mais recentes primeiro`() {
        val (animal, _, vet) = setup()
        val r = get("/api/admin/v1/audit-log?entity=animal&entityId=$animal", fx.admin()).expect(200)
        assertTrue(r["items"].size() >= 1)
        val first = r["items"][0]
        assertEquals("UPDATE", first["action"].stringValue())
        assertEquals("animal", first["entity"].stringValue())
        assertEquals(animal.toString(), first["entityId"].stringValue())
        assertEquals(vet.id.toString(), first["actor"]["id"].stringValue())
        val times = r["items"].map { it["occurredAt"].stringValue() }
        assertEquals(times.sortedDescending(), times)
    }

    @Test
    fun `filtra por ator, acao, endereco e periodo`() {
        val (animal, address, vet) = setup()
        val admin = fx.admin()
        val byActor = get("/api/admin/v1/audit-log?actorUserId=${vet.id}&action=UPDATE", admin).expect(200)
        assertTrue(byActor["items"].all { it["action"].stringValue() == "UPDATE" && it["actor"]["id"].stringValue() == vet.id.toString() })
        assertTrue(byActor["items"].any { it["entityId"].stringValue() == animal.toString() })
        val byAddress = get("/api/admin/v1/audit-log?addressId=$address", admin).expect(200)
        assertTrue(byAddress["items"].size() >= 1)
        val future = java.time.Instant.now().plusSeconds(3600)
        assertEquals(0, get("/api/admin/v1/audit-log?from=$future", admin).expect(200)["items"].size())
        val past = java.time.Instant.now().minusSeconds(3600)
        assertTrue(get("/api/admin/v1/audit-log?from=$past&to=$future&entityId=$animal", admin).expect(200)["items"].size() >= 1)
    }

    @Test
    fun `paginacao por cursor nao repete itens`() {
        val (animal, _, vet) = setup()
        patch("/api/web/v1/animals/$animal", vet, mapOf("baseVersion" to 2, "name" to "Auditado de novo ${fx.next()}")).expect(200)
        val admin = fx.admin()
        val p1 = get("/api/admin/v1/audit-log?entityId=$animal&limit=1", admin).expect(200)
        assertEquals(1, p1["items"].size())
        val cursor = p1["nextCursor"]
        assertTrue(cursor != null && !cursor.isNull)
        val p2 = get("/api/admin/v1/audit-log?entityId=$animal&limit=1&cursor=${cursor.stringValue()}", admin).expect(200)
        assertTrue(p2["items"][0]["id"].asLong() != p1["items"][0]["id"].asLong())
    }

    @Test
    fun `so administrador consulta e parametros invalidos viram 400`() {
        val (_, _, vet) = setup()
        get("/api/admin/v1/audit-log", vet).expectProblem(403, "forbidden")
        get("/api/admin/v1/audit-log").expect(401)
        get("/api/admin/v1/audit-log?action=BANANA", fx.admin()).expect(400)
        get("/api/admin/v1/audit-log?from=ontem", fx.admin()).expect(400)
    }
}
