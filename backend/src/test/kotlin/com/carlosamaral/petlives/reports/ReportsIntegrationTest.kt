package com.carlosamaral.petlives.reports

import com.carlosamaral.petlives.support.ClinicalModulesTestBase
import com.carlosamaral.petlives.support.ClinicalWorld
import com.carlosamaral.petlives.support.TestUser
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime
import java.util.UUID
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.springframework.http.HttpHeaders
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders

/** B1 (painel), G1 (resumo) e G2 (exportação CSV) — contratos §8.2 e §8.4. */
class ReportsIntegrationTest : ClinicalModulesTestBase() {
    private val zone = ZoneId.of("America/Sao_Paulo")
    private val today: LocalDate get() = LocalDate.now(zone)
    private fun at(daysAgo: Long): String = ZonedDateTime.of(today.minusDays(daysAgo), LocalTime.NOON, zone).toInstant().toString()
    private fun ago(minutes: Long): String = Instant.now().minusSeconds(minutes * 60).toString()
    private fun vaccineId(code: String) = jdbc.sql("SELECT id FROM vaccine WHERE code = :c").param("c", code).query(UUID::class.java).single()

    private fun dog(w: ClinicalWorld, tutor: UUID = w.tutorId) = fx.animal(w.address, tutor, "FEMALE", "DOG", birthDate = today.minusYears(3))

    private fun vaccination(a: UUID, daysAgo: Long, lot: String, extra: Map<String, Any?> = emptyMap()) = mapOf(
        "animalId" to a.toString(), "vaccineId" to vaccineId("RAIVA_CAO").toString(), "doseKind" to "BOOSTER", "lotNumber" to lot, "eventAt" to at(daysAgo),
    ) + extra

    /** Atendimento do veterinário com uma temperatura acima da faixa (gera alerta TEMP-REF-01) e um peso. */
    private fun clinicalDay(w: ClinicalWorld, a: UUID, vet: TestUser = w.vet): String {
        val enc = post("/api/web/v1/encounters", vet, mapOf("animalId" to a.toString(), "reason" to "Check-up", "startedAt" to ago(2))).expect(201).text("id")
        post("/api/web/v1/encounters/$enc/measurements", vet, mapOf("type" to "TEMPERATURE", "numericValue" to 39.8, "unit" to "degC", "method" to "RECTAL", "eventAt" to ago(1))).expect(201)
        post("/api/web/v1/encounters/$enc/measurements", vet, mapOf("type" to "WEIGHT", "numericValue" to 7.4, "unit" to "kg", "method" to "SCALE", "eventAt" to ago(1))).expect(201)
        return enc
    }

    // ------------------------------------------------------------------ B1

    @Test
    fun `painel conta animais, atendimentos, alertas e traz as listas curtas do escopo`() {
        val w = world()
        val a = dog(w)
        fx.animal(w.address, w.tutorId, "FEMALE", "CAT")
        clinicalDay(w, a)
        post("/api/web/v1/vaccinations", w.vet, vaccination(a, 10, "L-1", mapOf("nextDoseDueDate" to today.minusDays(3).toString()))).expect(201)

        val r = get("/api/web/v1/dashboard/today", w.vet).expect(200)
        assertEquals(today.toString(), r.text("date"))
        assertEquals(2, r["animals"]["activeTotal"].intValue())
        assertEquals(setOf("DOG", "CAT"), r["animals"]["bySpecies"].map { it["speciesCode"].stringValue() }.toSet())
        assertEquals(1, r["encounters"]["today"].intValue())
        assertEquals(1, r["encounters"]["week"].intValue())
        assertTrue(r["alerts"]["warning"].intValue() >= 1)
        assertEquals(r["alerts"]["activeTotal"].intValue(), r["alerts"]["critical"].intValue() + r["alerts"]["warning"].intValue() + r["alerts"]["info"].intValue())
        assertEquals(1, r["sanitaryAgenda"].size())
        assertEquals("OVERDUE", r["sanitaryAgenda"][0]["status"].stringValue())
        assertEquals(0, r["expectedBirths"].size())
        assertTrue(r["feeding"]["adherence7dPercent"].isNull)
        assertEquals(0, r["feeding"]["pendingTodayCount"].intValue())

        // filtro de espécie
        val cats = get("/api/web/v1/dashboard/today?speciesId=${fx.speciesId("CAT")}", w.vet).expect(200)
        assertEquals(1, cats["animals"]["activeTotal"].intValue())
        assertEquals(0, cats["encounters"]["today"].intValue())
        assertEquals(0, cats["sanitaryAgenda"].size())
    }

