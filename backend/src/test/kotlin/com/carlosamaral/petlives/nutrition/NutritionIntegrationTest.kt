package com.carlosamaral.petlives.nutrition

import com.carlosamaral.petlives.nutrition.application.FeedingExecutionPullSource
import com.carlosamaral.petlives.nutrition.application.FeedingExecutionSyncHandler
import com.carlosamaral.petlives.nutrition.application.FeedingOccurrenceSource
import com.carlosamaral.petlives.nutrition.application.FeedingPlanItemPullSource
import com.carlosamaral.petlives.nutrition.application.FeedingPlanPullSource
import com.carlosamaral.petlives.nutrition.application.FeedingPlanSyncHandler
import com.carlosamaral.petlives.nutrition.application.FeedingPlanVersionPullSource
import com.carlosamaral.petlives.shared.domain.ProblemException
import com.carlosamaral.petlives.shared.domain.Uuid7
import com.carlosamaral.petlives.shared.integration.ScheduleEvent
import com.carlosamaral.petlives.shared.integration.SyncOp
import com.carlosamaral.petlives.shared.integration.SyncOperationCommand
import com.carlosamaral.petlives.shared.integration.SyncStatus
import com.carlosamaral.petlives.support.ClinicalModulesTestBase
import com.carlosamaral.petlives.support.ClinicalWorld
import com.carlosamaral.petlives.support.TestUser
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.temporal.ChronoUnit
import java.util.UUID
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import tools.jackson.databind.JsonNode
import tools.jackson.databind.node.ObjectNode

class NutritionIntegrationTest : ClinicalModulesTestBase() {
    @Autowired lateinit var planSync: FeedingPlanSyncHandler
    @Autowired lateinit var execSync: FeedingExecutionSyncHandler
    @Autowired lateinit var planPull: FeedingPlanPullSource
    @Autowired lateinit var versionPull: FeedingPlanVersionPullSource
    @Autowired lateinit var itemPull: FeedingPlanItemPullSource
    @Autowired lateinit var execPull: FeedingExecutionPullSource
    @Autowired lateinit var occurrenceSource: FeedingOccurrenceSource

    private val zone = ZoneId.of("America/Sao_Paulo")
    private fun today(): LocalDate = LocalDate.now(zone)
    private fun day(offset: Long): LocalDate = today().plusDays(offset)
    private fun slot(date: LocalDate, time: String = "08:00"): Instant = ZonedDateTime.of(date, LocalTime.parse(time), zone).toInstant()
    private fun food(): UUID = jdbc.sql("SELECT id FROM food WHERE active AND deleted_at IS NULL ORDER BY code LIMIT 1").query(UUID::class.java).single()

    private fun item(times: List<String> = listOf("08:00", "20:00"), qty: Double = 150.0) =
        mapOf("foodId" to food().toString(), "quantity" to qty, "unit" to "g", "scheduleTimes" to times, "notes" to "Ração seca")

    private fun versionInput(validFrom: LocalDate, items: List<Map<String, Any?>> = listOf(item()), extra: Map<String, Any?> = emptyMap()) =
        mapOf("validFrom" to validFrom.toString(), "goal" to "MAINTENANCE", "prescribedAt" to nowMinus(30), "items" to items) + extra

    private fun planBody(animal: UUID, version: Map<String, Any?>, extra: Map<String, Any?> = emptyMap()) =
        mapOf("animalId" to animal.toString(), "version" to version) + extra

    private fun dog(w: ClinicalWorld) = fx.animal(w.address, w.tutorId, "MALE", "DOG")

    private fun createPlan(w: ClinicalWorld, animal: UUID = dog(w), validFrom: LocalDate = day(-5), items: List<Map<String, Any?>> = listOf(item())): JsonNode =
        post("/api/web/v1/feeding-plans", w.vet, planBody(animal, versionInput(validFrom, items))).expect(201).body!!

    private fun JsonNode.text(field: String): String = this[field].stringValue()

    private fun itemId(plan: JsonNode, index: Int = 0): UUID = UUID.fromString(plan["currentVersion"]["items"][index]["id"].stringValue())

    private fun execBody(itemId: UUID, scheduledAt: Instant, status: String = "DONE", extra: Map<String, Any?> = emptyMap()) =
        mapOf("planItemId" to itemId.toString(), "scheduledAt" to scheduledAt.toString(), "status" to status, "eventAt" to nowMinus(10)) + extra

    // ------------------------------------------------------------------ F1 a F4

