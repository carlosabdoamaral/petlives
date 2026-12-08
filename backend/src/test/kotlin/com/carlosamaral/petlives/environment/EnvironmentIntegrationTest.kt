package com.carlosamaral.petlives.environment

import com.carlosamaral.petlives.environment.application.EnvironmentPullSource
import com.carlosamaral.petlives.environment.application.EnvironmentSyncHandler
import com.carlosamaral.petlives.shared.integration.SyncOp
import com.carlosamaral.petlives.shared.integration.SyncOperationCommand
import com.carlosamaral.petlives.shared.integration.SyncStatus
import com.carlosamaral.petlives.support.ClinicalModulesTestBase
import java.time.Instant
import java.util.UUID
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import tools.jackson.databind.node.ObjectNode

class EnvironmentIntegrationTest : ClinicalModulesTestBase() {
    @Autowired lateinit var syncHandler: EnvironmentSyncHandler
    @Autowired lateinit var pullSource: EnvironmentPullSource

    private val base = "/api/web/v1/environment-assessments"

    private fun checklist(): List<String> =
        jdbc.sql("SELECT id FROM environment_checklist_item WHERE active ORDER BY display_order").query { rs, _ -> rs.getString("id") }.list()

    private fun items(ratings: List<String>) = ratings.mapIndexed { i, r -> mapOf("checklistItemId" to checklist()[i], "rating" to r) }

    private fun body(address: UUID, ratings: List<String>, extra: Map<String, Any?> = emptyMap()) =
        mapOf("addressId" to address.toString(), "eventAt" to nowMinus(30), "items" to items(ratings)) + extra

    private val eight = List(8) { "ADEQUATE" }

    @Test
    fun `vet cria avaliacao com indice e faixa vindos de clinical_setting`() {
        val w = world()
        val ratings = List(5) { "ADEQUATE" } + List(2) { "PARTIAL" } + "INADEQUATE" + List(3) { "NOT_APPLICABLE" }
        val r = post(base, w.vet, body(w.address, ratings, mapOf("overallNote" to "Visita de rotina"))).expect(201)
        assertEquals(75.0, r["index"]["score"].decimalValue().toDouble(), 0.001)
        assertEquals("Regular", r["index"]["band"].stringValue())
        assertEquals(5, r["summary"]["adequate"].intValue())
        assertEquals(2, r["summary"]["partial"].intValue())
        assertEquals(1, r["summary"]["inadequate"].intValue())
        assertEquals(3, r["summary"]["notApplicable"].intValue())
        assertEquals(0, r["alerts"].size())
        assertEquals("VET", r["authorship"]["author"]["profile"].stringValue())
        assertEquals("WEB_PORTAL", r["authorship"]["sourceDevice"].stringValue())
        assertFalse(r["corrected"].booleanValue())
    }

    @Test
    fun `avaliacao parcial com poucos itens e aceita e nao tem indice`() {
        val w = world()
        val r = post(base, w.vet, body(w.address, listOf("ADEQUATE", "INADEQUATE"))).expect(201)
        assertTrue(r["index"].isNull)
        assertEquals(2, r["items"].size())
    }

    @Test
    fun `item repetido e invalido`() {
        val w = world()
        val dup = mapOf("checklistItemId" to checklist()[0], "rating" to "ADEQUATE")
        val r = post(base, w.vet, mapOf("addressId" to w.address.toString(), "eventAt" to nowMinus(5), "items" to listOf(dup, dup))).expect(400)
        assertTrue("UNIQUE" in r.errorCodes())
    }

    @Test
    fun `administrador nao cria, observador e tutor recebem 403`() {
        val w = world()
        post(base, w.admin, body(w.address, eight)).expectProblem(403, "admin-cannot-record-clinical")
        post(base, w.observer, body(w.address, eight)).expectProblem(403, "forbidden")
        post(base, w.tutorUser, body(w.address, eight)).expectProblem(403, "forbidden")
        get(base, w.tutorUser).expectProblem(403, "forbidden")
    }

