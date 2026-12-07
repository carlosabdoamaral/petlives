package com.carlosamaral.petlives.sync

import com.carlosamaral.petlives.shared.integration.DivergentCorrectionResolver
import com.carlosamaral.petlives.shared.integration.SyncConflictRecorder
import com.carlosamaral.petlives.support.AbstractIntegrationTest
import com.carlosamaral.petlives.support.TestUser
import java.time.Instant
import java.util.UUID
import java.util.concurrent.CopyOnWriteArrayList
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.stereotype.Component

/** Resolvedor falso de `DIVERGENT_CORRECTION` (o módulo clínico real entra na integração). Entidade própria dos testes. */
@Component
class FakeDivergentCorrectionResolver : DivergentCorrectionResolver {
    override val entity = "fake_clinical_entity"
    val calls = CopyOnWriteArrayList<Triple<UUID, UUID, List<UUID>>>()
    override fun chooseVersion(conflictId: UUID, chosenVersionId: UUID, competingRecordIds: List<UUID>) {
        calls += Triple(conflictId, chosenVersionId, competingRecordIds)
    }
}

/** S1 a S3: central de conflitos (contratos §8.3). */
class SyncConflictIntegrationTest : AbstractIntegrationTest() {
    @Autowired lateinit var recorder: SyncConflictRecorder
    @Autowired lateinit var fakeResolver: FakeDivergentCorrectionResolver

    private val mobile = mapOf("X-Device-Platform" to "IOS", "X-Device-Id" to "device-conflict")

    private class World(val company: UUID, val address: UUID, val tutor: UUID, val vet: TestUser)

    private fun world(): World {
        val c = fx.company(); val a = fx.address(c)
        return World(c, a, fx.tutor(c), fx.vet(listOf(c), listOf(a)))
    }

    private fun pushUpdate(user: TestUser, animal: UUID, fields: Map<String, Any?>, base: Long = 1): UUID {
        val op = mapOf(
            "idempotencyKey" to UUID.randomUUID().toString(), "entity" to "animal", "id" to animal.toString(), "op" to "UPSERT",
            "baseVersion" to base, "changedFields" to fields.keys.toList(), "payload" to fields, "recordedAt" to Instant.now().toString(),
        )
        val r = post("/api/mobile/v1/sync/push", user, mapOf("deviceId" to "device-conflict", "operations" to listOf(op)), mobile).expect(200)
        assertEquals("CONFLICT", r["results"][0]["status"].stringValue(), r.body.toString())
        return UUID.fromString(r["results"][0]["conflicts"][0]["conflictId"].stringValue())
    }

    /** Animal com o campo `name` em conflito: servidor mudou para "Servidor", aparelho enviou "Aparelho". */
    private fun fieldConflict(w: World): Pair<UUID, UUID> {
        val animal = fx.animal(w.address, w.tutor, name = "Inicial")
        patch("/api/web/v1/animals/$animal", w.vet, mapOf("baseVersion" to 1, "name" to "Servidor")).expect(200)
        return animal to pushUpdate(w.vet, animal, mapOf("name" to "Aparelho"))
    }

    @Test
    fun `lista e detalhe trazem rotulos, valores e autores`() {
        val w = world()
        val (animal, conflictId) = fieldConflict(w)
        val c = get("/api/web/v1/sync-conflicts/$conflictId", w.vet).expect(200)
        assertEquals("FIELD", c["kind"].stringValue())
        assertEquals("animal", c["entity"].stringValue())
        assertEquals(animal.toString(), c["entityId"].stringValue())
        assertEquals("name", c["field"].stringValue())
        assertEquals("Nome", c["fieldLabel"].stringValue())
        assertEquals("Servidor", c["serverValue"].stringValue())
        assertEquals("Aparelho", c["clientValue"].stringValue())
        assertEquals("Servidor", c["currentValue"].stringValue())
        assertEquals("OPEN", c["state"].stringValue())
        assertEquals("APP_IOS", c["sourceDevice"].stringValue())
        assertEquals(w.vet.id.toString(), c["clientAuthor"]["id"].stringValue())
        val list = get("/api/web/v1/sync-conflicts?entity=animal", w.vet).expect(200)
        assertTrue(list["items"].any { it["id"].stringValue() == conflictId.toString() })
    }

