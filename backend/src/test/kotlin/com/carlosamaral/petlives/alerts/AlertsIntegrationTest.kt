package com.carlosamaral.petlives.alerts

import com.carlosamaral.petlives.alerts.deactivateForeignAlertRules
import com.carlosamaral.petlives.support.AbstractIntegrationTest
import com.carlosamaral.petlives.support.TestUser
import java.time.Instant
import java.util.UUID
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

/** Central de alertas (L2–L6): abas, ordem, filtros, escopo, transições e auditoria. */
class AlertsIntegrationTest : AbstractIntegrationTest() {

    @BeforeEach
    fun isolateRules() = deactivateForeignAlertRules(jdbc)

    class World(val company: UUID, val address: UUID, val vet: TestUser)

    private fun world(): World {
        val company = fx.company()
        val address = fx.address(company)
        return World(company, address, fx.vet(listOf(company), listOf(address)))
    }

    private fun ago(minutes: Long): String = Instant.now().minusSeconds(minutes * 60).toString()

    /** Cria animal + atendimento + temperatura e devolve o alerta gerado (id, animal). */
    private fun alertFor(w: World, value: Double, speciesCode: String = "DOG"): Pair<String, UUID> {
        val animal = fx.animal(w.address, null, speciesCode = speciesCode)
        val enc = post("/api/web/v1/encounters", w.vet, mapOf("animalId" to animal.toString(), "startedAt" to ago(30))).expect(201).text("id")
        val r = post(
            "/api/web/v1/encounters/$enc/measurements", w.vet,
            mapOf("type" to "TEMPERATURE", "numericValue" to value, "unit" to "degC", "method" to "RECTAL", "eventAt" to ago(10)),
        ).expect(201)
        assertEquals(1, r["alerts"].size(), "esperava um alerta para $value: ${r.body}")
        return r["alerts"][0]["id"].stringValue() to animal
    }

    @Test
    fun `lista ativos por severidade e recencia, com filtros e escopo`() {
        val w = world()
        val (warning, animalW) = alertFor(w, 39.8)
        val (critical, animalC) = alertFor(w, 41.2)
        val page = get("/api/web/v1/alerts?addressId=${w.address}", w.vet).expect(200)
        assertEquals(2, page["totalCount"].intValue())
        assertEquals(critical, page["items"][0]["id"].stringValue())
        assertEquals(warning, page["items"][1]["id"].stringValue())
        val first = page["items"][0]
        assertEquals("TEMP-CAN-01", first["ruleCode"].stringValue())
        assertEquals("RANGE", first["type"].stringValue())
        assertEquals("OPEN", first["state"].stringValue())
        assertEquals(1, first["version"].longValue().coerceAtLeast(1))
        assertEquals(w.address.toString(), first["address"]["id"].stringValue())
        assertEquals(animalC.toString(), first["animal"]["id"].stringValue())

        assertEquals(1, get("/api/web/v1/alerts?addressId=${w.address}&severity=CRITICAL", w.vet).expect(200)["items"].size())
        assertEquals(1, get("/api/web/v1/alerts?animalId=$animalW", w.vet).expect(200)["items"].size())
        assertEquals(1, get("/api/web/v1/alerts?addressId=${w.address}&ruleCode=TEMP-REF-01", w.vet).expect(200)["items"].size())
        assertEquals(0, get("/api/web/v1/alerts?addressId=${w.address}&tab=RESOLVED", w.vet).expect(200)["items"].size())
        get("/api/web/v1/alerts?tab=BOGUS", w.vet).expect(400)
        get("/api/web/v1/alerts?severity=URGENT", w.vet).expect(400)
        get("/api/web/v1/alerts?from=ontem", w.vet).expect(400)

        // outro veterinário, fora do escopo, não vê nada e recebe 404 no detalhe
        val other = world()
        assertEquals(0, get("/api/web/v1/alerts?animalId=$animalW", other.vet).expect(200)["items"].size())
        get("/api/web/v1/alerts/$warning", other.vet).expectProblem(404, "not-found")
        // administrador é global
        get("/api/web/v1/alerts/$warning", fx.admin()).expect(200)
    }