    @Test
    fun `vet cria plano com versao e itens, horarios ordenados`() {
        val w = world()
        val a = dog(w)
        val r = post("/api/web/v1/feeding-plans", w.vet, planBody(a, versionInput(day(-1), listOf(item(listOf("20:00", "08:00")))))).expect(201)
        assertEquals("ACTIVE", r.text("status"))
        assertEquals(1, r["currentVersion"]["versionNumber"].intValue())
        assertEquals(listOf("08:00", "20:00"), r["currentVersion"]["items"][0]["scheduleTimes"].map { it.stringValue() })
        assertEquals("VET", r["currentVersion"]["prescribedBy"]["profile"].stringValue())
        assertEquals(1, r["versions"].size())
        assertEquals(r.text("id"), get("/api/web/v1/feeding-plans/${r.text("id")}", w.observer).expect(200).text("id"))
        assertEquals(listOf(r.text("id")), get("/api/web/v1/animals/$a/feeding-plans", w.tutorUser).expect(200).body!!.map { it["id"].stringValue() })
    }

    @Test
    fun `validacoes do plano`() {
        val w = world()
        val a = dog(w)
        val base = "/api/web/v1/feeding-plans"
        post(base, w.vet, planBody(a, versionInput(day(0), emptyList()))).expect(400)
        post(base, w.vet, planBody(a, versionInput(day(0), listOf(item(qty = 0.0))))).expect(400)
        post(base, w.vet, planBody(a, versionInput(day(0), listOf(item(listOf("8h")))))).expect(400)
        post(base, w.vet, planBody(a, versionInput(day(0), listOf(item(emptyList()))))).expect(400)
        post(base, w.vet, planBody(a, versionInput(day(0), listOf(item(listOf("08:00", "08:00")))))).expect(400)
        post(base, w.vet, planBody(a, versionInput(day(0), extra = mapOf("validTo" to day(-1).toString())))).expect(400)
        post(base, w.vet, planBody(a, versionInput(day(0), listOf(item() + ("foodId" to UUID.randomUUID().toString()))))).expect(400)
        post(base, w.vet, planBody(a, versionInput(day(0), extra = mapOf("prescribedAt" to nowPlus(120))))).expectProblem(422, "event-in-future")
        post(base, w.vet, mapOf("animalId" to a.toString())).expect(400)
    }

    @Test
    fun `perfis, escopo e um plano ativo por animal`() {
        val w = world()
        val a = dog(w)
        val body = planBody(a, versionInput(day(-1)))
        post("/api/web/v1/feeding-plans", w.admin, body).expectProblem(403, "admin-cannot-record-clinical")
        post("/api/web/v1/feeding-plans", w.observer, body).expectProblem(403, "forbidden")
        post("/api/web/v1/feeding-plans", w.tutorUser, body).expectProblem(403, "forbidden")
        post("/api/web/v1/feeding-plans", otherVet(), body).expectProblem(404, "not-found")
        val plan = post("/api/web/v1/feeding-plans", w.vet, body).expect(201)
        post("/api/web/v1/feeding-plans", w.vet, body).expectProblem(409, "feeding-plan-already-active")
        get("/api/web/v1/feeding-plans/${plan.text("id")}", otherVet()).expectProblem(404, "not-found")
        get("/api/web/v1/animals/$a/feeding-plans", otherVet()).expectProblem(404, "not-found")
        // tutor de outro animal não vê
        val otherTutorAnimal = fx.animal(w.address, fx.tutor(w.company), "MALE", "DOG")
        get("/api/web/v1/animals/$otherTutorAnimal/feeding-plans", w.tutorUser).expectProblem(404, "not-found")
    }

    @Test
    fun `id repetido no plano devolve 200 com o mesmo conteudo e 409 com outro`() {
        val w = world()
        val a = dog(w)
        val body = planBody(a, versionInput(day(-1)), mapOf("id" to Uuid7.generate().toString()))
        post("/api/web/v1/feeding-plans", w.vet, body).expect(201)
        post("/api/web/v1/feeding-plans", w.vet, body).expect(200)
        post("/api/web/v1/feeding-plans", w.vet, planBody(a, versionInput(day(-1), extra = mapOf("goal" to "WEIGHT_LOSS")), mapOf("id" to body["id"]))).expectProblem(409, "id-already-used")
    }

