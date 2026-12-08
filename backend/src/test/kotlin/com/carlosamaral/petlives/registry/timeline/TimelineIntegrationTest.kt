package com.carlosamaral.petlives.registry.timeline

import com.carlosamaral.petlives.support.ClinicalModulesTestBase
import com.carlosamaral.petlives.support.ClinicalWorld
import java.math.BigDecimal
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

/** H1 (linha do tempo) e H2 (séries) — contratos §7.3. */
class TimelineIntegrationTest : ClinicalModulesTestBase() {
    private val zone = ZoneId.of("America/Sao_Paulo")
    private val today: LocalDate get() = LocalDate.now(zone)
    private fun at(daysAgo: Long): String = ZonedDateTime.of(today.minusDays(daysAgo), LocalTime.NOON, zone).toInstant().toString()
    private fun ago(minutes: Long): String = Instant.now().minusSeconds(minutes * 60).toString()
    private fun vaccineId(code: String) = jdbc.sql("SELECT id FROM vaccine WHERE code = :c").param("c", code).query(UUID::class.java).single()

    private fun dog(w: ClinicalWorld) = fx.animal(w.address, w.tutorId, "FEMALE", "DOG", birthDate = today.minusYears(3))

    private fun vaccination(a: UUID, daysAgo: Long, lot: String = "L-${fx.next()}", extra: Map<String, Any?> = emptyMap()) = mapOf(
        "animalId" to a.toString(), "vaccineId" to vaccineId("RAIVA_CAO").toString(), "doseKind" to "BOOSTER", "lotNumber" to lot, "eventAt" to at(daysAgo),
    ) + extra

    private fun measurement(type: String, value: Any, unit: String, method: String?, eventAt: String = ago(10)) =
        mapOf("type" to type, "numericValue" to value, "unit" to unit, "method" to method, "eventAt" to eventAt).filterValues { it != null }

    private fun openEncounter(a: UUID, w: ClinicalWorld) =
        post("/api/web/v1/encounters", w.vet, mapOf("animalId" to a.toString(), "reason" to "Check-up", "startedAt" to ago(30))).expect(201).text("id")

    private fun timeline(a: UUID, user: com.carlosamaral.petlives.support.TestUser, query: String = "") = get("/api/web/v1/animals/$a/timeline$query", user)

    // ------------------------------------------------------------------ H1

    @Test
    fun `linha do tempo ordena por evento decrescente, pagina por cursor e filtra por tipo e periodo`() {
        val w = world()
        val a = dog(w)
        val old = post("/api/web/v1/vaccinations", w.vet, vaccination(a, 20)).expect(201).text("id")
        val mid = post("/api/web/v1/vaccinations", w.vet, vaccination(a, 10)).expect(201).text("id")
        val enc = openEncounter(a, w)

        val all = timeline(a, w.vet).expect(200)
        assertEquals(listOf(enc, mid, old), all.body!!.ids())
        assertEquals(listOf("ENCOUNTER", "VACCINATION", "VACCINATION"), all["items"].map { it["kind"].stringValue() })
        val first = all["items"][1]
        assertEquals(w.vet.id.toString(), first["author"]["id"].stringValue())
        assertEquals("VET", first["author"]["profile"].stringValue())
        assertEquals(mid, first["vaccination"]["id"].stringValue())
        assertTrue(first["vaccination"]["previousVersions"].isEmpty)
        assertFalse(first["corrected"].booleanValue())
        assertNotNull(first["receivedAt"])
        assertFalse(first.has("encounter"))

        val p1 = timeline(a, w.vet, "?limit=2").expect(200)
        assertEquals(listOf(enc, mid), p1.body!!.ids())
        val cursor = p1["nextCursor"].stringValue()
        val p2 = timeline(a, w.vet, "?limit=2&cursor=$cursor").expect(200)
        assertEquals(listOf(old), p2.body!!.ids())
        assertTrue(p2["nextCursor"] == null || p2["nextCursor"].isNull)

        assertEquals(listOf(mid, old), timeline(a, w.vet, "?kinds=VACCINATION").expect(200).body!!.ids())
        assertEquals(listOf(enc), timeline(a, w.vet, "?kinds=ENCOUNTER&kinds=COAT_CHANGE").expect(200).body!!.ids())
        assertEquals(listOf(mid), timeline(a, w.vet, "?from=${today.minusDays(12)}&to=${today.minusDays(8)}").expect(200).body!!.ids())
        timeline(a, w.vet, "?kinds=BANANA").expect(400)
        timeline(a, w.vet, "?from=ontem").expect(400)
    }

