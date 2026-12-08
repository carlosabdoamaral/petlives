package com.carlosamaral.petlives.health

import com.carlosamaral.petlives.health.application.VaccinationPullSource
import com.carlosamaral.petlives.health.application.VaccinationSyncHandler
import com.carlosamaral.petlives.health.application.VaccineScheduleSource
import com.carlosamaral.petlives.shared.domain.ProblemException
import com.carlosamaral.petlives.shared.domain.Uuid7
import com.carlosamaral.petlives.shared.integration.ScheduleEvent
import com.carlosamaral.petlives.shared.integration.SyncOp
import com.carlosamaral.petlives.shared.integration.SyncOperationCommand
import com.carlosamaral.petlives.shared.integration.SyncStatus
import com.carlosamaral.petlives.support.ClinicalModulesTestBase
import com.carlosamaral.petlives.support.TestUser
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime
import java.util.UUID
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import tools.jackson.databind.node.ObjectNode

class VaccinationIntegrationTest : ClinicalModulesTestBase() {
    @Autowired lateinit var syncHandler: VaccinationSyncHandler
    @Autowired lateinit var pullSource: VaccinationPullSource
    @Autowired lateinit var scheduleSource: VaccineScheduleSource

    private val zone = ZoneId.of("America/Sao_Paulo")
    private val base = "/api/web/v1/vaccinations"

    private fun today(): LocalDate = LocalDate.now(zone)
    private fun at(daysAgo: Long): String = ZonedDateTime.of(today().minusDays(daysAgo), LocalTime.NOON, zone).toInstant().toString()
    private fun vaccineId(code: String) = jdbc.sql("SELECT id FROM vaccine WHERE code = :c").param("c", code).query(UUID::class.java).single()
    private fun protocolId(code: String) = jdbc.sql("SELECT id FROM vaccine_dose_protocol WHERE code = :c").param("c", code).query(UUID::class.java).single()

    private fun dog(w: com.carlosamaral.petlives.support.ClinicalWorld, birth: LocalDate? = today().minusYears(2)) =
        fx.animal(w.address, w.tutorId, "FEMALE", "DOG", birthDate = birth)

    private fun booster(animal: UUID, daysAgo: Long, lot: String = "L-${fx.next()}", extra: Map<String, Any?> = emptyMap()) =
        mapOf(
            "animalId" to animal.toString(), "vaccineId" to vaccineId("RAIVA_CAO").toString(), "doseKind" to "BOOSTER", "lotNumber" to lot,
            "eventAt" to at(daysAgo),
        ) + extra

    @Test
    fun `reforco calcula proxima dose pelo intervalo da vacina e carencia termina na maior`() {
        val w = world()
        val a = dog(w)
        val r = post(base, w.vet, booster(a, 10, extra = mapOf("milkWithdrawalDays" to 7, "meatWithdrawalDays" to 21, "route" to "SC"))).expect(201)
        assertEquals(today().minusDays(10).plusDays(365).toString(), r.text("nextDoseDueDate"))
        assertFalse(r["nextDoseAdjusted"].booleanValue())
        assertEquals(today().minusDays(10).plusDays(21).toString(), r.text("withdrawalEndsAt"))
        assertEquals("Reforço", r.text("doseLabel"))
        assertEquals("VET", r["authorship"]["author"]["profile"].stringValue())
        assertEquals(w.vet.id.toString(), r["responsibleVet"]["id"].stringValue())
    }

    @Test
    fun `R-20 carencia de leite e de carne tem data final propria`() {
        val w = world()
        val a = dog(w)
        val r = post(base, w.vet, booster(a, 10, extra = mapOf("milkWithdrawalDays" to 7, "meatWithdrawalDays" to 21))).expect(201)
        assertEquals(today().minusDays(10).plusDays(7).toString(), r.text("milkWithdrawalEndsAt"))
        assertEquals(today().minusDays(10).plusDays(21).toString(), r.text("meatWithdrawalEndsAt"))
        val none = post(base, w.vet, booster(a, 9, extra = mapOf("meatWithdrawalDays" to 3))).expect(201)
        assertTrue(none["milkWithdrawalEndsAt"] == null || none["milkWithdrawalEndsAt"].isNull)
        assertEquals(today().minusDays(9).plusDays(3).toString(), none.text("meatWithdrawalEndsAt"))
    }

