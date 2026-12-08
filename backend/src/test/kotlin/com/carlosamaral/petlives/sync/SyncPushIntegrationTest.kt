package com.carlosamaral.petlives.sync

import com.carlosamaral.petlives.support.AbstractIntegrationTest
import com.carlosamaral.petlives.support.Resp
import com.carlosamaral.petlives.support.TestUser
import java.time.Instant
import java.util.UUID
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** Y2: push idempotente, escopo, perfis e conflitos de campo (contratos §9.2). */
class SyncPushIntegrationTest : AbstractIntegrationTest() {

    private val mobile = mapOf("X-Device-Platform" to "ANDROID", "X-Device-Id" to "device-test-1")

    private class World(val company: UUID, val address: UUID, val otherAddress: UUID, val tutor: UUID, val vet: TestUser)

    private fun world(): World {
        val c = fx.company()
        val a = fx.address(c)
        val other = fx.address(fx.company())
        val tutor = fx.tutor(c)
        return World(c, a, other, tutor, fx.vet(listOf(c), listOf(a)))
    }

    fun op(entity: String, id: UUID, payload: Map<String, Any?>, key: UUID = UUID.randomUUID(), baseVersion: Long? = null, changed: List<String>? = null, kind: String = "UPSERT"): Map<String, Any?> =
        buildMap {
            put("idempotencyKey", key.toString()); put("entity", entity); put("id", id.toString()); put("op", kind)
            baseVersion?.let { put("baseVersion", it) }
            changed?.let { put("changedFields", it) }
            put("payload", payload)
            put("recordedAt", Instant.now().toString()); put("recordedOffline", true)
        }

    private fun push(user: TestUser, vararg ops: Map<String, Any?>): Resp =
        post("/api/mobile/v1/sync/push", user, mapOf("deviceId" to "device-test-1", "operations" to ops.toList()), mobile)

    private fun animalPayload(address: UUID, name: String = "Pipoca") =
        mapOf("name" to name, "speciesId" to fx.speciesId().toString(), "breedKind" to "UNDEFINED", "sex" to "FEMALE", "addressId" to address.toString())

    private fun status(r: Resp, i: Int = 0) = r["results"][i]["status"].stringValue()

    @Test
    fun `cria animal pelo push, grava a operacao e devolve versao e server_seq`() {
        val w = world()
        val id = UUID.randomUUID()
        val key = UUID.randomUUID()
        val r = push(w.vet, op("animal", id, animalPayload(w.address), key)).expect(200)
        assertEquals("APPLIED", status(r))
        assertEquals(1, r["results"][0]["version"].asInt())
        assertTrue(r["results"][0]["serverSeq"].asLong() > 0)
        assertNotNull(r["serverTime"])
        assertEquals(1, jdbc.sql("SELECT count(*) FROM sync_operation WHERE user_id = :u AND idempotency_key = :k AND status = 'APPLIED' AND device_id = 'device-test-1' AND source_device = 'APP_ANDROID'")
            .param("u", w.vet.id).param("k", key).query(Int::class.java).single())
        assertEquals("device-test-1", jdbc.sql("SELECT device_id FROM audit_log WHERE entity = 'animal' AND entity_id = :id ORDER BY occurred_at LIMIT 1").param("id", id).query(String::class.java).single())
        get("/api/web/v1/animals/$id", w.vet).expect(200)
    }

    @Test
    fun `reenvio da mesma chave devolve DUPLICATE sem aplicar de novo`() {
        val w = world()
        val id = UUID.randomUUID()
        val operation = op("animal", id, animalPayload(w.address))
        assertEquals("APPLIED", status(push(w.vet, operation).expect(200)))
        val again = push(w.vet, operation).expect(200)
        assertEquals("DUPLICATE", status(again))
        assertEquals(1, again["results"][0]["version"].asInt())
        assertEquals(1, jdbc.sql("SELECT count(*) FROM animal WHERE id = :id").param("id", id).query(Int::class.java).single())
    }

    @Test
    fun `mesma chave com conteudo diferente e rejeitada e nao altera nada`() {
        val w = world()
        val id = UUID.randomUUID()
        val key = UUID.randomUUID()
        push(w.vet, op("animal", id, animalPayload(w.address, "Original"), key)).expect(200)
        val r = push(w.vet, op("animal", id, animalPayload(w.address, "Outro nome"), key)).expect(200)
        assertEquals("REJECTED", status(r))
        assertEquals("urn:petlives:problem:idempotency-key-reuse", r["results"][0]["problem"]["type"].stringValue())
        assertEquals("Original", get("/api/web/v1/animals/$id", w.vet)["name"].stringValue())
    }

