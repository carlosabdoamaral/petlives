package com.carlosamaral.petlives.clinical

import com.carlosamaral.petlives.shared.domain.ProblemException
import com.carlosamaral.petlives.shared.domain.Uuid7
import com.carlosamaral.petlives.shared.integration.DivergentCorrectionResolver
import com.carlosamaral.petlives.shared.integration.SyncChangeRow
import com.carlosamaral.petlives.shared.integration.SyncEntityHandler
import com.carlosamaral.petlives.shared.integration.SyncOp
import com.carlosamaral.petlives.shared.integration.SyncOperationCommand
import com.carlosamaral.petlives.shared.integration.SyncPullSource
import com.carlosamaral.petlives.shared.integration.SyncStatus
import com.carlosamaral.petlives.shared.security.CurrentUserLoader
import com.carlosamaral.petlives.shared.security.PetlivesAuthentication
import com.carlosamaral.petlives.alerts.deactivateForeignAlertRules
import com.carlosamaral.petlives.support.AbstractIntegrationTest
import com.carlosamaral.petlives.support.TestUser
import java.time.Instant
import java.util.UUID
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.security.core.context.SecurityContextHolder
import org.springframework.security.oauth2.jwt.Jwt
import tools.jackson.databind.JsonNode

/** Handlers de push (§9.2), fontes de pull (Y3), resolvedor de correção divergente e resumo de alertas do cadastro. */
class ClinicalSyncAndRegistryIntegrationTest : AbstractIntegrationTest() {

    @BeforeEach
    fun isolateRules() = deactivateForeignAlertRules(jdbc)

    @Autowired lateinit var handlers: List<SyncEntityHandler>
    @Autowired lateinit var sources: List<SyncPullSource>
    @Autowired lateinit var resolvers: List<DivergentCorrectionResolver>
    @Autowired lateinit var loader: CurrentUserLoader

    @AfterEach
    fun clearContext() = SecurityContextHolder.clearContext()

    private fun <T> asUser(user: TestUser, block: () -> T): T {
        val current = loader.loadActive(user.id)!!
        val jwt = Jwt.withTokenValue(user.token).header("alg", "none").claim("sub", user.id.toString()).build()
        SecurityContextHolder.getContext().authentication = PetlivesAuthentication(jwt, current)
        try { return block() } finally { SecurityContextHolder.clearContext() }
    }

    private fun handler(entity: String) = handlers.single { it.entity == entity }
    private fun source(entity: String) = sources.single { it.entity == entity }

    private fun cmd(entity: String, id: UUID, payload: Map<String, Any?>, eventAt: Instant = Instant.now().minusSeconds(600)): SyncOperationCommand =
        SyncOperationCommand(Uuid7.generate(), entity, SyncOp.UPSERT, id, null, null, mapper.valueToTree<JsonNode>(payload), eventAt, Instant.now(), true, "device-1")

    private class Ctx(val company: UUID, val address: UUID, val animal: UUID, val tutor: UUID, val vet: TestUser)

    private fun ctx(): Ctx {
        val company = fx.company()
        val address = fx.address(company)
        val tutor = fx.tutor(company, name = "Tutor Sigiloso Sync")
        return Ctx(company, address, fx.animal(address, tutor), tutor, fx.vet(listOf(company), listOf(address)))
    }

    private fun ago(minutes: Long) = Instant.now().minusSeconds(minutes * 60).toString()

    private fun maxSeq(table: String): Long = jdbc.sql("SELECT COALESCE(max(server_seq), 0) FROM $table").query(Long::class.java).single()

    private val fixedEventAt = ago(10)
    private fun temperature(encounter: UUID, value: Double = 38.5) =
        mapOf("encounterId" to encounter.toString(), "type" to "TEMPERATURE", "numericValue" to value, "unit" to "degC", "method" to "RECTAL", "eventAt" to fixedEventAt)

    // ------------------------------------------------------------------ push