    @Test
    fun `R-13 vacina inativa pode ser registrada, mas nao gera agenda nem com data informada`() {
        val w = world()
        val a = dog(w)
        // vacina de teste: inativa, mas com agenda e reforço anual (só a inatividade impede a próxima dose)
        val inactive = Uuid7.generate()
        jdbc.sql(
            "INSERT INTO vaccine (id, source_device, code, active, name, species_id, core, generates_schedule, booster_interval_days, validated, source) " +
                "VALUES (:id, 'SYSTEM', :c, false, 'Inativa de teste', (SELECT id FROM species WHERE code = 'DOG'), false, true, 365, false, 'teste')",
        ).param("id", inactive).param("c", "INATIVA-${fx.next()}").update()
        val body = booster(a, 5) + ("vaccineId" to inactive.toString())
        val r = post(base, w.vet, body).expect(201)
        assertTrue(r["nextDoseDueDate"] == null || r["nextDoseDueDate"].isNull)
        val manual = post(base, w.vet, body + mapOf("id" to Uuid7.generate().toString(), "nextDoseDueDate" to today().plusDays(30).toString())).expect(201)
        assertTrue(manual["nextDoseDueDate"] == null || manual["nextDoseDueDate"].isNull)
        assertFalse(manual["nextDoseAdjusted"].booleanValue())
        // vacina inexistente continua sendo 400
        post(base, w.vet, body + ("vaccineId" to Uuid7.generate().toString())).expect(400)
    }

    @Test
    fun `T-06 alerta de vacina usa o rotulo da proxima dose do protocolo ou Reforco`() {
        val w = world()
        val a = dog(w, today().minusDays(50))
        val series = post(
            base, w.vet,
            mapOf(
                "animalId" to a.toString(), "vaccineId" to vaccineId("V8_V10").toString(), "doseProtocolId" to protocolId("V8_V10-D1").toString(),
                "doseKind" to "SERIES_DOSE", "lotNumber" to "T6-${fx.next()}", "eventAt" to at(30),
            ),
        ).expect(201).text("id")
        val horizon = today().plusDays(30)
        assertEquals("2ª dose", scheduleSource.candidates(Instant.now(), horizon).first { it.subjectId.toString() == series }.context["doseLabel"])
        val b = dog(w)
        val booster = post(base, w.vet, booster(b, 380)).expect(201).text("id")
        assertEquals("Reforço", scheduleSource.candidates(Instant.now(), horizon).first { it.subjectId.toString() == booster }.context["doseLabel"])
    }

    @Test
    fun `dose da serie usa o intervalo da proxima dose e data informada marca ajuste`() {
        val w = world()
        val a = dog(w, today().minusDays(50))
        val body = mapOf(
            "animalId" to a.toString(), "vaccineId" to vaccineId("V8_V10").toString(), "doseProtocolId" to protocolId("V8_V10-D1").toString(),
            "doseKind" to "SERIES_DOSE", "lotNumber" to "S-${fx.next()}", "eventAt" to at(2),
        )
        val r = post(base, w.vet, body).expect(201)
        assertEquals("1ª dose", r.text("doseLabel"))
        assertEquals(1, r["doseNumber"].intValue())
        assertEquals(today().minusDays(2).plusDays(21).toString(), r.text("nextDoseDueDate"))
        val custom = today().plusDays(10).toString()
        val adj = post(base, w.vet, body + mapOf("id" to Uuid7.generate().toString(), "nextDoseDueDate" to custom)).expect(201)
        assertEquals(custom, adj.text("nextDoseDueDate"))
        assertTrue(adj["nextDoseAdjusted"].booleanValue())
        // série sem protocolo e reforço com protocolo são inválidos
        post(base, w.vet, body - "doseProtocolId").expect(400)
        post(base, w.vet, booster(a, 1, extra = mapOf("doseProtocolId" to protocolId("V8_V10-D1").toString()))).expect(400)
    }

    @Test
    fun `lote vencido antes da aplicacao e 422 lot-expired`() {
        val w = world()
        val a = dog(w)
        post(base, w.vet, booster(a, 5, extra = mapOf("lotExpiryDate" to today().minusDays(6).toString()))).expectProblem(422, "lot-expired")
        post(base, w.vet, booster(a, 5, extra = mapOf("lotExpiryDate" to today().minusDays(5).toString()))).expect(201)
    }

