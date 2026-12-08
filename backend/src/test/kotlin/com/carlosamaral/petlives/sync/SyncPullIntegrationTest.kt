package com.carlosamaral.petlives.sync

import com.carlosamaral.petlives.support.AbstractIntegrationTest
import com.carlosamaral.petlives.support.Resp
import com.carlosamaral.petlives.support.TestUser
import java.util.UUID
import javax.sql.DataSource
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired

/** Y3: pull por cursor (contratos §9.3), perfis, tombstones de saída de escopo e segurança de txid (ADR-012). */
class SyncPullIntegrationTest : AbstractIntegrationTest() {
    @Autowired lateinit var dataSource: DataSource

    private val mobile = mapOf("X-Device-Platform" to "ANDROID", "X-Device-Id" to "device-pull")
    private val tutorName = "Tutor Sigiloso Pull"

    private class World(val company: UUID, val a1: UUID, val a2: UUID, val tutor: UUID, val animal: UUID, val vet: TestUser)

    private fun world(): World {
        val c = fx.company(); val a1 = fx.address(c); val a2 = fx.address(c)
        val tutor = fx.tutor(c, name = tutorName, phone = "(48) 91234-5678", email = fx.email("sigilo"))
        val animal = fx.animal(a1, tutor, name = "Pull ${fx.next()}")
        return World(c, a1, a2, tutor, animal, fx.vet(listOf(c), listOf(a1, a2)))
    }

    private fun pull(user: TestUser, cursor: Long = 0, limit: Int? = null): Resp =
        get("/api/mobile/v1/sync/pull?cursor=$cursor" + (limit?.let { "&limit=$it" } ?: ""), user, mobile).expect(200)

    private fun rows(r: Resp, entity: String, op: String? = null) =
        r["changes"].filter { it["entity"].stringValue() == entity && (op == null || it["op"].stringValue() == op) }

    private fun ids(r: Resp, entity: String, op: String? = null) = rows(r, entity, op).map { it["id"].stringValue() }

    @Test
    fun `veterinario recebe empresa, enderecos, animal e tutor do escopo`() {
        val w = world()
        val r = pull(w.vet)
        assertTrue(w.company.toString() in ids(r, "company"))
        assertTrue(ids(r, "address").containsAll(listOf(w.a1.toString(), w.a2.toString())))
        assertTrue(w.animal.toString() in ids(r, "animal"))
        val tutor = rows(r, "tutor").single { it["id"].stringValue() == w.tutor.toString() }
        assertEquals(tutorName, tutor["data"]["name"].stringValue())
        assertTrue(r["nextCursor"].asLong() > 0)
        assertFalse(r["hasMore"].booleanValue())
        assertNotNull(r["serverTime"])
        assertTrue(r["catalogVersion"].asLong() >= 0)
        // ordem crescente de server_seq
        val seqs = r["changes"].map { it["serverSeq"].asLong() }
        assertEquals(seqs.sorted(), seqs)
    }

    @Test
    fun `nada de outra empresa aparece no pull`() {
        val w = world()
        val foreign = fx.animal(fx.address(fx.company()))
        assertFalse(foreign.toString() in ids(pull(w.vet), "animal"))
    }

    @Test
    fun `observador recebe o animal sem tutor e nunca dado pessoal`() {
        val w = world()
        val observer = fx.observer(listOf(w.company), listOf(w.a1, w.a2))
        val r = pull(observer)
        val animal = rows(r, "animal").single { it["id"].stringValue() == w.animal.toString() }
        assertTrue(animal["data"]["tutor"].isNull)
        assertTrue(animal["data"]["tutorRedacted"].booleanValue())
        assertTrue(rows(r, "tutor").isEmpty())
        assertTrue(rows(r, "sync_conflict").isEmpty())
        val raw = r.body.toString()
        assertFalse(raw.contains(tutorName))
        assertFalse(raw.contains("91234-5678"))
        assertFalse(raw.contains("sigilo."))
    }

    @Test
    fun `tutor recebe so os proprios animais e o proprio cadastro`() {
        val w = world()
        val other = fx.tutor(w.company, name = "Outro Tutor Pull")
        val otherAnimal = fx.animal(w.a1, other)
        val tutorUser = fx.tutorUser(w.tutor, listOf(w.company), listOf(w.a1, w.a2))
        val r = pull(tutorUser)
        assertEquals(listOf(w.animal.toString()), ids(r, "animal"))
        assertFalse(otherAnimal.toString() in ids(r, "animal"))
        assertEquals(listOf(w.tutor.toString()), ids(r, "tutor"))
        assertFalse(r.body.toString().contains("Outro Tutor Pull"))
    }