    @Test
    fun `nova versao encerra a anterior no dia anterior e exige motivo`() {
        val w = world()
        val plan = createPlan(w, validFrom = day(-10))
        val id = plan.text("id")
        val bad = versionInput(day(-3))
        post("/api/web/v1/feeding-plans/$id/versions", w.vet, bad).expect(400) // sem motivo
        post("/api/web/v1/feeding-plans/$id/versions", w.vet, versionInput(day(-10), extra = mapOf("changeReason" to "Mesma data"))).expect(400)
        post("/api/web/v1/feeding-plans/$id/versions", w.admin, versionInput(day(-3), extra = mapOf("changeReason" to "Ajuste de dose"))).expectProblem(403, "admin-cannot-record-clinical")
        post("/api/web/v1/feeding-plans/$id/versions", w.observer, versionInput(day(-3), extra = mapOf("changeReason" to "Ajuste de dose"))).expectProblem(403, "forbidden")
        post("/api/web/v1/feeding-plans/$id/versions", otherVet(), versionInput(day(-3), extra = mapOf("changeReason" to "Ajuste de dose"))).expectProblem(404, "not-found")
        val v2Id = Uuid7.generate().toString()
        // Mesmo corpo (inclusive `prescribedAt`) no reenvio idempotente: montar uma vez evita virar o segundo entre as chamadas.
        val v2Input = versionInput(day(-3), listOf(item(listOf("07:00"), 200.0)), mapOf("id" to v2Id, "changeReason" to "Ajuste de dose"))
        val v2 = post("/api/web/v1/feeding-plans/$id/versions", w.vet, v2Input).expect(201)
        assertEquals(2, v2["currentVersion"]["versionNumber"].intValue())
        assertEquals("Ajuste de dose", v2["currentVersion"]["changeReason"].stringValue())
        assertEquals(day(-4).toString(), v2["versions"][0]["effectiveValidTo"].stringValue())
        assertTrue(v2["versions"][1]["effectiveValidTo"].isNull)
        assertEquals("ACTIVE", v2.text("status"))
        post("/api/web/v1/feeding-plans/$id/versions", w.vet, v2Input).expect(200)
        val changed = v2Input + ("items" to listOf(item(listOf("07:00"), 999.0)))
        post("/api/web/v1/feeding-plans/$id/versions", w.vet, changed).expectProblem(409, "id-already-used")
        assertEquals(2, jdbc.sql("SELECT count(*) FROM feeding_plan_version WHERE plan_id = :p").param("p", UUID.fromString(id)).query(Int::class.java).single())
    }

    @Test
    fun `plano com versao vigente encerrada aparece como ENDED e permite novo plano`() {
        val w = world()
        val a = dog(w)
        val old = post("/api/web/v1/feeding-plans", w.vet, planBody(a, versionInput(day(-10), extra = mapOf("validTo" to day(-2).toString())))).expect(201)
        assertEquals("ENDED", old.text("status"))
        val fresh = post("/api/web/v1/feeding-plans", w.vet, planBody(a, versionInput(day(-1)))).expect(201)
        assertEquals("ACTIVE", fresh.text("status"))
        assertEquals("ENDED", jdbc.sql("SELECT status FROM feeding_plan WHERE id = :id").param("id", UUID.fromString(old.text("id"))).query(String::class.java).single())
        assertEquals(setOf(old.text("id"), fresh.text("id")), get("/api/web/v1/animals/$a/feeding-plans", w.vet).expect(200).body!!.map { it["id"].stringValue() }.toSet())
    }

    @Test
    fun `plano e versoes sao imutaveis no banco, so status e versao vigente mudam no cabecalho`() {
        val w = world()
        val plan = createPlan(w)
        val versionId = UUID.fromString(plan["currentVersion"]["id"].stringValue())
        assertTrue(runCatching { jdbc.sql("UPDATE feeding_plan_version SET goal = 'OTHER' WHERE id = :id").param("id", versionId).update() }.isFailure)
        assertTrue(runCatching { jdbc.sql("DELETE FROM feeding_plan_version WHERE id = :id").param("id", versionId).update() }.isFailure)
        assertTrue(runCatching { jdbc.sql("UPDATE feeding_plan_item SET quantity = 1 WHERE id = :id").param("id", itemId(plan)).update() }.isFailure)
        assertTrue(runCatching { jdbc.sql("UPDATE feeding_plan SET address_id = address_id, animal_id = :a WHERE id = :id").param("id", UUID.fromString(plan.text("id"))).param("a", UUID.randomUUID()).update() }.isFailure)
    }

    // ------------------------------------------------------------------ F5