    @Test
    fun `vacina de outra especie e invalida e evento no futuro e rejeitado`() {
        val w = world()
        val cat = fx.animal(w.address, w.tutorId, "FEMALE", "CAT")
        post(base, w.vet, booster(cat, 3)).expectProblem(422, "invalid-links")
        post(base, w.vet, booster(dog(w), 3, extra = mapOf("eventAt" to nowPlus(90)))).expectProblem(422, "event-in-future")
    }

    @Test
    fun `administrador nao cria, observador e tutor nao escrevem e escopo responde 404`() {
        val w = world()
        val a = dog(w)
        post(base, w.admin, booster(a, 3)).expectProblem(403, "admin-cannot-record-clinical")
        post(base, w.observer, booster(a, 3)).expectProblem(403, "forbidden")
        post(base, w.tutorUser, booster(a, 3)).expectProblem(403, "forbidden")
        post(base, otherVet(), booster(a, 3)).expectProblem(404, "not-found")
        val id = post(base, w.vet, booster(a, 3)).expect(201).text("id")
        assertEquals(listOf(id), get("/api/web/v1/animals/$a/vaccinations", w.observer).expect(200).body!!.ids())
        get("/api/web/v1/animals/$a/vaccinations", otherVet()).expectProblem(404, "not-found")
        assertEquals(0, get("$base?addressId=${w.address}", otherVet()).expect(200)["items"].size())
        get("$base?addressId=${w.address}", w.admin).expect(200)
        get(base, w.tutorUser).expectProblem(403, "forbidden")
    }

    @Test
    fun `observador le vacinacao sem dados pessoais de tutor`() {
        val w = world()
        val a = dog(w)
        post(base, w.vet, booster(a, 3)).expect(201)
        val items = get("/api/web/v1/animals/$a/vaccinations", w.observer).expect(200)["items"]
        val animal = items[0]["animal"]
        assertTrue(animal["tutor"] == null || animal["tutor"].isNull, "observador não recebe tutor: $animal")
    }

    @Test
    fun `id repetido com mesmo conteudo devolve 200 e com outro 409`() {
        val w = world()
        val a = dog(w)
        val b = booster(a, 3, extra = mapOf("id" to Uuid7.generate().toString()))
        post(base, w.vet, b).expect(201)
        post(base, w.vet, b).expect(200)
        post(base, w.vet, b + ("lotNumber" to "OUTRO")).expectProblem(409, "id-already-used")
    }

    @Test
    fun `filtros de lote vacina e periodo`() {
        val w = world()
        val a = dog(w)
        val lot = "LOTE-${fx.next()}"
        post(base, w.vet, booster(a, 3, lot)).expect(201)
        post(base, w.vet, booster(a, 40)).expect(201)
        val byLot = get("$base?lotNumber=$lot&addressId=${w.address}", w.vet).expect(200)["items"]
        assertEquals(1, byLot.size())
        val period = get("$base?addressId=${w.address}&from=${today().minusDays(10)}&to=${today()}", w.vet).expect(200)["items"]
        assertEquals(1, period.size())
        get("$base?from=ontem", w.vet).expect(400)
    }

    @Test
    fun `correcao gera nova versao, admin mantem o veterinario responsavel e a listagem traz so a vigente`() {
        val w = world()
        val a = dog(w)
        val first = post(base, w.vet, booster(a, 3)).expect(201)
        val id = first.text("id")
        val fixed = post("$base/$id/corrections", w.admin, booster(a, 3, "L-CORRIGIDO", mapOf("correctionReason" to "Lote digitado errado"))).expect(201)
        assertEquals(id, fixed.text("previousVersionId"))
        assertEquals("L-CORRIGIDO", fixed.text("lotNumber"))
        assertEquals("ADMIN", fixed["authorship"]["author"]["profile"].stringValue())
        assertEquals(w.vet.id.toString(), fixed["responsibleVet"]["id"].stringValue())
        assertTrue(get("/api/web/v1/animals/$a/vaccinations", w.vet).expect(200).let { it["items"].size() } == 1)
        assertEquals(listOf(fixed.text("id")), get("/api/web/v1/animals/$a/vaccinations", w.vet).expect(200).body!!.ids())
        post("$base/${fixed.text("id")}/corrections", w.vet, booster(a, 3)).expect(400)
        post("$base/${fixed.text("id")}/corrections", w.observer, booster(a, 3, extra = mapOf("correctionReason" to "xxxxxx"))).expectProblem(403, "forbidden")
        post("$base/$id/corrections", otherVet(), booster(a, 3, extra = mapOf("correctionReason" to "tentativa"))).expectProblem(404, "not-found")
    }