    @Test
    fun `endereco fora do escopo vira REJECTED not-found com HTTP 200 e outras operacoes seguem`() {
        val w = world()
        val bad = UUID.randomUUID()
        val good = UUID.randomUUID()
        val r = push(w.vet, op("animal", bad, animalPayload(w.otherAddress)), op("animal", good, animalPayload(w.address))).expect(200)
        assertEquals("REJECTED", status(r, 0))
        assertEquals("urn:petlives:problem:not-found", r["results"][0]["problem"]["type"].stringValue())
        assertEquals(404, r["results"][0]["problem"]["status"].asInt())
        assertEquals("APPLIED", status(r, 1))
        assertEquals(0, jdbc.sql("SELECT count(*) FROM animal WHERE id = :id").param("id", bad).query(Int::class.java).single())
    }

    @Test
    fun `entidade desconhecida e rejeitada, administrador e observador recebem 403`() {
        val w = world()
        val r = push(w.vet, op("unicornio", UUID.randomUUID(), emptyMap())).expect(200)
        assertEquals("REJECTED", status(r))
        push(fx.admin(), op("animal", UUID.randomUUID(), animalPayload(w.address))).expectProblem(403, "forbidden")
        push(fx.observer(listOf(w.company), listOf(w.address)), op("animal", UUID.randomUUID(), animalPayload(w.address))).expectProblem(403, "forbidden")
    }

    @Test
    fun `tutor so envia as entidades permitidas`() {
        val w = world()
        val tutorUser = fx.tutorUser(w.tutor, listOf(w.company), listOf(w.address))
        val r = push(tutorUser, op("tutor", w.tutor, mapOf("name" to "Novo nome"), baseVersion = 1, changed = listOf("name"))).expect(200)
        assertEquals("REJECTED", status(r))
        assertEquals(403, r["results"][0]["problem"]["status"].asInt())
    }

    @Test
    fun `corpo malformado e 400 e lote sem deviceId tambem`() {
        val w = world()
        post("/api/mobile/v1/sync/push", w.vet, "{nao e json", mobile).expectProblem(400, "validation-error")
        post("/api/mobile/v1/sync/push", w.vet, mapOf("operations" to emptyList<Any>()), mobile).expectProblem(400, "validation-error")
    }

    @Test
    fun `conflito de campo mantem o valor do servidor, registra sync_conflict e aplica os demais campos`() {
        val w = world()
        val animal = fx.animal(w.address, w.tutor, name = "Servidor 0")
        // o servidor muda o nome (versão do campo 2) depois que o aparelho leu a versão 1
        patch("/api/web/v1/animals/$animal", w.vet, mapOf("baseVersion" to 1, "name" to "Nome do servidor")).expect(200)
        val r = push(
            w.vet,
            op("animal", animal, mapOf("name" to "Nome do aparelho", "markingsDescription" to "mancha branca"), baseVersion = 1, changed = listOf("name", "markingsDescription")),
        ).expect(200)
        assertEquals("CONFLICT", status(r))
        val conflict = r["results"][0]["conflicts"][0]
        assertEquals("name", conflict["field"].stringValue())
        assertEquals("FIELD", conflict["kind"].stringValue())
        assertEquals("Nome do servidor", conflict["serverValue"].stringValue())
        val detail = get("/api/web/v1/animals/$animal", w.vet).expect(200)
        assertEquals("Nome do servidor", detail["name"].stringValue())
        assertEquals("mancha branca", detail["coat"]["markingsDescription"].stringValue())
        assertEquals(1, detail["openConflicts"].size())
        assertEquals("name", detail["openConflicts"][0]["field"].stringValue())
        assertEquals(1, jdbc.sql("SELECT count(*) FROM sync_conflict WHERE entity_id = :id AND state = 'OPEN' AND kind = 'FIELD' AND client_user_id = :u").param("id", animal).param("u", w.vet.id).query(Int::class.java).single())
    }

    @Test
    fun `edicao de registro excluido gera EDIT_AFTER_DELETE`() {
        val w = world()
        val animal = fx.animal(w.address, w.tutor)
        delete("/api/web/v1/animals/$animal", w.vet).expect(204)
        val r = push(w.vet, op("animal", animal, mapOf("name" to "Editado offline"), baseVersion = 1, changed = listOf("name"))).expect(200)
        assertEquals("CONFLICT", status(r))
        assertEquals("EDIT_AFTER_DELETE", r["results"][0]["conflicts"][0]["kind"].stringValue())
    }

    @Test
    fun `atualizacao de animal de outro escopo e rejeitada como not-found`() {
        val w = world()
        val foreign = fx.animal(w.otherAddress)
        val r = push(w.vet, op("animal", foreign, mapOf("name" to "X"), baseVersion = 1, changed = listOf("name"))).expect(200)
        assertEquals("REJECTED", status(r))
        assertEquals("urn:petlives:problem:not-found", r["results"][0]["problem"]["type"].stringValue())
    }
}