    @Test
    fun `admin ve todos, veterinario so os proprios dentro do escopo`() {
        val w = world()
        val (_, conflictId) = fieldConflict(w)
        val otherVet = fx.vet(listOf(w.company), listOf(w.address))
        get("/api/web/v1/sync-conflicts/$conflictId", fx.admin()).expect(200)
        get("/api/web/v1/sync-conflicts/$conflictId", otherVet).expectProblem(404, "not-found")
        assertEquals(0, get("/api/web/v1/sync-conflicts", otherVet).expect(200)["items"].size())
        // perfis sem acesso
        get("/api/web/v1/sync-conflicts", fx.observer(listOf(w.company), listOf(w.address))).expectProblem(403, "forbidden")
        get("/api/web/v1/sync-conflicts", fx.tutorUser(w.tutor, listOf(w.company), listOf(w.address))).expectProblem(403, "forbidden")
        // endereço saiu do escopo do autor: some da lista dele
        jdbc.sql("UPDATE user_address_link SET deleted_at = now() WHERE user_id = :u").param("u", w.vet.id).update()
        get("/api/web/v1/sync-conflicts/$conflictId", w.vet).expectProblem(404, "not-found")
    }

    @Test
    fun `contador do me e da ficha refletem os conflitos abertos`() {
        val w = world()
        assertEquals(0, get("/api/web/v1/me", w.vet).expect(200)["counters"]["openSyncConflicts"].asInt())
        val (animal, conflictId) = fieldConflict(w)
        assertEquals(1, get("/api/web/v1/me", w.vet).expect(200)["counters"]["openSyncConflicts"].asInt())
        assertEquals(conflictId.toString(), get("/api/web/v1/animals/$animal", w.vet)["openConflicts"][0]["conflictId"].stringValue())
        post("/api/web/v1/sync-conflicts/$conflictId/resolve", w.vet, mapOf("resolution" to "KEEP_SERVER")).expect(200)
        assertEquals(0, get("/api/web/v1/me", w.vet).expect(200)["counters"]["openSyncConflicts"].asInt())
        assertEquals(0, get("/api/web/v1/animals/$animal", w.vet)["openConflicts"].size())
    }

    @Test
    fun `USE_CLIENT aplica o valor do aparelho como escrita normal`() {
        val w = world()
        val (animal, conflictId) = fieldConflict(w)
        val before = get("/api/web/v1/animals/$animal", w.vet)["version"].asInt()
        val r = post("/api/web/v1/sync-conflicts/$conflictId/resolve", w.vet, mapOf("resolution" to "USE_CLIENT")).expect(200)
        assertEquals("RESOLVED", r["state"].stringValue())
        assertEquals("USE_CLIENT", r["resolution"].stringValue())
        assertEquals("Aparelho", r["resolvedValue"].stringValue())
        val after = get("/api/web/v1/animals/$animal", w.vet)
        assertEquals("Aparelho", after["name"].stringValue())
        assertEquals(before + 1, after["version"].asInt())
        assertEquals(1, jdbc.sql("SELECT count(*) FROM audit_log WHERE entity = 'sync_conflict' AND entity_id = :id AND action = 'CONFLICT_RESOLVE'").param("id", conflictId).query(Int::class.java).single())
    }

    @Test
    fun `KEEP_SERVER nao altera o animal`() {
        val w = world()
        val (animal, conflictId) = fieldConflict(w)
        val before = get("/api/web/v1/animals/$animal", w.vet)["version"].asInt()
        val r = post("/api/web/v1/sync-conflicts/$conflictId/resolve", w.vet, mapOf("resolution" to "KEEP_SERVER")).expect(200)
        assertEquals("Servidor", r["resolvedValue"].stringValue())
        assertEquals(before, get("/api/web/v1/animals/$animal", w.vet)["version"].asInt())
    }

    @Test
    fun `CUSTOM e validado como um PATCH e exige o valor`() {
        val w = world()
        val (animal, conflictId) = fieldConflict(w)
        post("/api/web/v1/sync-conflicts/$conflictId/resolve", w.vet, mapOf("resolution" to "CUSTOM")).expect(400)
        post("/api/web/v1/sync-conflicts/$conflictId/resolve", w.vet, mapOf("resolution" to "CUSTOM", "customValue" to "x".repeat(300))).expect(400)
        assertEquals("OPEN", get("/api/web/v1/sync-conflicts/$conflictId", w.vet)["state"].stringValue())
        post("/api/web/v1/sync-conflicts/$conflictId/resolve", w.vet, mapOf("resolution" to "CUSTOM", "customValue" to "Valor combinado")).expect(200)
        assertEquals("Valor combinado", get("/api/web/v1/animals/$animal", w.vet)["name"].stringValue())
    }