    @Test
    fun `segunda correcao da mesma versao e aceita e marcada como divergente`() {
        val w = world()
        val a = dog(w)
        val id = post(base, w.vet, booster(a, 3)).expect(201).text("id")
        val c1 = post("$base/$id/corrections", w.vet, booster(a, 3, "L-A", mapOf("correctionReason" to "primeira correção"))).expect(201).text("id")
        val c2 = post("$base/$id/corrections", w.admin, booster(a, 3, "L-B", mapOf("correctionReason" to "segunda correção"))).expect(201).text("id")
        val flags = jdbc.sql("SELECT id, divergent_correction FROM vaccination WHERE id IN (:a, :b)")
            .param("a", UUID.fromString(c1)).param("b", UUID.fromString(c2)).query { rs, _ -> rs.getString("id") to rs.getBoolean("divergent_correction") }.list().toMap()
        assertEquals(mapOf(c1 to true, c2 to true), flags)
    }

    @Test
    fun `corrigir versao preterida e 422`() {
        val w = world()
        val a = dog(w)
        val id = post(base, w.vet, booster(a, 3)).expect(201).text("id")
        val c1 = post("$base/$id/corrections", w.vet, booster(a, 3, "L-A", mapOf("correctionReason" to "primeira correção"))).expect(201).text("id")
        val c2 = post("$base/$id/corrections", w.admin, booster(a, 3, "L-B", mapOf("correctionReason" to "segunda correção"))).expect(201).text("id")
        chooseVersion(w.admin, "vaccination", UUID.fromString(id), UUID.fromString(c1)).expect(200)
        assertTrue(jdbc.sql("SELECT rejected_by_conflict_id IS NOT NULL FROM vaccination WHERE id = :i").param("i", UUID.fromString(c2)).query(Boolean::class.java).single())
        post("$base/$c2/corrections", w.vet, booster(a, 3, extra = mapOf("correctionReason" to "tentativa"))).expectProblem(422, "version-rejected")
        assertEquals(listOf(c1), get("/api/web/v1/animals/$a/vaccinations", w.vet).expect(200).body!!.ids())
    }

    @Test
    fun `vacinacao e imutavel no banco`() {
        val w = world()
        val id = UUID.fromString(post(base, w.vet, booster(dog(w), 3)).expect(201).text("id"))
        assertTrue(runCatching { jdbc.sql("UPDATE vaccination SET lot_number = 'x' WHERE id = :id").param("id", id).update() }.isFailure)
        assertTrue(runCatching { jdbc.sql("DELETE FROM vaccination WHERE id = :id").param("id", id).update() }.isFailure)
    }

    @Test
    fun `agenda classifica vencida, a vencer e programada e dose posterior atende a anterior`() {
        val w = world()
        val overdue = dog(w)
        val soon = dog(w)
        val later = dog(w)
        val done = dog(w)
        post(base, w.vet, booster(overdue, 380)).expect(201) // próxima = 15 dias atrás
        post(base, w.vet, booster(soon, 355)).expect(201) // próxima = daqui a 10 dias (antecedência da espécie = 15)
        post(base, w.vet, booster(later, 300)).expect(201) // daqui a 65 dias
        post(base, w.vet, booster(done, 380)).expect(201)
        post(base, w.vet, booster(done, 1)).expect(201) // dose posterior substitui a vencida

        val agenda = get("$base/agenda?addressId=${w.address}&horizonDays=90", w.vet).expect(200)["items"]
        fun statusOf(animal: UUID) = agenda.filter { it["animal"]["id"].stringValue() == animal.toString() }.map { it["status"].stringValue() }
        assertEquals(listOf("OVERDUE"), statusOf(overdue))
        assertEquals(listOf("DUE_SOON"), statusOf(soon))
        assertEquals(listOf("SCHEDULED"), statusOf(later))
        assertEquals(emptyList<String>(), statusOf(done), "só a última dose é sujeito da agenda e vence daqui a 364 dias (fora do horizonte)")
        val over = agenda.first { it["animal"]["id"].stringValue() == overdue.toString() }
        assertEquals(15, over["daysOverdue"].intValue())
        assertTrue(over["daysUntil"].isNull)
        val only = get("$base/agenda?addressId=${w.address}&status=OVERDUE", w.observer).expect(200)["items"]
        assertEquals(listOf(overdue.toString()), only.map { it["animal"]["id"].stringValue() })
        get("$base/agenda?status=XYZ", w.vet).expect(400)
        assertEquals(0, get("$base/agenda?addressId=${w.address}", otherVet()).expect(200)["items"].size())
        get("$base/agenda", w.tutorUser).expectProblem(403, "forbidden")
    }