    @Test
    fun `push cria atendimento e afericao offline, repetir devolve DUPLICATE e conteudo diferente e rejeitado`() {
        val c = ctx()
        val encId = Uuid7.generate()
        val enc = mapOf("animalId" to c.animal.toString(), "startedAt" to ago(30), "reason" to "Visita de campo")
        val r1 = asUser(c.vet) { handler("encounter").apply(cmd("encounter", encId, enc)) }
        assertEquals(SyncStatus.APPLIED, r1.status)
        assertEquals(SyncStatus.DUPLICATE, asUser(c.vet) { handler("encounter").apply(cmd("encounter", encId, enc)) }.status)
        assertThrows(ProblemException::class.java) { asUser(c.vet) { handler("encounter").apply(cmd("encounter", encId, enc + ("startedAt" to ago(5)))) } }

        val mId = Uuid7.generate()
        val m = asUser(c.vet) { handler("measurement").apply(cmd("measurement", mId, temperature(encId, 39.8))) }
        assertEquals(SyncStatus.APPLIED, m.status)
        assertEquals(1, m.alerts.size)
        assertEquals(true, jdbc.sql("SELECT recorded_offline FROM measurement WHERE id = :i").param("i", mId).query(Boolean::class.java).single())
        assertEquals(SyncStatus.DUPLICATE, asUser(c.vet) { handler("measurement").apply(cmd("measurement", mId, temperature(encId, 39.8))) }.status)
        val diff = assertThrows(ProblemException::class.java) { asUser(c.vet) { handler("measurement").apply(cmd("measurement", mId, temperature(encId, 38.0))) } }
        assertEquals("immutable-record", diff.type.slug)
        // DELETE nunca
        val del = SyncOperationCommand(Uuid7.generate(), "measurement", SyncOp.DELETE, mId, null, null, mapper.createObjectNode(), null, Instant.now(), false, "d")
        assertEquals("immutable-record", assertThrows(ProblemException::class.java) { asUser(c.vet) { handler("measurement").apply(del) } }.type.slug)
        // limite rígido vira Problem 422
        val hard = assertThrows(ProblemException::class.java) { asUser(c.vet) { handler("measurement").apply(cmd("measurement", Uuid7.generate(), temperature(encId, 398.0))) } }
        assertEquals("hard-limit-violation", hard.type.slug)
        // sem encounterId na criação: validação
        assertThrows(ProblemException::class.java) { asUser(c.vet) { handler("measurement").apply(cmd("measurement", Uuid7.generate(), temperature(encId).minus("encounterId"))) } }
        // fora do escopo: 404
        val stranger = ctx().vet
        assertEquals("not-found", assertThrows(ProblemException::class.java) { asUser(stranger) { handler("measurement").apply(cmd("measurement", Uuid7.generate(), temperature(encId))) } }.type.slug)
        // finalização pelo push
        val fin = asUser(c.vet) { handler("encounter").apply(cmd("encounter", encId, enc + ("status" to "FINISHED"))) }
        assertEquals(SyncStatus.APPLIED, fin.status)
        assertEquals("FINISHED", jdbc.sql("SELECT status FROM encounter WHERE id = :i").param("i", encId).query(String::class.java).single())
    }

    @Test
    fun `push de correcao cria versao nova e de anamnese segue a mesma regra`() {
        val c = ctx()
        val encId = Uuid7.generate()
        asUser(c.vet) { handler("encounter").apply(cmd("encounter", encId, mapOf("animalId" to c.animal.toString(), "startedAt" to ago(30)))) }
        val m1 = Uuid7.generate()
        asUser(c.vet) { handler("measurement").apply(cmd("measurement", m1, temperature(encId, 39.8))) }
        val m2 = Uuid7.generate()
        val corr = temperature(encId, 38.4) + ("previousVersionId" to m1.toString()) + ("correctionReason" to "Digitação")
        val r = asUser(c.vet) { handler("measurement").apply(cmd("measurement", m2, corr)) }
        assertEquals(SyncStatus.APPLIED, r.status)
        assertEquals(m1, jdbc.sql("SELECT previous_version_id FROM measurement WHERE id = :i").param("i", m2).query(UUID::class.java).single())
        // o alerta da versão anterior foi resolvido pelo sistema
        assertEquals("RESOLVED", jdbc.sql("SELECT state FROM alert WHERE measurement_id = :i").param("i", m1).query(String::class.java).single())

        val a1 = Uuid7.generate()
        val template = jdbc.sql("SELECT id FROM anamnesis_template WHERE code = 'ANAMNESIS-DEFAULT' AND rule_version = 1").query(UUID::class.java).single()
        val body = mapOf("encounterId" to encId.toString(), "templateId" to template.toString(), "eventAt" to ago(20), "answers" to emptyMap<String, Any>(), "freeText" to "Sem queixas")
        assertEquals(SyncStatus.APPLIED, asUser(c.vet) { handler("anamnesis").apply(cmd("anamnesis", a1, body)) }.status)
        assertEquals(SyncStatus.DUPLICATE, asUser(c.vet) { handler("anamnesis").apply(cmd("anamnesis", a1, body)) }.status)
    }