    @Test
    fun `painel respeita o escopo, observador ve os numeros mas nenhum conflito e tutor nao acessa`() {
        val w = world()
        val a = dog(w)
        clinicalDay(w, a)

        val stranger = get("/api/web/v1/dashboard/today", otherVet()).expect(200)
        assertEquals(0, stranger["animals"]["activeTotal"].intValue())
        assertEquals(0, stranger["encounters"]["week"].intValue())
        assertEquals(0, stranger["alerts"]["activeTotal"].intValue())
        assertTrue(stranger["lastSyncAt"].isNull)

        val observer = get("/api/web/v1/dashboard/today", w.observer).expect(200)
        assertEquals(1, observer["animals"]["activeTotal"].intValue())
        assertEquals(1, observer["encounters"]["today"].intValue())
        assertEquals(0, observer["syncConflicts"]["open"].intValue())

        val admin = get("/api/web/v1/dashboard/today?addressId=${w.address}", w.admin).expect(200)
        assertEquals(1, admin["animals"]["activeTotal"].intValue())
        get("/api/web/v1/dashboard/today", w.tutorUser).expectProblem(403, "forbidden")
    }

    @Test
    fun `ultima sincronizacao vem de usuarios do escopo e conflitos abertos seguem o perfil`() {
        val w = world()
        val a = dog(w)
        assertTrue(get("/api/web/v1/dashboard/today?addressId=${w.address}", w.vet).expect(200)["lastSyncAt"].isNull)
        syncOperationId(w.vet.id, "vaccination", UUID.randomUUID())
        assertFalse(get("/api/web/v1/dashboard/today", w.vet).expect(200)["lastSyncAt"].isNull)
        assertFalse(get("/api/web/v1/dashboard/today", w.observer).expect(200)["lastSyncAt"].isNull)
        assertTrue(get("/api/web/v1/dashboard/today", otherVet()).expect(200)["lastSyncAt"].isNull)

        val before = get("/api/web/v1/dashboard/today", w.admin).expect(200)["syncConflicts"]["open"].intValue()
        val id = post("/api/web/v1/vaccinations", w.vet, vaccination(a, 3, "L-A")).expect(201).text("id")
        post("/api/web/v1/vaccinations/$id/corrections", w.vet, vaccination(a, 3, "L-B", mapOf("correctionReason" to "primeira correção"))).expect(201)
        post("/api/web/v1/vaccinations/$id/corrections", w.admin, vaccination(a, 3, "L-C", mapOf("correctionReason" to "segunda correção"))).expect(201)
        assertEquals(before + 1, get("/api/web/v1/dashboard/today", w.admin).expect(200)["syncConflicts"]["open"].intValue())
        assertEquals(0, get("/api/web/v1/dashboard/today", w.observer).expect(200)["syncConflicts"]["open"].intValue())
        assertEquals(0, get("/api/web/v1/dashboard/today", otherVet()).expect(200)["syncConflicts"]["open"].intValue())
    }

    // ------------------------------------------------------------------ G1

    private fun summary(user: TestUser, scope: String, id: UUID, from: LocalDate = today.minusDays(30), to: LocalDate = today, extra: String = "") =
        get("/api/web/v1/reports/summary?scope=$scope&id=$id&from=$from&to=$to$extra", user)

    @Test
    fun `R-19 peso fora da faixa da raca e informativo e nao entra em fora da faixa`() {
        val w = world()
        val a = dog(w)
        jdbc.sql("UPDATE animal SET breed_kind = 'DEFINED', breed_id = (SELECT id FROM breed WHERE code = 'PUG') WHERE id = :a").param("a", a).update()
        val enc = post("/api/web/v1/encounters", w.vet, mapOf("animalId" to a.toString(), "reason" to "Peso", "startedAt" to ago(2))).expect(201).text("id")
        post("/api/web/v1/encounters/$enc/measurements", w.vet, mapOf("type" to "WEIGHT", "numericValue" to 25, "unit" to "kg", "method" to "SCALE", "eventAt" to ago(1))).expect(201)
        assertEquals("ABOVE", jdbc.sql("SELECT reference_status FROM measurement WHERE encounter_id = :e").param("e", UUID.fromString(enc)).query(String::class.java).single())
        val weight = summary(w.vet, "ANIMAL", a).expect(200)["measurements"].first { it["type"].stringValue() == "WEIGHT" }
        assertEquals(1, weight["count"].intValue())
        assertEquals(0, weight["outOfRange"].intValue())
    }