    @Test
    fun `item corrigido traz a versao vigente e as versoes anteriores da mais recente para a original`() {
        val w = world()
        val a = dog(w)
        val v1 = post("/api/web/v1/vaccinations", w.vet, vaccination(a, 5, "L-1")).expect(201).text("id")
        val v2 = post("/api/web/v1/vaccinations/$v1/corrections", w.vet, vaccination(a, 5, "L-2", mapOf("correctionReason" to "Lote errado"))).expect(201).text("id")
        val v3 = post("/api/web/v1/vaccinations/$v2/corrections", w.admin, vaccination(a, 5, "L-3", mapOf("correctionReason" to "Lote errado de novo"))).expect(201).text("id")

        val items = timeline(a, w.vet).expect(200)["items"]
        assertEquals(1, items.size())
        val item = items[0]
        assertEquals(v3, item["id"].stringValue())
        assertTrue(item["corrected"].booleanValue())
        assertEquals("L-3", item["vaccination"]["lotNumber"].stringValue())
        assertEquals("ADMIN", item["author"]["profile"].stringValue())
        val previous = item["vaccination"]["previousVersions"]
        assertEquals(listOf(v2, v1), previous.map { it["id"].stringValue() })
        assertEquals("Lote errado de novo", previous[0]["correctionReason"].stringValue())
        assertEquals("L-2", previous[0]["data"]["lotNumber"].stringValue())
        assertEquals("L-1", previous[1]["data"]["lotNumber"].stringValue())
        assertEquals("Lote errado", previous[1]["correctionReason"].stringValue())
    }

    @Test
    fun `atendimento na linha do tempo traz afericoes vigentes com versoes anteriores`() {
        val w = world()
        val a = dog(w)
        val enc = openEncounter(a, w)
        val m1 = post("/api/web/v1/encounters/$enc/measurements", w.vet, measurement("TEMPERATURE", 39.8, "degC", "RECTAL")).expect(201)["measurement"]["id"].stringValue()
        val fixed = post("/api/web/v1/measurements/$m1/corrections", w.vet, measurement("TEMPERATURE", 38.5, "degC", "RECTAL") + ("correctionReason" to "Erro de digitação")).expect(201)
        val m2 = fixed["measurement"]["id"].stringValue()

        val item = timeline(a, w.vet).expect(200)["items"][0]
        assertEquals("ENCOUNTER", item["kind"].stringValue())
        assertTrue(item["corrected"].booleanValue())
        val e = item["encounter"]
        assertEquals(enc, e["id"].stringValue())
        assertEquals(w.vet.id.toString(), e["vet"]["id"].stringValue())
        assertEquals(1, e["measurements"].size())
        val m = e["measurements"][0]
        assertEquals(m2, m["id"].stringValue())
        assertEquals(1, m["previousVersions"].size())
        assertEquals(m1, m["previousVersions"][0]["id"].stringValue())
        assertEquals("Erro de digitação", m["correctionReason"].stringValue())
        assertEquals("Erro de digitação", m["previousVersions"][0]["correctionReason"].stringValue())
        assertTrue(e["anamnesis"] == null || e["anamnesis"].isNull)
    }

    @Test
    fun `observador nao recebe dados pessoais de tutor e tutor so ve o proprio animal`() {
        val company = fx.company()
        val address = fx.address(company)
        val tutor = fx.tutor(company, name = "Maria Tutora Sigilosa", phone = "(48) 98888-7777")
        val vet = fx.vet(listOf(company), listOf(address))
        val observer = fx.observer(listOf(company), listOf(address))
        val tutorUser = fx.tutorUser(tutor, listOf(company), listOf(address))
        val a = fx.animal(address, tutor, "FEMALE", "DOG", birthDate = today.minusYears(2))
        post("/api/web/v1/vaccinations", vet, vaccination(a, 4)).expect(201)
        post("/api/web/v1/encounters", vet, mapOf("animalId" to a.toString(), "startedAt" to ago(20))).expect(201)

        val seenByObserver = timeline(a, observer).expect(200)
        assertEquals(2, seenByObserver["items"].size())
        val text = seenByObserver.body.toString()
        assertFalse(text.contains("Sigilosa"))
        assertFalse(text.contains("98888"))
        assertEquals(2, timeline(a, tutorUser).expect(200)["items"].size())

        val strangerTutor = fx.tutorUser(fx.tutor(company), listOf(company), listOf(address))
        timeline(a, strangerTutor).expectProblem(404, "not-found")
        timeline(a, otherVet()).expectProblem(404, "not-found")
        timeline(a, fx.admin()).expect(200)
        get("/api/web/v1/animals/${UUID.randomUUID()}/timeline", vet).expectProblem(404, "not-found")
    }

    // ------------------------------------------------------------------ H2

    private fun setBreed(animal: UUID, code: String) {
        jdbc.sql("UPDATE animal SET breed_kind = 'DEFINED', breed_id = (SELECT id FROM breed WHERE code = :c) WHERE id = :a").param("c", code).param("a", animal).update()
    }