    @Test
    fun `paginacao por cursor percorre as abas ativos e resolvidos sem repetir`() {
        val w = world()
        val (a, _) = alertFor(w, 39.8)
        val (b, _) = alertFor(w, 41.2)
        val p1 = get("/api/web/v1/alerts?addressId=${w.address}&limit=1", w.vet).expect(200)
        assertEquals(1, p1["items"].size())
        assertEquals(b, p1["items"][0]["id"].stringValue())
        val cursor = p1["nextCursor"].stringValue()
        assertNotNull(cursor)
        val p2 = get("/api/web/v1/alerts?addressId=${w.address}&limit=1&cursor=$cursor", w.vet).expect(200)
        assertEquals(listOf(a), p2["items"].map { it["id"].stringValue() })
        assertTrue(p2["nextCursor"] == null || p2["nextCursor"].isNull)

        post("/api/web/v1/alerts/$a/resolve", w.vet).expect(200)
        post("/api/web/v1/alerts/$b/resolve", w.vet).expect(200)
        val r1 = get("/api/web/v1/alerts?addressId=${w.address}&tab=RESOLVED&limit=1", w.vet).expect(200)
        assertEquals(b, r1["items"][0]["id"].stringValue()) // resolvido por último aparece primeiro
        val r2 = get("/api/web/v1/alerts?addressId=${w.address}&tab=RESOLVED&limit=1&cursor=${r1["nextCursor"].stringValue()}", w.vet).expect(200)
        assertEquals(listOf(a), r2["items"].map { it["id"].stringValue() })
    }

    @Test
    fun `observador le sem dado de tutor e nao age, tutor nao acessa alertas`() {
        val w = world()
        val tutor = fx.tutor(w.company, name = "Joana Tutora Reservada", phone = "(48) 97777-6666")
        val animal = fx.animal(w.address, tutor)
        val enc = post("/api/web/v1/encounters", w.vet, mapOf("animalId" to animal.toString(), "startedAt" to ago(30))).expect(201).text("id")
        val id = post(
            "/api/web/v1/encounters/$enc/measurements", w.vet,
            mapOf("type" to "TEMPERATURE", "numericValue" to 39.8, "unit" to "degC", "method" to "RECTAL", "eventAt" to ago(5)),
        ).expect(201)["alerts"][0]["id"].stringValue()
        val observer = fx.observer(listOf(w.company), listOf(w.address))
        val seen = get("/api/web/v1/alerts/$id", observer).expect(200)
        assertFalse(seen.body.toString().contains("Reservada") || seen.body.toString().contains("97777"))
        assertEquals(1, get("/api/web/v1/alerts?animalId=$animal", observer).expect(200)["items"].size())
        post("/api/web/v1/alerts/$id/acknowledge", observer).expectProblem(403, "forbidden")
        post("/api/web/v1/alerts/$id/resolve", observer).expectProblem(403, "forbidden")
        post("/api/web/v1/alerts/$id/dismiss", observer, mapOf("reasonCode" to "DR-01")).expectProblem(403, "forbidden")
        val tutorUser = fx.tutorUser(tutor, listOf(w.company), listOf(w.address))
        get("/api/web/v1/alerts", tutorUser).expectProblem(403, "forbidden")
        get("/api/web/v1/alerts/$id", tutorUser).expectProblem(403, "forbidden")
    }

    @Test
    fun `reconhecer e resolver seguem a maquina de estados e geram auditoria sem texto livre`() {
        val w = world()
        val (id, _) = alertFor(w, 39.8)
        val ack = post("/api/web/v1/alerts/$id/acknowledge", w.vet, mapOf("baseVersion" to get("/api/web/v1/alerts/$id", w.vet).expect(200)["version"].longValue())).expect(200)
        assertEquals("ACKNOWLEDGED", ack["state"].stringValue())
        assertEquals(w.vet.id.toString(), ack["acknowledged"]["by"]["id"].stringValue())
        // reconhecer de novo: transição inválida
        post("/api/web/v1/alerts/$id/acknowledge", w.vet).expectProblem(409, "invalid-alert-transition")
        // ainda ativo na aba ACTIVE
        assertEquals(1, get("/api/web/v1/alerts?tab=ACTIVE&ruleCode=TEMP-REF-01&animalId=${ack["animal"]["id"].stringValue()}", w.vet).expect(200)["items"].size())

        val segredo = "nota-com-conteudo-livre-123"
        val done = post("/api/web/v1/alerts/$id/resolve", w.vet, mapOf("note" to segredo)).expect(200)
        assertEquals("RESOLVED", done["state"].stringValue())
        assertEquals(segredo, done["resolved"]["note"].stringValue())
        assertEquals(w.vet.id.toString(), done["resolved"]["by"]["id"].stringValue())
        post("/api/web/v1/alerts/$id/resolve", w.vet).expectProblem(409, "invalid-alert-transition")
        post("/api/web/v1/alerts/$id/acknowledge", w.vet).expectProblem(409, "invalid-alert-transition")
        post("/api/web/v1/alerts/$id/dismiss", w.vet, mapOf("reasonCode" to "DR-01")).expectProblem(409, "invalid-alert-transition")
        assertEquals(1, get("/api/web/v1/alerts?tab=RESOLVED&animalId=${done["animal"]["id"].stringValue()}", w.vet).expect(200)["items"].size())

        val rows = jdbc.sql("SELECT action, CAST(changes AS text) AS c, CAST(metadata AS text) AS m FROM audit_log WHERE entity = 'alert' AND entity_id = :id ORDER BY id")
            .param("id", UUID.fromString(id)).query { rs, _ -> Triple(rs.getString("action"), rs.getString("c"), rs.getString("m")) }.list()
        assertTrue(rows.count { it.first == "STATE_CHANGE" } >= 2, "auditoria: $rows")
        assertTrue(rows.none { (it.second ?: "").contains(segredo) || (it.third ?: "").contains(segredo) }, "texto livre no audit_log: $rows")
    }