    @Test
    fun `ocorrencias calculadas com estado e troca de versao`() {
        val w = world()
        val plan = createPlan(w, validFrom = day(-6), items = listOf(item(listOf("08:00", "20:00"))))
        val id = plan.text("id")
        val item1 = itemId(plan)
        post("/api/web/v1/feeding-executions", w.vet, execBody(item1, slot(day(-6)))).expect(201)
        val d6 = get("/api/web/v1/feeding-plans/$id/occurrences?from=${day(-6)}&to=${day(-6)}", w.vet).expect(200).body!!
        assertEquals(listOf("DONE", "LATE"), d6.map { it["state"].stringValue() })
        assertEquals(slot(day(-6)).toString(), d6[0]["scheduledAt"].stringValue())
        assertEquals("DONE", d6[0]["execution"]["status"].stringValue())
        assertTrue(d6[0]["lateMinutes"].isNull)
        assertTrue(d6[1]["lateMinutes"].longValue() > 0)
        val future = get("/api/web/v1/feeding-plans/$id/occurrences?from=${day(1)}&to=${day(1)}", w.tutorUser).expect(200).body!!
        assertEquals(listOf("PENDING", "PENDING"), future.map { it["state"].stringValue() })
        assertEquals(0, get("/api/web/v1/feeding-plans/$id/occurrences?from=${day(-100)}&to=${day(-100)}", w.vet).expect(200).body!!.size())
        // nova versão a partir de -3: dias anteriores seguem a versão 1, depois só 07:00
        post("/api/web/v1/feeding-plans/$id/versions", w.vet, versionInput(day(-3), listOf(item(listOf("07:00"))), mapOf("changeReason" to "Novo horário"))).expect(201)
        val mixed = get("/api/web/v1/feeding-plans/$id/occurrences?from=${day(-4)}&to=${day(-3)}", w.vet).expect(200).body!!
        assertEquals(listOf(day(-4), day(-4), day(-3)).map { it.toString() }, mixed.map { Instant.parse(it["scheduledAt"].stringValue()).atZone(zone).toLocalDate().toString() })
        get("/api/web/v1/feeding-plans/$id/occurrences?from=${day(-40)}&to=${day(0)}", w.vet).expect(400)
        get("/api/web/v1/feeding-plans/$id/occurrences", otherVet()).expectProblem(404, "not-found")
    }

    // ------------------------------------------------------------------ F6 e R5

    @Test
    fun `execucao valida a ocorrencia, os campos obrigatorios e a idempotencia por horario`() {
        val w = world()
        val plan = createPlan(w)
        val item = itemId(plan)
        val at = slot(day(-2))
        val first = post("/api/web/v1/feeding-executions", w.vet, execBody(item, at)).expect(201)
        assertEquals("WEB_PORTAL", first["authorship"]["sourceDevice"].stringValue())
        assertEquals(at.toString(), first.text("scheduledAt"))
        // mesmo conteúdo em outra chamada: 200 com a existente; conteúdo diferente: 409
        val again = post("/api/web/v1/feeding-executions", w.vet, execBody(item, at)).expect(200)
        assertEquals(first.text("id"), again.text("id"))
        post("/api/web/v1/feeding-executions", w.vet, execBody(item, at, "NOT_DONE", mapOf("notDoneReason" to "Recusou"))).expectProblem(409, "execution-already-recorded")
        // fora da grade
        post("/api/web/v1/feeding-executions", w.vet, execBody(item, slot(day(-2), "09:30"))).expectProblem(422, "not-a-scheduled-occurrence")
        post("/api/web/v1/feeding-executions", w.vet, execBody(item, slot(day(-9)))).expectProblem(422, "not-a-scheduled-occurrence")
        // obrigatórios
        post("/api/web/v1/feeding-executions", w.vet, execBody(item, slot(day(-2), "20:00"), "PARTIAL")).expect(400)
        post("/api/web/v1/feeding-executions", w.vet, execBody(item, slot(day(-2), "20:00"), "NOT_DONE")).expect(400)
        val partial = post("/api/web/v1/feeding-executions", w.vet, execBody(item, slot(day(-2), "20:00"), "PARTIAL", mapOf("actualQuantity" to 80))).expect(201)
        assertEquals(80.0, partial["actualQuantity"].decimalValue().toDouble(), 0.001)
        post("/api/web/v1/feeding-executions", w.vet, execBody(item, slot(day(-1)) , "DONE", mapOf("eventAt" to nowPlus(60)))).expectProblem(422, "event-in-future")
        post("/api/web/v1/feeding-executions", w.vet, execBody(UUID.randomUUID(), at)).expectProblem(404, "not-found")
        // id repetido com outro conteúdo
        val id = Uuid7.generate().toString()
        post("/api/web/v1/feeding-executions", w.admin, execBody(item, slot(day(-1)), "DONE", mapOf("id" to id))).expect(201)
        post("/api/web/v1/feeding-executions", w.admin, execBody(item, slot(day(-1)), "DONE", mapOf("id" to id))).expect(200)
        post("/api/web/v1/feeding-executions", w.admin, execBody(item, slot(day(-1)), "NOT_DONE", mapOf("id" to id, "notDoneReason" to "x"))).expectProblem(409, "id-already-used")
    }