    private fun series(a: UUID, user: com.carlosamaral.petlives.support.TestUser, query: String) = get("/api/web/v1/animals/$a/series$query", user)

    @Test
    fun `serie de peso traz pontos vigentes, atual e faixa de peso adulto da raca depois da fase de filhote`() {
        val w = world()
        val a = dog(w)
        setBreed(a, "PUG")
        val enc = openEncounter(a, w)
        val first = post("/api/web/v1/encounters/$enc/measurements", w.vet, measurement("WEIGHT", 7.1, "kg", "SCALE", at(20))).expect(201)["measurement"]["id"].stringValue()
        val second = post("/api/web/v1/encounters/$enc/measurements", w.vet, measurement("WEIGHT", 7.4, "kg", "SCALE", at(10))).expect(201)["measurement"]["id"].stringValue()
        val fixed = post("/api/web/v1/measurements/$second/corrections", w.vet, measurement("WEIGHT", 7.5, "kg", "SCALE", at(10)) + ("correctionReason" to "Balança descalibrada")).expect(201)["measurement"]["id"].stringValue()

        val r = series(a, w.observer, "?type=WEIGHT").expect(200)
        assertEquals("WEIGHT", r.text("type"))
        assertEquals("kg", r.text("unit"))
        assertEquals(listOf(first, fixed), r["points"].map { it["measurementId"].stringValue() })
        assertFalse(r["points"][0]["corrected"].booleanValue())
        assertTrue(r["points"][1]["corrected"].booleanValue())
        assertTrue(r["points"][0]["ageDays"].intValue() > 365)
        assertEquals(0, BigDecimal("7.5").compareTo(r["current"]["value"].decimalValue()))
        assertNotNull(r["current"]["referenceStatus"])

        val young = jdbc.sql("SELECT young_max_days FROM species WHERE code = 'DOG'").query(Int::class.java).single()
        val band = r["referenceBand"]
        assertEquals(1, band.size())
        assertEquals("BREED", band[0]["basis"].stringValue())
        assertEquals(young + 1, band[0]["fromAgeDays"].intValue())
        assertEquals(0, BigDecimal("6").compareTo(band[0]["min"].decimalValue()))
        assertEquals(0, BigDecimal("9").compareTo(band[0]["max"].decimalValue()))
        assertFalse(band[0]["validated"].booleanValue())

        assertEquals(1, series(a, w.vet, "?type=WEIGHT&from=${today.minusDays(12)}&to=${today.minusDays(8)}").expect(200)["points"].size())
    }

    @Test
    fun `peso sem raca com peso adulto nao tem faixa e serie vazia devolve current nulo`() {
        val w = world()
        val a = dog(w)
        val r = series(a, w.vet, "?type=WEIGHT").expect(200)
        assertTrue(r["current"].isNull)
        assertEquals(0, r["points"].size())
        assertEquals(0, r["referenceBand"].size())
    }

    @Test
    fun `serie de temperatura traz uma faixa por grupo etario e ECC traz a faixa ideal da escala`() {
        val w = world()
        val a = dog(w)
        val enc = openEncounter(a, w)
        post("/api/web/v1/encounters/$enc/measurements", w.vet, measurement("TEMPERATURE", 38.6, "degC", "RECTAL", at(3))).expect(201)
        post("/api/web/v1/encounters/$enc/measurements", w.vet, measurement("BCS", 5, "score", null, at(3))).expect(201)

        val temp = series(a, w.vet, "?type=TEMPERATURE").expect(200)
        assertEquals("degC", temp.text("unit"))
        assertEquals(1, temp["points"].size())
        assertTrue(temp["referenceBand"].size() >= 1)
        temp["referenceBand"].forEach {
            assertEquals("SPECIES", it["basis"].stringValue())
            assertNotNull(it["min"])
            assertFalse(it["min"].isNull)
        }

        val bcs = series(a, w.vet, "?type=BCS").expect(200)
        assertEquals(1, bcs["points"].size())
        assertEquals(1, bcs["referenceBand"].size())
        assertEquals("BCS_SCALE", bcs["referenceBand"][0]["basis"].stringValue())
        assertFalse(bcs["referenceBand"][0]["max"].isNull)
    }

    @Test
    fun `serie valida tipo e escopo`() {
        val w = world()
        val a = dog(w)
        series(a, w.vet, "").expect(400)
        series(a, w.vet, "?type=HEART_RATE").expect(400)
        series(a, otherVet(), "?type=WEIGHT").expectProblem(404, "not-found")
        series(a, w.tutorUser, "?type=WEIGHT").expect(200)
        series(a, w.admin, "?type=WEIGHT").expect(200)
    }
}