    @Test
    fun `baseVersion diferente da atual da conflito de versao`() {
        val w = world()
        val (id, _) = alertFor(w, 39.8)
        val version = get("/api/web/v1/alerts/$id", w.vet).expect(200)["version"].longValue()
        post("/api/web/v1/alerts/$id/acknowledge", w.vet, mapOf("baseVersion" to version + 5)).expectProblem(409, "version-conflict")
        assertEquals("OPEN", get("/api/web/v1/alerts/$id", w.vet).expect(200)["state"].stringValue())
        post("/api/web/v1/alerts/$id/acknowledge", w.vet, mapOf("baseVersion" to "x")).expect(400)
        // versão atual passa e a versão avança
        val ack = post("/api/web/v1/alerts/$id/acknowledge", w.vet, mapOf("baseVersion" to version)).expect(200)
        assertTrue(ack["version"].longValue() > version)
        post("/api/web/v1/alerts/$id/resolve", w.vet, mapOf("baseVersion" to version)).expectProblem(409, "version-conflict")
    }

    @Test
    fun `descartar exige motivo valido e observacao quando o motivo pede`() {
        val w = world()
        val (id, animal) = alertFor(w, 39.8)
        post("/api/web/v1/alerts/$id/dismiss", w.vet, emptyMap<String, Any>()).expectProblem(400, "validation-error").also { assertTrue("REQUIRED" in it.errorCodes()) }
        post("/api/web/v1/alerts/$id/dismiss", w.vet, mapOf("reasonCode" to "NAO-EXISTE")).expectProblem(400, "validation-error").also { assertTrue("INVALID_OPTION" in it.errorCodes()) }
        // DR-13 (Outro) exige observação
        post("/api/web/v1/alerts/$id/dismiss", w.vet, mapOf("reasonCode" to "DR-13")).expectProblem(400, "validation-error").also { assertTrue("REQUIRED" in it.errorCodes()) }
        post("/api/web/v1/alerts/$id/dismiss", w.vet, mapOf("reasonCode" to "DR-13", "note" to "   ")).expectProblem(400, "validation-error")
        assertEquals("OPEN", get("/api/web/v1/alerts/$id", w.vet).expect(200)["state"].stringValue())

        val dismissed = post("/api/web/v1/alerts/$id/dismiss", w.vet, mapOf("reasonCode" to "DR-01")).expect(200)
        assertEquals("DISMISSED", dismissed["state"].stringValue())
        assertEquals("DR-01", dismissed["dismissed"]["reason"]["code"].stringValue())
        assertNotNull(dismissed["dismissed"]["reason"]["label"].stringValue())
        assertEquals(w.vet.id.toString(), dismissed["dismissed"]["by"]["id"].stringValue())
        assertEquals(1, get("/api/web/v1/alerts?tab=DISMISSED&animalId=$animal", w.vet).expect(200)["items"].size())
        assertEquals(0, get("/api/web/v1/alerts?tab=ACTIVE&animalId=$animal", w.vet).expect(200)["items"].size())

        // com motivo que pede nota
        val (id2, _) = alertFor(w, 39.9)
        val d2 = post("/api/web/v1/alerts/$id2/dismiss", w.vet, mapOf("reasonCode" to "DR-13", "note" to "Cão recém-chegado do transporte")).expect(200)
        assertEquals("Cão recém-chegado do transporte", d2["dismissed"]["note"].stringValue())
    }

    @Test
    fun `alerta fora do escopo e 404 nas acoes`() {
        val w = world()
        val (id, _) = alertFor(w, 39.8)
        val stranger = world()
        post("/api/web/v1/alerts/$id/acknowledge", stranger.vet).expectProblem(404, "not-found")
        post("/api/web/v1/alerts/$id/resolve", stranger.vet).expectProblem(404, "not-found")
        post("/api/web/v1/alerts/$id/dismiss", stranger.vet, mapOf("reasonCode" to "DR-01")).expectProblem(404, "not-found")
        assertEquals("OPEN", get("/api/web/v1/alerts/$id", w.vet).expect(200)["state"].stringValue())
    }
}