    @Test
    fun `resolver de novo responde 409 conflict-already-resolved`() {
        val w = world()
        val (_, conflictId) = fieldConflict(w)
        post("/api/web/v1/sync-conflicts/$conflictId/resolve", w.vet, mapOf("resolution" to "KEEP_SERVER")).expect(200)
        post("/api/web/v1/sync-conflicts/$conflictId/resolve", w.vet, mapOf("resolution" to "USE_CLIENT")).expectProblem(409, "conflict-already-resolved")
    }

    @Test
    fun `resolucao incompativel com o tipo e rejeitada`() {
        val w = world()
        val (_, conflictId) = fieldConflict(w)
        post("/api/web/v1/sync-conflicts/$conflictId/resolve", w.vet, mapOf("resolution" to "CHOOSE_VERSION", "chosenVersionId" to UUID.randomUUID().toString())).expect(400)
        post("/api/web/v1/sync-conflicts/$conflictId/resolve", w.vet, mapOf("resolution" to "BANANA")).expect(400)
    }

    @Test
    fun `EDIT_AFTER_DELETE USE_CLIENT restaura o animal`() {
        val w = world()
        val animal = fx.animal(w.address, w.tutor)
        delete("/api/web/v1/animals/$animal", w.vet).expect(204)
        val conflictId = pushUpdate(w.vet, animal, mapOf("name" to "Voltou"))
        get("/api/web/v1/animals/$animal", w.vet).expect(404)
        post("/api/web/v1/sync-conflicts/$conflictId/resolve", w.vet, mapOf("resolution" to "USE_CLIENT")).expect(200)
        assertEquals("Voltou", get("/api/web/v1/animals/$animal", w.vet).expect(200)["name"].stringValue())
    }

    @Test
    fun `EDIT_AFTER_DELETE KEEP_SERVER mantem o animal excluido`() {
        val w = world()
        val animal = fx.animal(w.address, w.tutor)
        delete("/api/web/v1/animals/$animal", w.vet).expect(204)
        val conflictId = pushUpdate(w.vet, animal, mapOf("name" to "Nao volta"))
        post("/api/web/v1/sync-conflicts/$conflictId/resolve", w.vet, mapOf("resolution" to "KEEP_SERVER")).expect(200)
        get("/api/web/v1/animals/$animal", w.vet).expect(404)
    }

    @Test
    fun `DIVERGENT_CORRECTION CHOOSE_VERSION despacha para o resolvedor da entidade`() {
        val w = world()
        val base = UUID.randomUUID(); val v1 = UUID.randomUUID(); val v2 = UUID.randomUUID()
        val id = recorder.recordDivergentCorrection(fakeResolver.entity, base, listOf(v1, v2), w.address, w.vet.id, null, null)
        val c = get("/api/web/v1/sync-conflicts/$id", w.vet).expect(200)
        assertEquals("DIVERGENT_CORRECTION", c["kind"].stringValue())
        assertEquals(2, c["competingVersions"].size())
        post("/api/web/v1/sync-conflicts/$id/resolve", w.vet, mapOf("resolution" to "CHOOSE_VERSION")).expect(400)
        post("/api/web/v1/sync-conflicts/$id/resolve", w.vet, mapOf("resolution" to "CHOOSE_VERSION", "chosenVersionId" to UUID.randomUUID().toString())).expect(400)
        assertTrue(fakeResolver.calls.none { it.first == id })
        val r = post("/api/web/v1/sync-conflicts/$id/resolve", w.vet, mapOf("resolution" to "CHOOSE_VERSION", "chosenVersionId" to v2.toString())).expect(200)
        assertEquals("RESOLVED", r["state"].stringValue())
        val call = fakeResolver.calls.single { it.first == id }
        assertEquals(v2, call.second)
        assertEquals(setOf(v1, v2), call.third.toSet())
        assertFalse(r["resolution"].isNull)
    }
}
