package com.carlosamaral.petlives.privacy

import com.carlosamaral.petlives.support.AbstractIntegrationTest
import java.util.UUID
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** P1, P2 (admin/tutors) e P3 (/me/personal-data) — LGPD, RF-B12. */
class PrivacyIntegrationTest : AbstractIntegrationTest() {

    private class World(val company: UUID, val address: UUID, val tutor: UUID, val animal: UUID, val name: String, val phone: String, val email: String)

    private fun world(): World {
        val c = fx.company(); val a = fx.address(c)
        val name = "Titular Privado ${fx.next()}"
        val phone = "(48) 98765-${(1000 + fx.next() % 9000)}"
        val email = fx.email("titular")
        val tutor = fx.tutor(c, name, phone, email)
        return World(c, a, tutor, fx.animal(a, tutor, name = "Bolinha ${fx.next()}"), name, phone, email)
    }

    private val confirm = mapOf("confirmation" to "ANONIMIZAR", "reason" to "Pedido do titular (LGPD)")

    @Test
    fun `P1 exporta dados pessoais e animais, so para administrador, e audita EXPORT`() {
        val w = world()
        val r = get("/api/admin/v1/tutors/${w.tutor}/personal-data", fx.admin()).expect(200)
        assertEquals(w.name, r["tutor"]["name"].stringValue())
        assertEquals(w.phone, r["tutor"]["phone"].stringValue())
        assertEquals(w.email, r["tutor"]["email"].stringValue())
        assertEquals(listOf(w.animal.toString()), r["animals"].map { it["id"].stringValue() })
        assertTrue(r["animals"][0].has("measurements"))
        assertEquals(1, jdbc.sql("SELECT count(*) FROM audit_log WHERE entity = 'tutor' AND entity_id = :id AND action = 'EXPORT'").param("id", w.tutor).query(Int::class.java).single())
        get("/api/admin/v1/tutors/${w.tutor}/personal-data", fx.vet(listOf(w.company), listOf(w.address))).expectProblem(403, "forbidden")
        get("/api/admin/v1/tutors/${UUID.randomUUID()}/personal-data", fx.admin()).expectProblem(404, "not-found")
    }

    @Test
    fun `P3 o tutor exporta so os proprios dados`() {
        val w = world()
        val other = world()
        val me = fx.tutorUser(w.tutor, listOf(w.company), listOf(w.address))
        val r = get("/api/web/v1/me/personal-data", me).expect(200)
        assertEquals(w.tutor.toString(), r["tutor"]["id"].stringValue())
        assertEquals(listOf(w.animal.toString()), r["animals"].map { it["id"].stringValue() })
        assertFalse(r.body.toString().contains(other.name))
        get("/api/web/v1/me/personal-data", fx.vet(listOf(w.company), listOf(w.address))).expectProblem(403, "forbidden")
    }

    @Test
    fun `P2 anonimiza o tutor, mantem animais e historico e desativa o acesso`() {
        val w = world()
        val tutorUser = fx.tutorUser(w.tutor, listOf(w.company), listOf(w.address))
        val admin = fx.admin()
        // conflito antigo com dado do tutor
        val vet = fx.vet(listOf(w.company), listOf(w.address))
        patch("/api/web/v1/tutors/${w.tutor}", vet, mapOf("baseVersion" to 1, "name" to "Nome Servidor ${fx.next()}")).expect(200)
        val before = get("/api/web/v1/animals/${w.animal}", vet).expect(200)

        val r = post("/api/admin/v1/tutors/${w.tutor}/anonymize", admin, confirm).expect(200)
        assertEquals(w.tutor.toString(), r["tutorId"].stringValue())
        assertTrue(r["userDeactivated"].booleanValue())

        val row = jdbc.sql("SELECT name, phone, email, anonymized_at IS NOT NULL AS done, anonymized_by FROM tutor WHERE id = :id").param("id", w.tutor)
            .query { rs, _ -> listOf(rs.getString("name"), rs.getString("phone"), rs.getString("email"), rs.getBoolean("done"), rs.getObject("anonymized_by")) }.single()
        assertEquals(listOf<Any?>("Tutor anonimizado", null, null, true, admin.id), row)

        // animal e dados clínicos/cadastrais continuam
        val after = get("/api/web/v1/animals/${w.animal}", vet).expect(200)
        assertEquals(before["name"].stringValue(), after["name"].stringValue())
        assertEquals(w.tutor.toString(), after["tutor"]["id"].stringValue())
        assertEquals(1, jdbc.sql("SELECT count(*) FROM animal WHERE id = :id AND deleted_at IS NULL").param("id", w.animal).query(Int::class.java).single())

        // acesso do tutor encerrado
        assertEquals("INACTIVE", jdbc.sql("SELECT status FROM app_user WHERE id = :id").param("id", tutorUser.id).query(String::class.java).single())
        post("/api/web/v1/auth/login", null, mapOf("email" to tutorUser.email, "password" to tutorUser.password)).expect(401)

        // sem dado pessoal em lugar nenhum da API
        assertFalse(get("/api/web/v1/animals/${w.animal}", vet).body.toString().contains(w.name))
        assertEquals(1, jdbc.sql("SELECT count(*) FROM audit_log WHERE entity = 'tutor' AND entity_id = :id AND action = 'ANONYMIZE'").param("id", w.tutor).query(Int::class.java).single())
        val auditText = jdbc.sql("SELECT coalesce(string_agg(CAST(metadata AS text) || CAST(changes AS text), ' '), '') FROM audit_log WHERE entity_id = :id").param("id", w.tutor).query(String::class.java).single()
        assertFalse(auditText.contains(w.name) || auditText.contains(w.phone) || auditText.contains(w.email), "auditoria não pode guardar dado pessoal")
    }