    @Test
    fun `tutor marca execucao dos proprios animais com origem TUTOR_PORTAL, observador nao marca`() {
        val w = world()
        val plan = createPlan(w)
        val item = itemId(plan)
        val r = post("/api/web/v1/feeding-executions", w.tutorUser, execBody(item, slot(day(-1)))).expect(201)
        assertEquals("TUTOR_PORTAL", r["authorship"]["sourceDevice"].stringValue())
        assertEquals("TUTOR", r["authorship"]["author"]["profile"].stringValue())
        post("/api/web/v1/feeding-executions", w.observer, execBody(item, slot(day(-1), "20:00"))).expectProblem(403, "forbidden")
        // tutor de outro animal: 404
        val other = fx.tutorUser(fx.tutor(w.company), listOf(w.company), listOf(w.address))
        post("/api/web/v1/feeding-executions", other, execBody(item, slot(day(-1), "20:00"))).expectProblem(404, "not-found")
        post("/api/web/v1/feeding-executions", otherVet(), execBody(item, slot(day(-1), "20:00"))).expectProblem(404, "not-found")
        // observador vê a execução do tutor sem identificar o autor
        val seen = get("/api/web/v1/feeding-plans/${plan.text("id")}/occurrences?from=${day(-1)}&to=${day(-1)}", w.observer).expect(200).body!!
        val authorship = seen[0]["execution"]["authorship"]["author"]
        assertTrue(authorship["id"].isNull)
        assertTrue(authorship["name"].isNull)
        assertEquals("TUTOR", authorship["profile"].stringValue())
        // vet vê o autor
        val vetView = get("/api/web/v1/feeding-plans/${plan.text("id")}/occurrences?from=${day(-1)}&to=${day(-1)}", w.vet).expect(200).body!!
        assertEquals(w.tutorUser.id.toString(), vetView[0]["execution"]["authorship"]["author"]["id"].stringValue())
    }

    @Test
    fun `correcao de execucao por tutor so nas proprias, por vet e admin, e divergente na segunda`() {
        val w = world()
        val plan = createPlan(w)
        val item = itemId(plan)
        val byTutor = post("/api/web/v1/feeding-executions", w.tutorUser, execBody(item, slot(day(-1)))).expect(201)
        val byVet = post("/api/web/v1/feeding-executions", w.vet, execBody(item, slot(day(-1), "20:00"))).expect(201)
        val fix = { id: String, user: TestUser, extra: Map<String, Any?> ->
            post("/api/web/v1/feeding-executions/$id/corrections", user, execBody(item, slot(day(-1)), "PARTIAL", mapOf("actualQuantity" to 50) + extra))
        }
        post("/api/web/v1/feeding-executions/${byVet.text("id")}/corrections", w.tutorUser, execBody(item, slot(day(-1), "20:00"), "NOT_DONE", mapOf("notDoneReason" to "x", "correctionReason" to "tentativa"))).expectProblem(403, "forbidden")
        fix(byTutor.text("id"), w.tutorUser, emptyMap()).expect(400) // motivo obrigatório
        val c1 = fix(byTutor.text("id"), w.tutorUser, mapOf("correctionReason" to "Ofereci só metade")).expect(201)
        assertEquals(byTutor.text("id"), c1.text("previousVersionId"))
        assertEquals("TUTOR_PORTAL", c1["authorship"]["sourceDevice"].stringValue())
        fix(byTutor.text("id"), w.observer, mapOf("correctionReason" to "xxxxxx")).expectProblem(403, "forbidden")
        fix(byTutor.text("id"), otherVet(), mapOf("correctionReason" to "tentativa")).expectProblem(404, "not-found")
        val c2 = fix(byTutor.text("id"), w.admin, mapOf("correctionReason" to "Conferido pelo admin")).expect(201)
        assertTrue(c2["divergentCorrection"].booleanValue())
        assertTrue(jdbc.sql("SELECT divergent_correction FROM feeding_execution WHERE id = :id").param("id", UUID.fromString(c1.text("id"))).query(Boolean::class.java).single())
        // a troca do horário numa correção é rejeitada
        post("/api/web/v1/feeding-executions/${byVet.text("id")}/corrections", w.vet, execBody(item, slot(day(-1)), "DONE", mapOf("correctionReason" to "outro horário"))).expect(400)
        // ocorrência passa a mostrar a versão vigente
        val states = get("/api/web/v1/feeding-plans/${plan.text("id")}/occurrences?from=${day(-1)}&to=${day(-1)}", w.vet).expect(200).body!!
        assertEquals(setOf("PARTIAL", "DONE"), states.map { it["state"].stringValue() }.toSet())
    }