    @Test
    fun `candidatos de agenda trazem a ultima dose, antecedencia da especie e marcam a superada`() {
        val w = world()
        val a = dog(w)
        val old = post(base, w.vet, booster(a, 380)).expect(201).text("id")
        val horizon = today().plusDays(30)
        val before = scheduleSource.candidates(Instant.now(), horizon).first { it.subjectId.toString() == old }
        assertEquals(ScheduleEvent.VACCINE_NEXT_DOSE_DUE, before.event)
        assertFalse(before.satisfied)
        assertEquals(a, before.animalId)
        assertEquals(w.address, before.addressId)
        assertEquals(today().minusDays(15), before.dueDate)
        assertEquals(15, before.sourceValues["species.vaccineAlertLeadDays"]!!.toInt())
        val newer = post(base, w.vet, booster(a, 1)).expect(201).text("id")
        val after = scheduleSource.candidates(Instant.now(), horizon)
        assertTrue(after.first { it.subjectId.toString() == old }.satisfied)
        assertTrue(after.none { it.subjectId.toString() == newer }, "próxima dose só daqui a ~1 ano: fora do horizonte")
    }

    @Test
    fun `sync aplica, duplica, rejeita conteudo diferente e delete, e o pull respeita escopo`() {
        val w = world()
        val a = dog(w)
        val id = Uuid7.generate()
        val payload = mapper.valueToTree<ObjectNode>(
            mapOf("animalId" to a.toString(), "vaccineId" to vaccineId("RAIVA_CAO").toString(), "doseKind" to "BOOSTER", "lotNumber" to "SYNC-1"),
        )
        val eventAt = Instant.now().minusSeconds(3600).truncatedTo(java.time.temporal.ChronoUnit.SECONDS)
        fun cmd(op: SyncOp = SyncOp.UPSERT, p: ObjectNode = payload) = SyncOperationCommand(
            UUID.randomUUID(), "vaccination", op, id, null, null, p, eventAt, Instant.now(), true, "dev-1",
        )
        val first = asUser(w.vet) { syncHandler.apply(cmd()) }
        assertEquals(SyncStatus.APPLIED, first.status)
        assertEquals(1L, first.version)
        assertTrue(jdbc.sql("SELECT recorded_offline FROM vaccination WHERE id = :id").param("id", id).query(Boolean::class.java).single())
        assertEquals(SyncStatus.DUPLICATE, asUser(w.vet) { syncHandler.apply(cmd()) }.status)
        val ex = runCatching { asUser(w.vet) { syncHandler.apply(cmd(p = payload.deepCopy().put("lotNumber", "SYNC-2"))) } }.exceptionOrNull() as ProblemException
        assertEquals("immutable-record", ex.type.slug)
        val del = runCatching { asUser(w.vet) { syncHandler.apply(cmd(SyncOp.DELETE)) } }.exceptionOrNull() as ProblemException
        assertEquals("immutable-record", del.type.slug)

        fun pulled(user: TestUser) = asUser(user) { pullSource.changesSince(0, 100000) }.map { it.id }
        assertTrue(id in pulled(w.vet))
        assertTrue(id in pulled(w.observer))
        assertTrue(id in pulled(w.tutorUser))
        assertFalse(id in pulled(otherVet()))
        assertNotNull(pullSource.entity)
    }
}