    @Test
    fun `resumo por animal agrega o periodo e traz a serie de peso`() {
        val w = world()
        val a = dog(w)
        clinicalDay(w, a)
        post("/api/web/v1/vaccinations", w.vet, vaccination(a, 10, "L-1", mapOf("nextDoseDueDate" to today.minusDays(3).toString()))).expect(201)

        val r = summary(w.vet, "ANIMAL", a).expect(200)
        assertEquals("ANIMAL", r.text("scope"))
        assertEquals(a.toString(), r.text("id"))
        assertEquals(1, r["animals"]["total"].intValue())
        assertEquals(1, r["encounters"]["total"].intValue())
        assertEquals(w.vet.id.toString(), r["encounters"]["byVet"][0]["vet"]["id"].stringValue())
        val temp = r["measurements"].first { it["type"].stringValue() == "TEMPERATURE" }
        assertEquals(1, temp["count"].intValue())
        assertEquals(1, temp["outOfRange"].intValue())
        assertEquals("degC", temp["unit"].stringValue())
        assertTrue(r["alerts"]["bySeverity"]["WARNING"].intValue() >= 1)
        assertEquals(0, r["alerts"]["bySeverity"]["CRITICAL"].intValue())
        assertEquals(r["alerts"]["total"].intValue(), r["alerts"]["bySeverity"].sumOf { it.intValue() })
        assertTrue(r["alerts"]["byRule"].any { it["ruleCode"].stringValue() == "TEMP-REF-01" && it["count"].intValue() == 1 && it["dismissed"].intValue() == 0 })
        assertEquals(r["alerts"]["total"].intValue(), r["alerts"]["byState"]["OPEN"].intValue())
        assertEquals(1, r["vaccinations"]["applied"].intValue())
        assertEquals(1, r["vaccinations"]["overdueAtEnd"].intValue())
        assertEquals(0, r["reproduction"]["births"].intValue())
        assertTrue(r["feeding"]["adherencePercent"].isNull)
        assertTrue(r["environment"].isNull)
        assertEquals("WEIGHT", r["weightSeries"]["type"].stringValue())
        assertEquals(1, r["weightSeries"]["points"].size())

        // fora do período: nada, mas a vacina continua vencida no fim
        val later = summary(w.vet, "ANIMAL", a, today.plusDays(1), today.plusDays(10)).expect(200)
        assertEquals(0, later["encounters"]["total"].intValue())
        assertEquals(0, later["measurements"].size())
        assertEquals(0, later["alerts"]["total"].intValue())
        assertEquals(0, later["vaccinations"]["applied"].intValue())
    }

    @Test
    fun `resumo por endereco e empresa inclui ambiente, e o tutor so ve os proprios animais`() {
        val w = world()
        val mine = dog(w)
        val otherTutor = fx.tutor(w.company)
        val theirs = dog(w, otherTutor)
        clinicalDay(w, mine)
        clinicalDay(w, theirs)

        val address = summary(w.vet, "ADDRESS", w.address).expect(200)
        assertEquals(2, address["animals"]["total"].intValue())
        assertEquals(2, address["encounters"]["total"].intValue())
        assertEquals(0, address["environment"]["assessments"].intValue())
        assertTrue(address["environment"]["lastAssessmentAt"].isNull)
        assertFalse(address.body!!.has("weightSeries"))
        assertEquals(2, summary(w.admin, "COMPANY", w.company).expect(200)["animals"]["total"].intValue())
        assertEquals(2, summary(w.observer, "ADDRESS", w.address).expect(200)["animals"]["total"].intValue())

        val tutor = summary(w.tutorUser, "ADDRESS", w.address).expect(200)
        assertEquals(1, tutor["animals"]["total"].intValue())
        assertEquals(1, tutor["encounters"]["total"].intValue())
        assertEquals(0, tutor["alerts"]["total"].intValue())
        assertTrue(tutor["environment"].isNull)
        summary(w.tutorUser, "ANIMAL", mine).expect(200)
        summary(w.tutorUser, "ANIMAL", theirs).expectProblem(404, "not-found")
        summary(w.tutorUser, "COMPANY", w.company).expectProblem(403, "forbidden")
    }