    @Test
    fun `corrigir execucao preterida e 422`() {
        val w = world()
        val plan = createPlan(w)
        val item = itemId(plan)
        val id = post("/api/web/v1/feeding-executions", w.vet, execBody(item, slot(day(-1)))).expect(201).text("id")
        val c1 = post("/api/web/v1/feeding-executions/$id/corrections", w.vet, execBody(item, slot(day(-1)), "PARTIAL", mapOf("actualQuantity" to 50, "correctionReason" to "primeira"))).expect(201).text("id")
        val c2 = post("/api/web/v1/feeding-executions/$id/corrections", w.admin, execBody(item, slot(day(-1)), "PARTIAL", mapOf("actualQuantity" to 60, "correctionReason" to "segunda"))).expect(201).text("id")
        chooseVersion(w.admin, "feeding_execution", UUID.fromString(id), UUID.fromString(c1)).expect(200)
        assertTrue(jdbc.sql("SELECT rejected_by_conflict_id IS NOT NULL FROM feeding_execution WHERE id = :i").param("i", UUID.fromString(c2)).query(Boolean::class.java).single())
        post("/api/web/v1/feeding-executions/$c2/corrections", w.vet, execBody(item, slot(day(-1)), "DONE", mapOf("correctionReason" to "tentativa"))).expectProblem(422, "version-rejected")
    }

    @Test
    fun `execucao e imutavel no banco`() {
        val w = world()
        val plan = createPlan(w)
        val id = UUID.fromString(post("/api/web/v1/feeding-executions", w.vet, execBody(itemId(plan), slot(day(-1)))).expect(201).text("id"))
        assertTrue(runCatching { jdbc.sql("UPDATE feeding_execution SET status = 'NOT_DONE', not_done_reason = 'x' WHERE id = :id").param("id", id).update() }.isFailure)
        assertTrue(runCatching { jdbc.sql("DELETE FROM feeding_execution WHERE id = :id").param("id", id).update() }.isFailure)
    }

    // ------------------------------------------------------------------ F7 e F8

    @Test
    fun `aderencia conta feito inteiro e parcial pela metade sobre as ocorrencias vencidas`() {
        val w = world()
        val a = dog(w)
        val plan = createPlan(w, a, day(-4), listOf(item(listOf("08:00"))))
        val item = itemId(plan)
        post("/api/web/v1/feeding-executions", w.vet, execBody(item, slot(day(-4)))).expect(201)
        post("/api/web/v1/feeding-executions", w.vet, execBody(item, slot(day(-3)), "PARTIAL", mapOf("actualQuantity" to 70))).expect(201)
        post("/api/web/v1/feeding-executions", w.vet, execBody(item, slot(day(-2)), "NOT_DONE", mapOf("notDoneReason" to "Recusou"))).expect(201)
        val r = get("/api/web/v1/feeding/adherence?animalId=$a&from=${day(-4)}&to=${day(-1)}", w.vet).expect(200)
        assertEquals(4, r["expected"].intValue())
        assertEquals(1, r["done"].intValue()); assertEquals(1, r["partial"].intValue()); assertEquals(1, r["notDone"].intValue()); assertEquals(1, r["missing"].intValue())
        assertEquals(38, r["adherencePercent"].intValue()) // (1 feita + 0,5 parcial) / 4
        assertTrue(r["byAnimal"].isNull)
        val byAddress = get("/api/web/v1/feeding/adherence?addressId=${w.address}&from=${day(-4)}&to=${day(-1)}", w.observer).expect(200)
        assertEquals(a.toString(), byAddress["byAnimal"][0]["animal"]["id"].stringValue())
        assertEquals(2, byAddress["byAnimal"][0]["executed"].intValue())
        assertEquals(38, byAddress["byAnimal"][0]["adherencePercent"].intValue())
        assertEquals(38, get("/api/web/v1/feeding/adherence?animalId=$a&from=${day(-4)}&to=${day(-1)}", w.tutorUser).expect(200)["adherencePercent"].intValue())
        // padrão: últimos 7 dias; animal fora do escopo: 404; período inválido: 400; sem ocorrências: 0
        assertEquals(day(-6).toString(), get("/api/web/v1/feeding/adherence?animalId=$a", w.vet).expect(200).text("from"))
        get("/api/web/v1/feeding/adherence?animalId=$a", otherVet()).expectProblem(404, "not-found")
        get("/api/web/v1/feeding/adherence?animalId=$a&from=${day(-1)}&to=${day(-4)}", w.vet).expect(400)
        assertEquals(0, get("/api/web/v1/feeding/adherence?animalId=${dog(w)}", w.vet).expect(200)["adherencePercent"].intValue())
    }