    @Test
    fun `evento no futuro e rejeitado`() {
        val w = world()
        post(base, w.vet, body(w.address, eight, mapOf("eventAt" to nowPlus(60)))).expectProblem(422, "event-in-future")
        post(base, w.vet, body(w.address, eight, mapOf("eventAt" to nowPlus(3)))).expect(201)
    }

    @Test
    fun `escopo por endereco responde 404`() {
        val w = world()
        val other = otherVet()
        post(base, other, body(w.address, eight)).expectProblem(404, "not-found")
        val id = post(base, w.vet, body(w.address, eight)).expect(201).text("id")
        get("$base/$id", other).expectProblem(404, "not-found")
        assertEquals(0, get("$base?addressId=${w.address}", other).expect(200)["items"].size())
        get("$base/$id", w.observer).expect(200)
        get("$base/$id", w.admin).expect(200)
        assertEquals(id, get("$base?addressId=${w.address}", w.observer).expect(200)["items"][0]["id"].stringValue())
    }

    @Test
    fun `id repetido com o mesmo conteudo devolve 200 e com outro conteudo 409`() {
        val w = world()
        val id = com.carlosamaral.petlives.shared.domain.Uuid7.generate().toString()
        val b = body(w.address, eight, mapOf("id" to id))
        post(base, w.vet, b).expect(201)
        post(base, w.vet, b).expect(200)
        post(base, w.vet, b + ("overallNote" to "outra")).expectProblem(409, "id-already-used")
    }

    @Test
    fun `correcao por admin gera nova versao e marca a original como corrigida`() {
        val w = world()
        val first = post(base, w.vet, body(w.address, eight)).expect(201)
        val id = first.text("id")
        val fixed = post("$base/$id/corrections", w.admin, body(w.address, eight.dropLast(1) + "INADEQUATE", mapOf("correctionReason" to "Item avaliado errado"))).expect(201)
        assertEquals(id, fixed.text("previousVersionId"))
        assertEquals("Item avaliado errado", fixed.text("correctionReason"))
        assertEquals("ADMIN", fixed["authorship"]["author"]["profile"].stringValue())
        assertTrue(get("$base/$id", w.vet).expect(200)["corrected"].booleanValue())
        // listagem traz só a versão vigente
        val listed = get("$base?addressId=${w.address}", w.vet).expect(200)["items"].map { it["id"].stringValue() }
        assertEquals(listOf(fixed.text("id")), listed)
        // motivo obrigatório; observador não corrige
        post("$base/${fixed.text("id")}/corrections", w.vet, body(w.address, eight)).expect(400)
        post("$base/${fixed.text("id")}/corrections", w.observer, body(w.address, eight, mapOf("correctionReason" to "xxxxxx"))).expectProblem(403, "forbidden")
    }

    @Test
    fun `segunda correcao da mesma versao e aceita e marcada como divergente`() {
        val w = world()
        val id = post(base, w.vet, body(w.address, eight)).expect(201).text("id")
        val c1 = post("$base/$id/corrections", w.vet, body(w.address, eight, mapOf("correctionReason" to "primeira correção"))).expect(201).text("id")
        val c2 = post("$base/$id/corrections", w.admin, body(w.address, eight, mapOf("correctionReason" to "segunda correção"))).expect(201).text("id")
        val flags = jdbc.sql("SELECT id, divergent_correction FROM environment_assessment WHERE id IN (:a, :b)")
            .param("a", UUID.fromString(c1)).param("b", UUID.fromString(c2)).query { rs, _ -> rs.getString("id") to rs.getBoolean("divergent_correction") }.list().toMap()
        assertEquals(mapOf(c1 to true, c2 to true), flags)
    }