    // ------------------------------------------------------------------ divergência

    @Test
    fun `resolvedor de correcao divergente rejeita as versoes nao escolhidas`() {
        val c = ctx()
        val enc = post("/api/web/v1/encounters", c.vet, mapOf("animalId" to c.animal.toString(), "startedAt" to ago(30))).expect(201).text("id")
        val base = post("/api/web/v1/encounters/$enc/measurements", c.vet, temperatureBody(39.8)).expect(201)["measurement"]["id"].stringValue()
        val other = fx.vet(listOf(c.company), listOf(c.address))
        val v1 = post("/api/web/v1/measurements/$base/corrections", c.vet, temperatureBody(38.4) + ("correctionReason" to "Erro de leitura")).expect(201)["measurement"]["id"].stringValue()
        val v2 = post("/api/web/v1/measurements/$base/corrections", other, temperatureBody(38.9) + ("correctionReason" to "Outra leitura")).expect(201)["measurement"]["id"].stringValue()
        val flags = jdbc.sql("SELECT id, divergent_correction FROM measurement WHERE id IN (:a, :b)").param("a", UUID.fromString(v1)).param("b", UUID.fromString(v2))
            .query { rs, _ -> rs.getString("id") to rs.getBoolean("divergent_correction") }.list().toMap()
        assertEquals(mapOf(v1 to true, v2 to true), flags)
        val resolver = resolvers.single { it.entity == "measurement" }
        val conflict = Uuid7.generate()
        resolver.chooseVersion(conflict, UUID.fromString(v1), listOf(UUID.fromString(v1), UUID.fromString(v2)))
        val rejected = jdbc.sql("SELECT rejected_by_conflict_id FROM measurement WHERE id = :i").param("i", UUID.fromString(v2)).query(UUID::class.java).single()
        assertEquals(conflict, rejected)
        assertFalse(jdbc.sql("SELECT divergent_correction FROM measurement WHERE id = :i").param("i", UUID.fromString(v1)).query(Boolean::class.java).single())
        // correção sobre versão rejeitada: 422 version-rejected
        post("/api/web/v1/measurements/$v2/corrections", c.vet, temperatureBody(38.0) + ("correctionReason" to "x")).expectProblem(422, "version-rejected")
    }

    private fun temperatureBody(value: Double) = mapOf("type" to "TEMPERATURE", "numericValue" to value, "unit" to "degC", "method" to "RECTAL", "eventAt" to fixedEventAt)

    // ------------------------------------------------------------------ pull