    @Test
    fun `administrador nao usa o pull`() {
        get("/api/mobile/v1/sync/pull?cursor=0", fx.admin(), mobile).expectProblem(403, "forbidden")
    }

    @Test
    fun `cursor so devolve o que mudou depois e limite corta com hasMore`() {
        val w = world()
        val first = pull(w.vet)
        val cursor = first["nextCursor"].asLong()
        assertEquals(0, pull(w.vet, cursor)["changes"].size())
        patch("/api/web/v1/animals/${w.animal}", w.vet, mapOf("baseVersion" to 1, "name" to "Mudou")).expect(200)
        val second = pull(w.vet, cursor)
        assertEquals(listOf(w.animal.toString()), ids(second, "animal"))
        assertEquals("Mudou", rows(second, "animal").single()["data"]["name"].stringValue())

        val paged = pull(w.vet, 0, 2)
        assertEquals(2, paged["changes"].size())
        assertTrue(paged["hasMore"].booleanValue())
        val rest = pull(w.vet, paged["nextCursor"].asLong(), 100)
        assertTrue(rest["changes"].size() >= 1)
    }

    @Test
    fun `animal excluido sai como DELETE`() {
        val w = world()
        val cursor = pull(w.vet)["nextCursor"].asLong()
        delete("/api/web/v1/animals/${w.animal}", w.vet).expect(204)
        assertEquals(listOf(w.animal.toString()), ids(pull(w.vet, cursor), "animal", "DELETE"))
    }

    @Test
    fun `vinculo de endereco removido gera tombstones do endereco, do animal e do tutor sem animal`() {
        val w = world()
        val cursor = pull(w.vet)["nextCursor"].asLong()
        jdbc.sql("UPDATE user_address_link SET deleted_at = now() WHERE user_id = :u AND address_id = :a").param("u", w.vet.id).param("a", w.a1).update()
        val r = pull(w.vet, cursor)
        assertEquals(listOf(w.a1.toString()), ids(r, "address", "DELETE"))
        assertEquals(listOf(w.animal.toString()), ids(r, "animal", "DELETE"))
        assertEquals(listOf(w.tutor.toString()), ids(r, "tutor", "DELETE"))
        assertFalse(w.a2.toString() in ids(r, "address", "DELETE"))
    }

    @Test
    fun `animal transferido para fora do escopo gera tombstone`() {
        val w = world()
        val outside = fx.address(w.company)
        val cursor = pull(w.vet)["nextCursor"].asLong()
        patch("/api/web/v1/animals/${w.animal}", fx.admin(), mapOf("baseVersion" to 1, "addressId" to outside.toString())).expect(200)
        val r = pull(w.vet, cursor)
        assertEquals(listOf(w.animal.toString()), ids(r, "animal", "DELETE"))
        assertTrue(ids(r, "animal", "UPSERT").isEmpty())
    }

    @Test
    fun `tutor anonimizado sai como DELETE para o veterinario`() {
        val w = world()
        val cursor = pull(w.vet)["nextCursor"].asLong()
        post("/api/admin/v1/tutors/${w.tutor}/anonymize", fx.admin(), mapOf("confirmation" to "ANONIMIZAR", "reason" to "Pedido do titular")).expect(200)
        val r = pull(w.vet, cursor)
        assertEquals(listOf(w.tutor.toString()), ids(r, "tutor", "DELETE"))
        assertFalse(r.body.toString().contains(tutorName))
    }

    @Test
    fun `linha de transacao ainda aberta nao e entregue e nao faz o cursor pular`() {
        val w = world()
        val second = fx.animal(w.a1, w.tutor, name = "Segundo ${fx.next()}")
        val cursor = pull(w.vet)["nextCursor"].asLong()
        dataSource.connection.use { open ->
            open.autoCommit = false
            try {
                // A: atualiza e deixa a transação aberta (recebe o menor server_seq)
                open.prepareStatement("UPDATE animal SET name = 'Aberta' WHERE id = ?").use { it.setObject(1, w.animal); it.executeUpdate() }
                // B: commita depois, com server_seq maior
                jdbc.sql("UPDATE animal SET name = 'Commitada' WHERE id = :id").param("id", second).update()
                val during = pull(w.vet, cursor)
                assertTrue(ids(during, "animal").isEmpty(), "linhas de transação aberta ou posteriores a ela não podem sair: ${ids(during, "animal")}")
                assertEquals(cursor, during["nextCursor"].asLong())
            } finally {
                open.commit()
            }
        }
        val after = pull(w.vet, cursor)
        assertEquals(listOf(w.animal.toString(), second.toString()), ids(after, "animal"))
    }
}