    @Test
    fun `corrigir versao preterida e 422 e correcao fora do escopo e 404`() {
        val w = world()
        val id = post(base, w.vet, body(w.address, eight)).expect(201).text("id")
        val c1 = post("$base/$id/corrections", w.vet, body(w.address, eight, mapOf("correctionReason" to "primeira correção"))).expect(201).text("id")
        val c2 = post("$base/$id/corrections", w.admin, body(w.address, eight, mapOf("correctionReason" to "segunda correção"))).expect(201).text("id")
        chooseVersion(w.admin, "environment_assessment", UUID.fromString(id), UUID.fromString(c1)).expect(200)
        assertEquals(null, jdbc.sql("SELECT rejected_by_conflict_id FROM environment_assessment WHERE id = :i").param("i", UUID.fromString(c1)).query(UUID::class.java).optional().orElse(null))
        assertTrue(jdbc.sql("SELECT rejected_by_conflict_id IS NOT NULL FROM environment_assessment WHERE id = :i").param("i", UUID.fromString(c2)).query(Boolean::class.java).single())
        post("$base/$c2/corrections", w.vet, body(w.address, eight, mapOf("correctionReason" to "tentativa"))).expectProblem(422, "version-rejected")
        post("$base/$c1/corrections", otherVet(), body(w.address, eight, mapOf("correctionReason" to "tentativa"))).expectProblem(404, "not-found")
    }

    @Test
    fun `registro clinico e imutavel no banco`() {
        val w = world()
        val id = UUID.fromString(post(base, w.vet, body(w.address, eight)).expect(201).text("id"))
        val ex = runCatching { jdbc.sql("UPDATE environment_assessment SET overall_note = 'x' WHERE id = :id").param("id", id).update() }.exceptionOrNull()
        assertTrue(ex != null, "UPDATE de conteúdo deveria ser bloqueado")
        val del = runCatching { jdbc.sql("DELETE FROM environment_assessment WHERE id = :id").param("id", id).update() }.exceptionOrNull()
        assertTrue(del != null, "DELETE deveria ser bloqueado")
    }

    @Test
    fun `sync aplica cria duplica rejeita e o pull respeita escopo e perfil`() {
        val w = world()
        val id = com.carlosamaral.petlives.shared.domain.Uuid7.generate()
        val payload = mapper.valueToTree<ObjectNode>(mapOf("addressId" to w.address.toString(), "items" to items(eight)))
        val eventAt = Instant.now().minusSeconds(60).truncatedTo(java.time.temporal.ChronoUnit.SECONDS)
        fun cmd(op: SyncOp = SyncOp.UPSERT, p: ObjectNode = payload) = SyncOperationCommand(
            UUID.randomUUID(), "environment_assessment", op, id, null, null, p, eventAt, Instant.now(), true, "dev-1",
        )
        val first = asUser(w.vet) { syncHandler.apply(cmd()) }
        assertEquals(SyncStatus.APPLIED, first.status)
        assertEquals(1L, first.version)
        assertTrue(jdbc.sql("SELECT recorded_offline FROM environment_assessment WHERE id = :id").param("id", id).query(Boolean::class.java).single())
        assertEquals(SyncStatus.DUPLICATE, asUser(w.vet) { syncHandler.apply(cmd()) }.status)
        val different = payload.deepCopy().put("overallNote", "mudou")
        val ex = runCatching { asUser(w.vet) { syncHandler.apply(cmd(p = different)) } }.exceptionOrNull() as com.carlosamaral.petlives.shared.domain.ProblemException
        assertEquals("immutable-record", ex.type.slug)
        val del = runCatching { asUser(w.vet) { syncHandler.apply(cmd(SyncOp.DELETE)) } }.exceptionOrNull() as com.carlosamaral.petlives.shared.domain.ProblemException
        assertEquals("immutable-record", del.type.slug)

        // Pull: o fora de escopo não aparece; observador vê; tutor nunca recebe environment_assessment.
        fun pulled(user: com.carlosamaral.petlives.support.TestUser) = asUser(user) { pullSource.changesSince(0, 100000) }.map { it.id }
        // As linhas só aparecem depois que a transação deixa de estar em andamento (a do teste já terminou).
        assertTrue(id in pulled(w.vet))
        assertTrue(id in pulled(w.observer))
        assertTrue(pulled(w.tutorUser).isEmpty())
        assertFalse(id in pulled(otherVet()))
        assertTrue(pullSource.entity == "environment_assessment")
    }
}