    @Test
    fun `pull devolve so o que esta no escopo, com variante do perfil e sem alertas para tutor`() {
        val c = ctx()
        val encBefore = maxSeq("encounter")
        val mBefore = maxSeq("measurement")
        val enc = post("/api/web/v1/encounters", c.vet, mapOf("animalId" to c.animal.toString(), "startedAt" to ago(30))).expect(201).text("id")
        val mid = post("/api/web/v1/encounters/$enc/measurements", c.vet, temperatureBody(39.8)).expect(201)["measurement"]["id"].stringValue()
        val alertBefore = 0L

        val vetRows = asUser(c.vet) { source("encounter").changesSince(encBefore, 1000) }
        assertTrue(vetRows.any { it.id.toString() == enc && it.op == SyncOp.UPSERT })
        val mRows = asUser(c.vet) { source("measurement").changesSince(mBefore, 1000) }
        val row: SyncChangeRow = mRows.single { it.id.toString() == mid }
        assertTrue(row.serverSeq > mBefore)
        assertNotNull(row.data)
        // ordenado por server_seq
        assertEquals(mRows.map { it.serverSeq }.sorted(), mRows.map { it.serverSeq })

        // escopo: outro veterinário não vê
        val stranger = ctx().vet
        assertTrue(asUser(stranger) { source("measurement").changesSince(mBefore, 1000) }.none { it.id.toString() == mid })
        assertTrue(asUser(stranger) { source("encounter").changesSince(encBefore, 1000) }.none { it.id.toString() == enc })

        // alerta: vet e observador veem; tutor nunca
        val alertSeqBefore = alertBefore
        val alertRows = asUser(c.vet) { source("alert").changesSince(alertSeqBefore, 100000) }
        assertTrue(alertRows.any { (it.data?.let { d -> mapper.valueToTree<JsonNode>(d) })?.get("measurementId")?.stringValue() == mid })
        val observer = fx.observer(listOf(c.company), listOf(c.address))
        val observerView = asUser(observer) { source("encounter").changesSince(encBefore, 1000) }.single { it.id.toString() == enc }
        assertFalse(mapper.writeValueAsString(observerView.data).contains("Sigiloso"))
        val tutorUser = fx.tutorUser(c.tutor, listOf(c.company), listOf(c.address))
        assertTrue(asUser(tutorUser) { source("alert").changesSince(0, 100000) }.isEmpty())
        assertTrue(asUser(tutorUser) { source("measurement").changesSince(mBefore, 1000) }.any { it.id.toString() == mid })
        val otherTutor = fx.tutorUser(fx.tutor(c.company), listOf(c.company), listOf(c.address))
        assertTrue(asUser(otherTutor) { source("measurement").changesSince(mBefore, 1000) }.none { it.id.toString() == mid })
    }

    // ------------------------------------------------------------------ cadastro de animais

    @Test
    fun `animal traz contagem de alertas ativos por severidade e o filtro hasActiveAlerts`() {
        val c = ctx()
        val calm = fx.animal(c.address, c.tutor)
        val enc = post("/api/web/v1/encounters", c.vet, mapOf("animalId" to c.animal.toString(), "startedAt" to ago(30))).expect(201).text("id")
        post("/api/web/v1/encounters/$enc/measurements", c.vet, temperatureBody(39.8)).expect(201)
        val list = get("/api/web/v1/animals?addressId=${c.address}", c.vet).expect(200)["items"]
        val sick = list.single { it["id"].stringValue() == c.animal.toString() }
        assertEquals(1, sick["activeAlerts"]["warning"].intValue())
        assertEquals(0, sick["activeAlerts"]["critical"].intValue())
        assertEquals(0, list.single { it["id"].stringValue() == calm.toString() }["activeAlerts"]["warning"].intValue())

        val withAlerts = get("/api/web/v1/animals?addressId=${c.address}&hasActiveAlerts=true", c.vet).expect(200)["items"].map { it["id"].stringValue() }
        assertEquals(listOf(c.animal.toString()), withAlerts)
        val without = get("/api/web/v1/animals?addressId=${c.address}&hasActiveAlerts=false", c.vet).expect(200)["items"].map { it["id"].stringValue() }
        assertEquals(listOf(calm.toString()), without)
        assertEquals(1, get("/api/web/v1/animals/${c.animal}", c.vet).expect(200)["activeAlerts"]["warning"].intValue())

        // resolvido sai da contagem
        val alertId = get("/api/web/v1/alerts?animalId=${c.animal}", c.vet).expect(200)["items"][0]["id"].stringValue()
        post("/api/web/v1/alerts/$alertId/resolve", c.vet, mapOf("note" to "ok")).expect(200)
        assertEquals(0, get("/api/web/v1/animals/${c.animal}", c.vet).expect(200)["activeAlerts"]["warning"].intValue())

        // tutor: sempre zeros, sem expor alertas
        post("/api/web/v1/encounters/$enc/measurements", c.vet, temperatureBody(41.5)).expect(201)
        val tutor = fx.tutorUser(c.tutor, listOf(c.company), listOf(c.address))
        val own = get("/api/web/v1/animals/${c.animal}", tutor).expect(200)
        assertEquals(0, own["activeAlerts"]["critical"].intValue())
        assertEquals(1, get("/api/web/v1/animals/${c.animal}", c.vet).expect(200)["activeAlerts"]["critical"].intValue())
    }
}