    @Test
    fun `resumo valida parametros e escopo e observador nao recebe dado de tutor`() {
        val w = world()
        val a = dog(w)
        get("/api/web/v1/reports/summary", w.vet).expect(400)
        get("/api/web/v1/reports/summary?scope=ANIMAL&id=$a&from=${today.minusDays(5)}", w.vet).expect(400)
        get("/api/web/v1/reports/summary?scope=BANANA&id=$a&from=${today.minusDays(5)}&to=$today", w.vet).expect(400)
        summary(w.vet, "ANIMAL", a, today, today.minusDays(1)).expect(400)
        summary(w.vet, "ANIMAL", a, today.minusDays(366), today).expect(400)
        summary(w.vet, "ANIMAL", a, today.minusDays(365), today).expect(200)
        summary(otherVet(), "ANIMAL", a).expectProblem(404, "not-found")
        summary(w.vet, "ADDRESS", UUID.randomUUID()).expectProblem(404, "not-found")
        val seen = summary(w.observer, "ADDRESS", w.address).expect(200).body.toString()
        assertFalse(seen.contains("@teste.petlives.local") && seen.contains("tutor"))
    }

    // ------------------------------------------------------------------ G2

    private class Raw(val status: Int, val text: String, val contentType: String?, val disposition: String?)

    private fun raw(path: String, user: TestUser): Raw {
        val res = mvc.perform(MockMvcRequestBuilders.get(path).header("Authorization", "Bearer ${user.token}")).andReturn().response
        return Raw(res.status, String(res.contentAsByteArray, Charsets.UTF_8), res.getHeader(HttpHeaders.CONTENT_TYPE), res.getHeader(HttpHeaders.CONTENT_DISPOSITION))
    }

    private fun rows(text: String): List<Map<String, String>> {
        val lines = text.removePrefix("﻿").split("\r\n").filter { it.isNotEmpty() }
        val head = lines.first().split(";")
        return lines.drop(1).map { head.zip(it.split(";")).toMap() }
    }

    private fun export(kind: String, user: TestUser, query: String = "") = raw("/api/web/v1/exports/clinical-records?format=csv&kind=$kind$query", user)

    @Test
    fun `exportacao traz todas as versoes com cabecalho pt-BR, ponto e virgula e decimal com virgula`() {
        val w = world()
        val a = dog(w)
        val v1 = post("/api/web/v1/vaccinations", w.vet, vaccination(a, 5, "L-1")).expect(201).text("id")
        val v2 = post("/api/web/v1/vaccinations/$v1/corrections", w.vet, vaccination(a, 5, "L-2", mapOf("correctionReason" to "Lote errado"))).expect(201).text("id")
        clinicalDay(w, a)

        val res = export("VACCINATIONS", w.vet, "&animalId=$a")
        assertEquals(200, res.status)
        assertTrue(res.contentType!!.startsWith("text/csv"))
        assertTrue(res.contentType!!.lowercase().contains("utf-8"))
        assertTrue(res.disposition!!.startsWith("attachment"))
        assertTrue(res.text.startsWith("﻿id;versao_anterior_id;motivo_correcao;situacao_versao;"))
        val data = rows(res.text)
        assertEquals(2, data.size)
        val old = data.first { it["id"] == v1 }
        val current = data.first { it["id"] == v2 }
        assertEquals("SUBSTITUIDA", old["situacao_versao"])
        assertEquals("VIGENTE", current["situacao_versao"])
        assertEquals(v1, current["versao_anterior_id"])
        assertEquals("Lote errado", current["motivo_correcao"])
        assertEquals("L-2", current["lote"])
        assertEquals("VET", current["perfil_autor"])

        val weights = rows(export("MEASUREMENTS", w.vet, "&animalId=$a").text).first { it["tipo"] == "WEIGHT" }
        assertEquals("7,4", weights["valor"])
        assertEquals("kg", weights["unidade"])
        assertEquals(1, rows(export("ALERTS", w.vet, "&animalId=$a").text).count { it["regra"] == "TEMP-REF-01" })
        assertTrue(rows(export("REPRODUCTIVE_EVENTS", w.vet, "&animalId=$a").text).isEmpty())
        assertTrue(rows(export("FEEDING_EXECUTIONS", w.vet, "&animalId=$a").text).isEmpty())
        assertEquals(0, rows(export("VACCINATIONS", w.vet, "&animalId=$a&from=${today.plusDays(1)}").text).size)
        assertEquals(2, rows(export("VACCINATIONS", w.vet, "&animalId=$a&from=${today.minusDays(6)}&to=${today.minusDays(4)}").text).size)
    }