    @Test
    fun `pendentes listam ocorrencias sem execucao, paginadas, respeitando escopo e perfil`() {
        val w = world()
        val a = dog(w)
        val plan = createPlan(w, a, day(-1), listOf(item(listOf("08:00", "12:00", "20:00"))))
        val item = itemId(plan)
        val path = "/api/web/v1/feeding-executions/pending?addressId=${w.address}&from=${day(1)}&to=${day(1)}"
        val all = get(path, w.vet).expect(200)
        assertEquals(3, all["totalCount"].intValue())
        assertEquals(listOf("PENDING", "PENDING", "PENDING"), all["items"].map { it["state"].stringValue() })
        assertEquals(listOf("08:00", "12:00", "20:00").map { slot(day(1), it).toString() }, all["items"].map { it["scheduledAt"].stringValue() })
        val p1 = get("$path&limit=2", w.vet).expect(200)
        assertEquals(2, p1["items"].size())
        val p2 = get("$path&limit=2&cursor=${p1.text("nextCursor")}", w.vet).expect(200)
        assertEquals(1, p2["items"].size())
        assertTrue(p2["nextCursor"].isNull)
        assertEquals(3, get(path, w.observer).expect(200)["items"].size())
        assertEquals(3, get(path, w.tutorUser).expect(200)["items"].size())
        assertEquals(0, get(path, otherVet()).expect(200)["items"].size())
        // execuções feitas saem da lista; atrasadas aparecem como LATE
        val late = get("/api/web/v1/feeding-executions/pending?addressId=${w.address}&from=${day(-1)}&to=${day(-1)}", w.vet).expect(200)
        assertEquals(setOf("LATE"), late["items"].map { it["state"].stringValue() }.toSet())
        assertTrue(late["items"][0]["lateMinutes"].longValue() > 0)
        post("/api/web/v1/feeding-executions", w.vet, execBody(item, slot(day(-1)))).expect(201)
        assertEquals(2, get("/api/web/v1/feeding-executions/pending?addressId=${w.address}&from=${day(-1)}&to=${day(-1)}", w.vet).expect(200)["items"].size())
        get("/api/web/v1/feeding-executions/pending?from=${day(0)}&to=${day(20)}", w.vet).expect(400)
    }

    // ------------------------------------------------------------------ porta de agenda

    @Test
    fun `candidatos de agenda trazem ocorrencias vencidas dos ultimos 3 dias e marcam as executadas`() {
        val w = world()
        val plan = createPlan(w, validFrom = day(-2), items = listOf(item(listOf("00:30"))))
        val item = itemId(plan)
        post("/api/web/v1/feeding-executions", w.vet, execBody(item, slot(day(-1), "00:30"))).expect(201)
        val mine = occurrenceSource.candidates(Instant.now(), day(1)).filter { it.subjectId == item }
        assertEquals(ScheduleEvent.FEEDING_OCCURRENCE, occurrenceSource.event)
        assertTrue(mine.all { it.feedingPlanItemId == item && it.scheduledAt != null && it.dueDate == null })
        val byAt = mine.associateBy { it.scheduledAt }
        assertTrue(byAt.getValue(slot(day(-1), "00:30")).satisfied)
        assertFalse(byAt.getValue(slot(day(-2), "00:30")).satisfied)
        assertTrue(mine.none { it.scheduledAt!!.isAfter(Instant.now()) })
        assertEquals(plan["animal"]["id"].stringValue(), mine[0].animalId.toString())
    }

    // ------------------------------------------------------------------ sync