    @Test
    fun `P2 segunda anonimizacao responde 422 tutor-already-anonymized`() {
        val w = world()
        post("/api/admin/v1/tutors/${w.tutor}/anonymize", fx.admin(), confirm).expect(200)
        post("/api/admin/v1/tutors/${w.tutor}/anonymize", fx.admin(), confirm).expectProblem(422, "tutor-already-anonymized")
    }

    @Test
    fun `P2 exige confirmacao, motivo e perfil administrador`() {
        val w = world()
        val admin = fx.admin()
        post("/api/admin/v1/tutors/${w.tutor}/anonymize", admin, mapOf("confirmation" to "sim", "reason" to "x")).expect(400)
        post("/api/admin/v1/tutors/${w.tutor}/anonymize", admin, mapOf("confirmation" to "ANONIMIZAR")).expect(400)
        post("/api/admin/v1/tutors/${w.tutor}/anonymize", fx.vet(listOf(w.company), listOf(w.address)), confirm).expectProblem(403, "forbidden")
        post("/api/admin/v1/tutors/${UUID.randomUUID()}/anonymize", admin, confirm).expectProblem(404, "not-found")
        assertEquals(0, jdbc.sql("SELECT count(*) FROM tutor WHERE id = :id AND anonymized_at IS NOT NULL").param("id", w.tutor).query(Int::class.java).single())
    }

    @Test
    fun `P2 apaga o valor do tutor em conflitos e respostas de sync guardadas`() {
        val w = world()
        val vet = fx.vet(listOf(w.company), listOf(w.address))
        val serverName = "Nome do servidor ${fx.next()}"
        val deviceName = "Nome do aparelho ${fx.next()}"
        // o servidor muda o nome (versão do campo 2); o aparelho edita a versão 1: conflito de campo
        patch("/api/web/v1/tutors/${w.tutor}", vet, mapOf("baseVersion" to 1, "name" to serverName)).expect(200)
        val op = mapOf(
            "idempotencyKey" to UUID.randomUUID().toString(), "entity" to "tutor", "id" to w.tutor.toString(), "op" to "UPSERT", "baseVersion" to 1,
            "changedFields" to listOf("name"), "payload" to mapOf("name" to deviceName), "recordedAt" to java.time.Instant.now().toString(),
        )
        val headers = mapOf("X-Device-Platform" to "ANDROID")
        val batch = mapOf("deviceId" to "d", "operations" to listOf(op))
        val r = post("/api/mobile/v1/sync/push", vet, batch, headers).expect(200)
        assertEquals("CONFLICT", r["results"][0]["status"].stringValue(), r.body.toString())
        val key = op["idempotencyKey"].toString()
        val storedBefore = jdbc.sql("SELECT CAST(response AS text) FROM sync_operation WHERE idempotency_key = CAST(:k AS uuid)").param("k", key).query(String::class.java).single()
        assertTrue(storedBefore.contains(serverName), "pré-condição: a resposta guardada tem o valor do servidor")

        post("/api/admin/v1/tutors/${w.tutor}/anonymize", fx.admin(), confirm).expect(200)

        val stored = jdbc.sql("SELECT CAST(response AS text) FROM sync_operation WHERE idempotency_key = CAST(:k AS uuid)").param("k", key).query(String::class.java).single()
        assertFalse(stored.contains(serverName) || stored.contains(deviceName))
        val conflicts = jdbc.sql("SELECT coalesce(string_agg(CAST(client_value AS text) || CAST(server_value AS text), ' '), '') FROM sync_conflict WHERE entity = 'tutor' AND entity_id = :id").param("id", w.tutor).query(String::class.java).single()
        assertFalse(conflicts.contains(serverName) || conflicts.contains(deviceName))
        assertEquals(1, jdbc.sql("SELECT count(*) FROM sync_conflict WHERE entity = 'tutor' AND entity_id = :id").param("id", w.tutor).query(Int::class.java).single())
        // reenvio da mesma operação continua respondendo DUPLICATE, agora com a resposta redigida
        val replay = post("/api/mobile/v1/sync/push", vet, batch, headers).expect(200)
        assertEquals("DUPLICATE", replay["results"][0]["status"].stringValue())
        assertFalse(replay.body.toString().contains(serverName) || replay.body.toString().contains(deviceName))
    }
}