    @Test
    fun `exportacao do veterinario so tem o que ele criou, administrador exporta tudo e tutor so os proprios animais`() {
        val w = world()
        val a = dog(w)
        val colleague = fx.vet(listOf(w.company), listOf(w.address))
        post("/api/web/v1/vaccinations", w.vet, vaccination(a, 4, "L-MINE")).expect(201)
        post("/api/web/v1/vaccinations", colleague, vaccination(a, 3, "L-THEIRS")).expect(201)
        val strangerTutor = fx.tutor(w.company)
        post("/api/web/v1/vaccinations", w.vet, vaccination(dog(w, strangerTutor), 2, "L-OTHER")).expect(201)

        assertEquals(listOf("L-MINE", "L-OTHER"), rows(export("VACCINATIONS", w.vet, "&addressId=${w.address}").text).map { it.getValue("lote") }.sorted())
        assertEquals(listOf("L-THEIRS"), rows(export("VACCINATIONS", colleague).text).map { it.getValue("lote") })
        assertEquals(listOf("L-MINE", "L-OTHER", "L-THEIRS"), rows(export("VACCINATIONS", w.admin, "&addressId=${w.address}").text).map { it.getValue("lote") }.sorted())
        assertEquals(listOf("L-MINE", "L-THEIRS"), rows(export("VACCINATIONS", w.tutorUser).text).map { it.getValue("lote") }.sorted())
        assertEquals(403, export("VACCINATIONS", w.observer).status)
        assertEquals(403, export("ALERTS", w.tutorUser).status)
    }

    @Test
    fun `exportacao nunca traz dado pessoal de tutor, valida parametros, respeita escopo e grava auditoria`() {
        val company = fx.company()
        val address = fx.address(company)
        val tutor = fx.tutor(company, name = "Maria Tutora Sigilosa", phone = "(48) 98888-7777")
        val vet = fx.vet(listOf(company), listOf(address))
        val admin = fx.admin()
        val a = fx.animal(address, tutor, "FEMALE", "DOG", birthDate = today.minusYears(2))
        post("/api/web/v1/vaccinations", vet, vaccination(a, 4, "L-1")).expect(201)
        val enc = post("/api/web/v1/encounters", vet, mapOf("animalId" to a.toString(), "startedAt" to ago(5))).expect(201).text("id")
        post("/api/web/v1/encounters/$enc/measurements", vet, mapOf("type" to "TEMPERATURE", "numericValue" to 39.8, "unit" to "degC", "method" to "RECTAL", "eventAt" to ago(1), "note" to "tutor Maria pediu")).expect(201)

        listOf("VACCINATIONS", "MEASUREMENTS", "ALERTS", "REPRODUCTIVE_EVENTS", "FEEDING_EXECUTIONS").forEach { kind ->
            val text = export(kind, admin, "&addressId=$address").text
            assertFalse(text.contains("Sigilosa"), kind)
            assertFalse(text.contains("98888"), kind)
            assertFalse(text.contains("Maria"), kind)
        }

        assertEquals(400, export("BANANA", vet).status)
        assertEquals(400, raw("/api/web/v1/exports/clinical-records?format=csv", vet).status)
        assertEquals(400, raw("/api/web/v1/exports/clinical-records?format=pdf&kind=VACCINATIONS", vet).status)
        assertEquals(400, export("VACCINATIONS", vet, "&from=hoje").status)
        assertEquals(404, export("VACCINATIONS", otherVet(), "&animalId=$a").status)
        assertEquals(404, export("VACCINATIONS", otherVet(), "&addressId=$address").status)

        val exports = jdbc.sql("SELECT count(*) FROM audit_log WHERE action = 'EXPORT' AND actor_user_id = :u").param("u", vet.id).query(Long::class.java).single()
        val before = exports
        export("VACCINATIONS", vet, "&animalId=$a")
        val after = jdbc.sql("SELECT count(*) FROM audit_log WHERE action = 'EXPORT' AND actor_user_id = :u").param("u", vet.id).query(Long::class.java).single()
        assertEquals(before + 1, after)
        val meta = jdbc.sql("SELECT CAST(metadata AS text) FROM audit_log WHERE action = 'EXPORT' AND actor_user_id = :u ORDER BY id DESC LIMIT 1").param("u", vet.id).query(String::class.java).single()
        assertTrue(meta.contains("VACCINATIONS"))
        assertFalse(meta.contains("Sigilosa"))
    }
}