    @Test
    fun `sync cria plano, nova versao, execucao, duplica e rejeita delete`() {
        val w = world()
        val a = dog(w)
        val planId = Uuid7.generate()
        val planPayload = mapper.valueToTree<ObjectNode>(planBody(a, versionInput(day(-3))))
        fun cmd(entity: String, op: SyncOp, id: UUID, p: ObjectNode) = SyncOperationCommand(syncOperationId(w.vet.id, entity, id), entity, op, id, null, null, p, null, Instant.now(), true, "dev-1")
        assertEquals(SyncStatus.APPLIED, asUser(w.vet) { planSync.apply(cmd("feeding_plan", SyncOp.UPSERT, planId, planPayload)) }.status)
        assertEquals(SyncStatus.DUPLICATE, asUser(w.vet) { planSync.apply(cmd("feeding_plan", SyncOp.UPSERT, planId, planPayload)) }.status)
        val newVersion = mapper.valueToTree<ObjectNode>(mapOf("newVersion" to versionInput(day(-1), listOf(item(listOf("09:00"))), mapOf("changeReason" to "Offline"))))
        assertEquals(SyncStatus.APPLIED, asUser(w.vet) { planSync.apply(cmd("feeding_plan", SyncOp.UPSERT, planId, newVersion)) }.status)
        assertEquals(2, jdbc.sql("SELECT count(*) FROM feeding_plan_version WHERE plan_id = :p").param("p", planId).query(Int::class.java).single())
        val del = runCatching { asUser(w.vet) { planSync.apply(cmd("feeding_plan", SyncOp.DELETE, planId, planPayload)) } }.exceptionOrNull() as ProblemException
        assertEquals("immutable-record", del.type.slug)
        val duplicatePlan = runCatching { asUser(w.vet) { planSync.apply(cmd("feeding_plan", SyncOp.UPSERT, Uuid7.generate(), planPayload)) } }.exceptionOrNull() as ProblemException
        assertEquals("feeding-plan-already-active", duplicatePlan.type.slug)

        val itemV1 = jdbc.sql("SELECT i.id FROM feeding_plan_item i JOIN feeding_plan_version v ON v.id = i.plan_version_id WHERE v.plan_id = :p AND v.version_number = 1")
            .param("p", planId).query(UUID::class.java).single()
        val execId = Uuid7.generate()
        val at = slot(day(-3))
        val execPayload = mapper.valueToTree<ObjectNode>(mapOf("planItemId" to itemV1.toString(), "scheduledAt" to at.toString(), "status" to "DONE"))
        val eventAt = Instant.now().minusSeconds(3600).truncatedTo(ChronoUnit.SECONDS)
        fun ecmd(id: UUID = execId, p: ObjectNode = execPayload, op: SyncOp = SyncOp.UPSERT) =
            SyncOperationCommand(syncOperationId(w.vet.id, "feeding_execution", id), "feeding_execution", op, id, null, null, p, eventAt, Instant.now(), true, "dev-1")
        val first = asUser(w.vet) { execSync.apply(ecmd()) }
        assertEquals(SyncStatus.APPLIED, first.status)
        assertEquals(1L, first.version)
        assertEquals(SyncStatus.DUPLICATE, asUser(w.vet) { execSync.apply(ecmd()) }.status)
        // outro aparelho, mesmo horário, mesmo conteúdo: duplicata; conteúdo diferente: correção divergente (nada é perdido)
        assertEquals(SyncStatus.DUPLICATE, asUser(w.vet) { execSync.apply(ecmd(Uuid7.generate())) }.status)
        val otherId = Uuid7.generate()
        val concurrent = mapper.valueToTree<ObjectNode>(mapOf("planItemId" to itemV1.toString(), "scheduledAt" to at.toString(), "status" to "NOT_DONE", "notDoneReason" to "Recusou"))
        assertEquals(SyncStatus.APPLIED, asUser(w.vet) { execSync.apply(ecmd(otherId, concurrent)) }.status)
        val rows = jdbc.sql("SELECT id, previous_version_id, divergent_correction FROM feeding_execution WHERE plan_item_id = :i AND scheduled_at = :s ORDER BY created_at")
            .param("i", itemV1).param("s", java.time.OffsetDateTime.ofInstant(at, java.time.ZoneOffset.UTC)).query { rs, _ -> Triple(rs.getString(1), rs.getString(2), rs.getBoolean(3)) }.list()
        assertEquals(2, rows.size)
        assertEquals(listOf(true, true), rows.map { it.third })
        assertEquals(execId.toString(), rows[1].second)
        val del2 = runCatching { asUser(w.vet) { execSync.apply(ecmd(op = SyncOp.DELETE)) } }.exceptionOrNull() as ProblemException
        assertEquals("immutable-record", del2.type.slug)
        val diff = runCatching { asUser(w.vet) { execSync.apply(ecmd(p = execPayload.deepCopy().put("status", "NOT_DONE").put("notDoneReason", "x"))) } }.exceptionOrNull() as ProblemException
        assertEquals("immutable-record", diff.type.slug)

        // pull: escopo e perfil (tutor recebe os do próprio animal; outro vet nada)
        fun ids(source: com.carlosamaral.petlives.shared.integration.SyncPullSource, user: TestUser) = asUser(user) { source.changesSince(0, 100000) }.map { it.id }
        for (user in listOf(w.vet, w.observer, w.tutorUser)) {
            assertTrue(planId in ids(planPull, user)); assertTrue(itemV1 in ids(itemPull, user)); assertTrue(execId in ids(execPull, user))
            assertEquals(2, ids(versionPull, user).count { v -> jdbc.sql("SELECT plan_id FROM feeding_plan_version WHERE id = :id").param("id", v).query(UUID::class.java).single() == planId })
        }
        val outsider = otherVet()
        assertFalse(planId in ids(planPull, outsider)); assertFalse(execId in ids(execPull, outsider)); assertFalse(itemV1 in ids(itemPull, outsider))
        assertNotNull(planPull.entity)
    }
}
