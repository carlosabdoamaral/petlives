package com.carlosamaral.petlives.clinical

import com.carlosamaral.petlives.support.AbstractIntegrationTest
import com.carlosamaral.petlives.support.Resp
import com.carlosamaral.petlives.support.TestUser
import java.math.BigDecimal
import java.time.Instant
import java.time.LocalDate
import java.util.UUID
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** Atendimentos, aferições, anamnese e correções (E1–E6, R1, R2) com o motor de alertas ligado. */
class ClinicalIntegrationTest : AbstractIntegrationTest() {


    class Ctx(val company: UUID, val address: UUID, val animal: UUID, val tutor: UUID, val vet: TestUser)

    private fun ctx(species: String = "DOG", birthDate: LocalDate? = LocalDate.now().minusYears(3)): Ctx {
        val company = fx.company()
        val address = fx.address(company)
        val tutor = fx.tutor(company, name = "Maria Tutora Sigilosa", phone = "(48) 98888-7777")
        val animal = fx.animal(address, tutor, speciesCode = species, birthDate = birthDate)
        return Ctx(company, address, animal, tutor, fx.vet(listOf(company), listOf(address)))
    }

    private fun ago(minutes: Long): String = Instant.now().minusSeconds(minutes * 60).toString()

    private fun openEncounter(c: Ctx, vet: TestUser = c.vet): String =
        post("/api/web/v1/encounters", vet, mapOf("animalId" to c.animal.toString(), "reason" to "Check-up", "startedAt" to ago(30))).expect(201).text("id")

    private fun temp(value: Any, method: String = "RECTAL", context: String? = null, eventAt: String = ago(10)): Map<String, Any?> =
        mapOf("type" to "TEMPERATURE", "numericValue" to value, "unit" to "degC", "method" to method, "eventAt" to eventAt, "context" to context).filterValues { it != null }

    private fun addMeasurement(encounter: String, body: Map<String, Any?>, vet: TestUser): Resp = post("/api/web/v1/encounters/$encounter/measurements", vet, body)

    private fun dec(node: tools.jackson.databind.JsonNode) = node.decimalValue()

    // ------------------------------------------------------------------ atendimento

    @Test
    fun `abre atendimento, repetir o mesmo id devolve o existente e segundo aberto do mesmo veterinario e 409`() {
        val c = ctx()
        val id = com.carlosamaral.petlives.shared.domain.Uuid7.generate().toString()
        val body = mapOf("id" to id, "animalId" to c.animal.toString(), "reason" to "Rotina", "startedAt" to ago(20))
        val created = post("/api/web/v1/encounters", c.vet, body).expect(201)
        assertEquals("OPEN", created.text("status"))
        assertEquals(id, created.text("id"))
        assertEquals(0, created["measurements"].size())
        assertEquals(c.vet.id.toString(), created["vet"]["id"].stringValue())
        assertEquals("WEB_PORTAL", created["authorship"]["sourceDevice"].stringValue())
        // mesmo id, mesmo conteúdo: 200; mesmo id com outro conteúdo: 409 id-already-used
        post("/api/web/v1/encounters", c.vet, body).expect(200)
        post("/api/web/v1/encounters", c.vet, body + ("reason" to "x") + ("startedAt" to ago(5))).expectProblem(409, "id-already-used")
        // outro atendimento do mesmo veterinário para o mesmo animal enquanto há um aberto
        val other = post("/api/web/v1/encounters", c.vet, mapOf("animalId" to c.animal.toString(), "startedAt" to ago(10))).expectProblem(409, "encounter-already-open")
        assertTrue(other["detail"].stringValue().contains(id))
    }

    @Test
    fun `administrador nao registra dado clinico, observador e tutor nao gravam`() {
        val c = ctx()
        val body = mapOf("animalId" to c.animal.toString(), "startedAt" to ago(10))
        post("/api/web/v1/encounters", fx.admin(), body).expectProblem(403, "admin-cannot-record-clinical")
        post("/api/web/v1/encounters", fx.observer(listOf(c.company), listOf(c.address)), body).expectProblem(403, "forbidden")
        post("/api/web/v1/encounters", fx.tutorUser(c.tutor, listOf(c.company), listOf(c.address)), body).expectProblem(403, "forbidden")
        val enc = openEncounter(c)
        post("/api/web/v1/encounters/$enc/measurements", fx.admin(), temp(38.5)).expectProblem(403, "admin-cannot-record-clinical")
        post("/api/web/v1/encounters/$enc/finish", fx.admin()).expectProblem(403, "admin-cannot-record-clinical")
    }

    @Test
    fun `evento no futuro e rejeitado e ate 5 minutos a frente e aceito`() {
        val c = ctx()
        post("/api/web/v1/encounters", c.vet, mapOf("animalId" to c.animal.toString(), "startedAt" to Instant.now().plusSeconds(3600).toString())).expectProblem(422, "event-in-future")
        val enc = openEncounter(c)
        addMeasurement(enc, temp(38.5, eventAt = Instant.now().plusSeconds(3600).toString()), c.vet).expectProblem(422, "event-in-future")
        addMeasurement(enc, temp(38.5, eventAt = Instant.now().plusSeconds(120).toString()), c.vet).expect(201)
    }

    // ------------------------------------------------------------------ escopo

    @Test
    fun `fora do escopo e 404, observador nao recebe dado de tutor e tutor ve so o proprio animal sem alertas`() {
        val c = ctx()
        val enc = openEncounter(c)
        addMeasurement(enc, temp(39.8), c.vet).expect(201)

        val otherCompany = fx.company()
        val otherAddress = fx.address(otherCompany)
        val stranger = fx.vet(listOf(otherCompany), listOf(otherAddress))
        get("/api/web/v1/encounters/$enc", stranger).expectProblem(404, "not-found")
        addMeasurement(enc, temp(38.5), stranger).expectProblem(404, "not-found")
        post("/api/web/v1/encounters/$enc/finish", stranger).expectProblem(404, "not-found")
        post("/api/web/v1/encounters", stranger, mapOf("animalId" to c.animal.toString(), "startedAt" to ago(5))).expectProblem(404, "not-found")
        assertEquals(0, get("/api/web/v1/encounters?animalId=${c.animal}", stranger).expect(200)["items"].size())

        val observer = fx.observer(listOf(c.company), listOf(c.address))
        val seen = get("/api/web/v1/encounters/$enc", observer).expect(200)
        val text = seen.body.toString()
        assertFalse(text.contains("Sigilosa") || text.contains("98888") || text.contains("@teste.petlives.local"), "observador recebeu dado de tutor: $text")
        assertEquals(1, seen["alerts"].size())
        post("/api/web/v1/encounters/$enc/measurements", observer, temp(38.5)).expectProblem(403, "forbidden")
        post("/api/web/v1/encounters/$enc/finish", observer).expectProblem(403, "forbidden")

        val tutor = fx.tutorUser(c.tutor, listOf(c.company), listOf(c.address))
        val own = get("/api/web/v1/encounters/$enc", tutor).expect(200)
        assertEquals(0, own["alerts"].size())
        assertEquals(0, own["references"].size())
        get("/api/web/v1/encounters", tutor).expectProblem(403, "forbidden")
        val strangerTutor = fx.tutorUser(fx.tutor(c.company), listOf(c.company), listOf(c.address))
        get("/api/web/v1/encounters/$enc", strangerTutor).expectProblem(404, "not-found")
    }

    @Test
    fun `lista de atendimentos respeita filtros, ordem e escopo`() {
        val c = ctx()
        val first = openEncounter(c)
        post("/api/web/v1/encounters/$first/finish", c.vet, mapOf("notes" to "Sem alterações")).expect(200)
        val second = openEncounter(c)
        val page = get("/api/web/v1/encounters?animalId=${c.animal}", c.vet).expect(200)
        assertEquals(2, page["totalCount"].intValue())
        assertEquals(second, page["items"][0]["id"].stringValue())   // -startedAt: o mais novo primeiro
        assertEquals(1, get("/api/web/v1/encounters?animalId=${c.animal}&status=FINISHED", c.vet).expect(200)["items"].size())
        assertEquals(0, get("/api/web/v1/encounters?animalId=${c.animal}&hasAlerts=true", c.vet).expect(200)["items"].size())
        addMeasurement(second, temp(39.8), c.vet).expect(201)
        assertEquals(1, get("/api/web/v1/encounters?animalId=${c.animal}&hasAlerts=true", c.vet).expect(200)["items"].size())
        get("/api/web/v1/encounters?sort=bogus", c.vet).expect(400)
    }

    // ------------------------------------------------------------------ aferição: limite rígido e referência

    @Test
    fun `limite rigido bloqueia com sugestao e nada e gravado`() {
        val c = ctx()
        val enc = openEncounter(c)
        val r = addMeasurement(enc, temp(398), c.vet).expectProblem(422, "hard-limit-violation")
        val e = r["errors"][0]
        assertEquals("numericValue", e["field"].stringValue())
        assertEquals("HARD_LIMIT", e["code"].stringValue())
        assertEquals(0, BigDecimal("39.8").compareTo(dec(e["suggestion"])))
        assertEquals(0, BigDecimal("30").compareTo(dec(e["min"])))
        assertEquals(0, BigDecimal("45").compareTo(dec(e["max"])))
        assertTrue(r["detail"].stringValue().contains("cães"))
        assertEquals(0, jdbc.sql("SELECT count(*) FROM measurement WHERE encounter_id = :e").param("e", UUID.fromString(enc)).query(Long::class.java).single())
        // valor impossível sem divisor que o conserte: sugestão nula
        val none = addMeasurement(enc, temp(5), c.vet).expectProblem(422, "hard-limit-violation")
        assertTrue(none["errors"][0]["suggestion"] == null || none["errors"][0]["suggestion"].isNull)
    }

    @Test
    fun `limite rigido tambem vale para cada leitura de pressao e para a temperatura ambiente`() {
        val c = ctx()
        val enc = openEncounter(c)
        val bp = mapOf(
            "type" to "BLOOD_PRESSURE", "unit" to "mmHg", "method" to "DOPPLER", "eventAt" to ago(5),
            "details" to mapOf("site" to "LIMB", "readings" to listOf(mapOf("systolic" to 150), mapOf("systolic" to 1500))),
        )
        val r = addMeasurement(enc, bp, c.vet).expectProblem(422, "hard-limit-violation")
        assertEquals("details.readings[1].systolic", r["errors"][0]["field"].stringValue())
        val amb = temp(38.5) + ("details" to mapOf("ambientTemperatureC" to 900))
        val r2 = addMeasurement(enc, amb, c.vet).expectProblem(422, "hard-limit-violation")
        assertEquals("details.ambientTemperatureC", r2["errors"][0]["field"].stringValue())
    }

    @Test
    fun `validacao de formato devolve 400 com o campo`() {
        val c = ctx()
        val enc = openEncounter(c)
        addMeasurement(enc, temp(38.5, method = "XYZ"), c.vet).expectProblem(400, "validation-error")
        addMeasurement(enc, temp(38.5) + ("unit" to "degF"), c.vet).expectProblem(400, "validation-error")
        addMeasurement(enc, mapOf("type" to "TEMPERATURE", "unit" to "degC", "method" to "RECTAL", "eventAt" to ago(1)), c.vet).expectProblem(400, "validation-error")
        addMeasurement(enc, temp(38.5) + ("context" to "NAP"), c.vet).expectProblem(400, "validation-error")
        addMeasurement(enc, mapOf("type" to "WEIGHT", "numericValue" to 10, "unit" to "kg", "eventAt" to ago(1)), c.vet).expectProblem(400, "validation-error") // método obrigatório
    }

    @Test
    fun `temperatura acima da faixa gera alerta e a resposta traz referencia`() {
        val c = ctx()
        val enc = openEncounter(c)
        val r = addMeasurement(enc, temp(39.8), c.vet).expect(201)
        val m = r["measurement"]
        assertEquals("ABOVE", m["referenceStatus"].stringValue())
        assertEquals("ADULT", m["ageGroup"].stringValue())
        assertEquals("REFERENCE_RANGE", m["reference"]["basis"].stringValue())
        assertEquals(0, BigDecimal("39.2").compareTo(dec(m["reference"]["max"])))
        assertEquals(false, m["corrected"].booleanValue())
        assertEquals(1, r["alerts"].size())
        val a = r["alerts"][0]
        assertEquals("TEMP-REF-01", a["ruleCode"].stringValue())
        assertEquals("WARNING", a["severity"].stringValue())
        assertEquals("OPEN", a["state"].stringValue())
        assertEquals("temperatura 39,8 °C", a["summary"].stringValue())
        assertEquals(m["id"].stringValue(), a["measurementId"].stringValue())
        assertEquals(c.animal.toString(), a["animal"]["id"].stringValue())
        // GET do atendimento traz a mesma aferição com a mesma referência e o alerta ativo
        val enc2 = get("/api/web/v1/encounters/$enc", c.vet).expect(200)
        assertEquals(1, enc2["measurements"].size())
        assertEquals(1, enc2["alerts"].size())
        assertTrue(enc2["references"].any { it["quantity"].stringValue() == "HEART_RATE" })
    }

    @Test
    fun `substituicao deixa so a regra de maior severidade por grandeza`() {
        val c = ctx()
        val enc = openEncounter(c)
        val r = addMeasurement(enc, temp(41.2), c.vet).expect(201)
        assertEquals(1, r["alerts"].size())
        assertEquals("TEMP-CAN-01", r["alerts"][0]["ruleCode"].stringValue())
        assertEquals("CRITICAL", r["alerts"][0]["severity"].stringValue())
    }

    @Test
    fun `contexto fora de repouso rebaixa para informativo e via auricular nao e comparavel`() {
        val c = ctx()
        val enc = openEncounter(c)
        val down = addMeasurement(enc, temp(39.8, context = "POST_EXERCISE"), c.vet).expect(201)
        assertEquals("INFO", down["alerts"][0]["severity"].stringValue())
        assertEquals(true, down["alerts"][0]["downgraded"].booleanValue())
        val ear = addMeasurement(enc, temp(41.8, method = "AURICULAR"), c.vet).expect(201)
        assertEquals("NOT_COMPARABLE", ear["measurement"]["referenceStatus"].stringValue())
        assertNull(ear["measurement"]["reference"].takeUnless { it.isNull })
        assertEquals(0, ear["alerts"].size())
    }

    @Test
    fun `pressao arterial e calculada das leituras descartando a primeira`() {
        val c = ctx()
        val enc = openEncounter(c)
        val bp = mapOf(
            "type" to "BLOOD_PRESSURE", "unit" to "mmHg", "method" to "DOPPLER", "eventAt" to ago(5),
            "details" to mapOf("site" to "LIMB", "readings" to listOf(mapOf("systolic" to 180), mapOf("systolic" to 150), mapOf("systolic" to 144))),
        )
        val r = addMeasurement(enc, bp, c.vet).expect(201)
        assertEquals(0, BigDecimal("147").compareTo(dec(r["measurement"]["numericValue"])))
        assertEquals("PA-CAN-01", r["alerts"][0]["ruleCode"].stringValue())
        assertEquals("INFO", r["alerts"][0]["severity"].stringValue())
    }

    @Test
    fun `hidratacao recalcula faixa sugerida e deficit pelo ultimo peso`() {
        val c = ctx()
        val enc = openEncounter(c)
        addMeasurement(enc, mapOf("type" to "WEIGHT", "numericValue" to 20, "unit" to "kg", "method" to "SCALE", "eventAt" to ago(8)), c.vet).expect(201)
        val body = mapOf(
            "type" to "HYDRATION", "numericValue" to 8, "unit" to "percent", "eventAt" to ago(2),
            "details" to mapOf("skinTurgor" to "DECREASED", "mucousMembranes" to "TACKY", "enophthalmos" to false, "crtSeconds" to 2.5, "suggestedPercent" to 99, "deficitMl" to 1),
        )
        val r = addMeasurement(enc, body, c.vet)
        // `suggestedPercent` e `deficitMl` do cliente não são chaves de entrada confiáveis: o servidor recalcula
        r.expect(201)
        val d = r["measurement"]["details"]
        assertTrue(dec(d["suggestedPercent"]).compareTo(BigDecimal("99")) != 0)
        assertEquals(0, BigDecimal("1600").compareTo(dec(d["deficitMl"])))   // 20 kg x 8% x 10
        assertEquals("HYD-03", d["hydrationReferenceCode"].stringValue())
        assertEquals(0, BigDecimal("7").compareTo(dec(d["suggestedPercent"])))   // ponto médio de 6 a 8 % (REV-03)
    }

    @Test
    fun `R-02 hidratacao sem sinais avaliados e aceita e nao sugere faixa nem deficit`() {
        val c = ctx()
        val enc = openEncounter(c)
        addMeasurement(enc, mapOf("type" to "WEIGHT", "numericValue" to 20, "unit" to "kg", "method" to "SCALE", "eventAt" to ago(8)), c.vet).expect(201)
        val r = addMeasurement(enc, mapOf("type" to "HYDRATION", "numericValue" to 6, "unit" to "percent", "eventAt" to ago(2)), c.vet).expect(201)
        val d = r["measurement"]["details"]
        assertTrue(d == null || d["hydrationReferenceCode"] == null || d["hydrationReferenceCode"].isNull, "sem sinais não há faixa: $d")
        assertTrue(d == null || d["suggestedPercent"] == null || d["suggestedPercent"].isNull)
        // só o turgor: as faixas que exigem mucosas ou TPC não casam
        val partial = addMeasurement(enc, mapOf("type" to "HYDRATION", "numericValue" to 8, "unit" to "percent", "eventAt" to ago(1), "details" to mapOf("skinTurgor" to "DECREASED")), c.vet).expect(201)
        val pd = partial["measurement"]["details"]
        assertTrue(pd["hydrationReferenceCode"] == null || pd["hydrationReferenceCode"].isNull, "turgor sozinho não casa faixa: $pd")
    }

    @Test
    fun `ECC fora do passo da escala e 400 e fora da escala e 422`() {
        val c = ctx()
        val enc = openEncounter(c)
        fun bcs(v: Any) = mapOf("type" to "BCS", "numericValue" to v, "unit" to "score", "eventAt" to ago(3))
        addMeasurement(enc, bcs(4.5), c.vet).expectProblem(400, "validation-error")
        addMeasurement(enc, bcs(12), c.vet).expectProblem(422, "hard-limit-violation")
        val ok = addMeasurement(enc, bcs(7), c.vet).expect(201)
        assertEquals("BCS_SCALE", ok["measurement"]["reference"]["basis"].stringValue())
        assertEquals("DOG_1_9", ok["measurement"]["details"]["bcsScaleCode"].stringValue())
        assertEquals("ECC-CAN-03", ok["alerts"][0]["ruleCode"].stringValue())
    }

    // ------------------------------------------------------------------ anamnese

    private fun template(): UUID {
        val id = UUID.randomUUID()
        val sections = """[{"code":"COMPLAINT","title":"Queixa","fields":[{"code":"REASON","label":"Motivo","type":"SELECT","options":["A","B"],"required":true},{"code":"NOTE","label":"Nota","type":"TEXT"}]}]"""
        jdbc.sql("INSERT INTO anamnesis_template (id, source_device, code, active, rule_version, species_id, sections, validated, source) VALUES (:id, 'SYSTEM', :c, true, 3, NULL, CAST(:s AS jsonb), false, 'teste')")
            .param("id", id).param("c", "T-${fx.next()}").param("s", sections).update()
        return id
    }

    @Test
    fun `anamnese e validada contra o modelo, uma por atendimento, e corrigida por nova versao`() {
        val c = ctx()
        val enc = openEncounter(c)
        val t = template()
        fun body(answers: Any) = mapOf("templateId" to t.toString(), "answers" to answers, "eventAt" to ago(5), "freeText" to "Tutor relata apatia")
        post("/api/web/v1/encounters/$enc/anamnesis", c.vet, body(mapOf("COMPLAINT" to mapOf("NOTE" to "x")))).expectProblem(400, "validation-error")   // obrigatório ausente
        post("/api/web/v1/encounters/$enc/anamnesis", c.vet, body(mapOf("COMPLAINT" to mapOf("REASON" to "Z")))).expectProblem(400, "validation-error")   // opção inválida
        post("/api/web/v1/encounters/$enc/anamnesis", c.vet, body(mapOf("OUTRA" to mapOf("X" to 1)))).expectProblem(400, "validation-error")
        val ok = post("/api/web/v1/encounters/$enc/anamnesis", c.vet, body(mapOf("COMPLAINT" to mapOf("REASON" to "A")))).expect(201)
        assertEquals(3, ok["template"]["ruleVersion"].intValue())
        assertEquals(false, ok["corrected"].booleanValue())
        post("/api/web/v1/encounters/$enc/anamnesis", c.vet, body(mapOf("COMPLAINT" to mapOf("REASON" to "B")))).expectProblem(409, "anamnesis-already-recorded")

        val id = ok.text("id")
        val fixed = post("/api/web/v1/anamneses/$id/corrections", c.vet, body(mapOf("COMPLAINT" to mapOf("REASON" to "B"))) + ("correctionReason" to "Motivo registrado errado"))
            .expect(201)
        assertEquals(id, fixed.text("previousVersionId"))
        assertEquals("B", fixed["answers"]["COMPLAINT"]["REASON"].stringValue())
        post("/api/web/v1/anamneses/$id/corrections", c.vet, body(mapOf("COMPLAINT" to mapOf("REASON" to "B")))).expectProblem(400, "validation-error")   // motivo obrigatório
        // o atendimento mostra só a versão vigente
        val seen = get("/api/web/v1/encounters/$enc", c.vet).expect(200)
        assertEquals(fixed.text("id"), seen["anamnesis"]["id"].stringValue())
        assertEquals(true, seen["anamnesis"]["previousVersionId"].isTextual)
    }

    // ------------------------------------------------------------------ finalizar

    @Test
    fun `finalizar exige conteudo, so o veterinario do atendimento, e depois nao aceita novas afericoes`() {
        val c = ctx()
        val enc = openEncounter(c)
        post("/api/web/v1/encounters/$enc/finish", c.vet).expectProblem(422, "encounter-empty")
        val colleague = fx.vet(listOf(c.company), listOf(c.address))
        addMeasurement(enc, temp(38.5), c.vet).expect(201)
        post("/api/web/v1/encounters/$enc/finish", colleague).expectProblem(403, "forbidden")
        val done = post("/api/web/v1/encounters/$enc/finish", c.vet, mapOf("notes" to "Alta")).expect(200)
        assertEquals("FINISHED", done.text("status"))
        assertEquals("Alta", done.text("notes"))
        assertNotNull(done["finishedAt"].stringValue())
        post("/api/web/v1/encounters/$enc/finish", c.vet).expectProblem(422, "encounter-not-open")
        addMeasurement(enc, temp(38.5), c.vet).expectProblem(422, "encounter-not-open")
        // depois de finalizado, o veterinário pode abrir outro
        openEncounter(c)
    }

    @Test
    fun `atendimento so com observacao pode ser finalizado e composite de atendimento dispara na aferição`() {
        val c = ctx()
        val enc = openEncounter(c)
        post("/api/web/v1/encounters/$enc/finish", c.vet, mapOf("notes" to "Orientação ao tutor")).expect(200)
        // cólica equina: FC > 60 e TPC >= 3 no mesmo atendimento (regra COMPOSITE do banco)
        val horse = ctx(species = "EQUINE")
        val henc = openEncounter(horse)
        val hr = addMeasurement(henc, mapOf("type" to "HEART_RATE", "numericValue" to 72, "unit" to "bpm", "method" to "AUSCULTATION", "eventAt" to ago(4)), horse.vet).expect(201)
        assertTrue(hr["alerts"].none { it["ruleCode"].stringValue() == "COLICA-EQU-01" })
        val crt = addMeasurement(henc, mapOf("type" to "CRT", "numericValue" to 3.5, "unit" to "s", "eventAt" to ago(3)), horse.vet).expect(201)
        assertTrue(crt["alerts"].any { it["ruleCode"].stringValue() == "COLICA-EQU-01" }, crt.body.toString())
        val colic = crt["alerts"].first { it["ruleCode"].stringValue() == "COLICA-EQU-01" }
        assertEquals(henc, colic["encounterId"].stringValue())
        assertTrue(colic["measurementId"].isNull)
    }

    // ------------------------------------------------------------------ correções

    @Test
    fun `correcao cria nova versao, resolve os alertas de faixa da anterior e a lista mostra o historico`() {
        val c = ctx()
        val enc = openEncounter(c)
        val first = addMeasurement(enc, temp(39.8), c.vet).expect(201)
        val v1 = first["measurement"]["id"].stringValue()
        val alertId = first["alerts"][0]["id"].stringValue()

        post("/api/web/v1/measurements/$v1/corrections", c.vet, temp(38.5)).expectProblem(400, "validation-error")   // motivo obrigatório
        post("/api/web/v1/measurements/$v1/corrections", c.vet, temp(38.5) + ("correctionReason" to "ok")).expectProblem(400, "validation-error")   // mínimo de 5
        post("/api/web/v1/measurements/$v1/corrections", c.vet, temp(398) + ("correctionReason" to "Erro de digitação")).expectProblem(422, "hard-limit-violation")

        val fix = post("/api/web/v1/measurements/$v1/corrections", c.vet, temp(38.5) + ("correctionReason" to "Erro de digitação")).expect(201)
        val v2 = fix["measurement"]["id"].stringValue()
        assertEquals(v1, fix["measurement"]["previousVersionId"].stringValue())
        assertEquals("Erro de digitação", fix["measurement"]["correctionReason"].stringValue())
        assertEquals("WITHIN", fix["measurement"]["referenceStatus"].stringValue())
        assertEquals(0, fix["alerts"].size())

        val alert = get("/api/web/v1/alerts/$alertId", c.vet).expect(200)
        assertEquals("RESOLVED", alert["state"].stringValue())
        assertEquals("Aferição corrigida", alert["resolved"]["note"].stringValue())
        assertTrue(alert["resolved"]["by"].isNull)

        val seen = get("/api/web/v1/encounters/$enc", c.vet).expect(200)
        assertEquals(1, seen["measurements"].size())
        assertEquals(v2, seen["measurements"][0]["id"].stringValue())
        assertEquals(v1, seen["measurements"][0]["previousVersions"][0]["id"].stringValue())
        assertEquals(true, seen["measurements"][0]["previousVersions"][0]["corrected"].booleanValue())
        assertEquals(0, seen["alerts"].size())

        // ADMIN corrige (ADR-016); observador não
        val admin = fx.admin()
        post("/api/web/v1/measurements/$v2/corrections", admin, temp(38.7) + ("correctionReason" to "Ajuste do administrador")).expect(201)
        post("/api/web/v1/measurements/$v2/corrections", fx.observer(listOf(c.company), listOf(c.address)), temp(38.7) + ("correctionReason" to "Tentativa")).expectProblem(403, "forbidden")
        // correção em atendimento finalizado continua permitida
        post("/api/web/v1/encounters/$enc/finish", c.vet).expect(200)
        val last = jdbc.sql("SELECT id FROM measurement WHERE encounter_id = :e AND id NOT IN (SELECT previous_version_id FROM measurement WHERE previous_version_id IS NOT NULL)").param("e", UUID.fromString(enc)).query(UUID::class.java).single()
        post("/api/web/v1/measurements/$last/corrections", c.vet, temp(38.6) + ("correctionReason" to "Após finalizar")).expect(201)
    }

    @Test
    fun `fora do escopo a correcao e 404 e o tipo nao muda`() {
        val c = ctx()
        val enc = openEncounter(c)
        val v1 = addMeasurement(enc, temp(38.5), c.vet).expect(201)["measurement"]["id"].stringValue()
        val stranger = fx.vet(listOf(fx.company()), emptyList())
        post("/api/web/v1/measurements/$v1/corrections", stranger, temp(38.4) + ("correctionReason" to "Tentativa")).expectProblem(404, "not-found")
        post("/api/web/v1/measurements/$v1/corrections", c.vet, mapOf("type" to "HEART_RATE", "numericValue" to 90, "unit" to "bpm", "eventAt" to ago(1), "correctionReason" to "Trocar tipo")).expectProblem(400, "validation-error")
        post("/api/web/v1/measurements/${UUID.randomUUID()}/corrections", c.vet, temp(38.4) + ("correctionReason" to "Inexistente")).expectProblem(404, "not-found")
    }

    @Test
    fun `corrigir versao ja corrigida marca as concorrentes como divergentes e versao preterida e 422`() {
        val c = ctx()
        val enc = openEncounter(c)
        val v1 = addMeasurement(enc, temp(38.5), c.vet).expect(201)["measurement"]["id"].stringValue()
        val a = post("/api/web/v1/measurements/$v1/corrections", c.vet, temp(38.6) + ("correctionReason" to "Primeira correção")).expect(201)["measurement"]
        assertEquals(false, a["divergentCorrection"].booleanValue())
        val b = post("/api/web/v1/measurements/$v1/corrections", fx.vet(listOf(c.company), listOf(c.address)), temp(38.7) + ("correctionReason" to "Segunda correção")).expect(201)["measurement"]
        assertEquals(true, b["divergentCorrection"].booleanValue())
        val flagA = jdbc.sql("SELECT divergent_correction FROM measurement WHERE id = :id").param("id", UUID.fromString(a["id"].stringValue())).query(Boolean::class.java).single()
        assertTrue(flagA)
        // as duas concorrentes seguem vigentes até o conflito ser resolvido
        assertEquals(2, get("/api/web/v1/encounters/$enc", c.vet).expect(200)["measurements"].size())

        // versão preterida por conflito não aceita correção
        chooseVersion(fx.admin(), "measurement", UUID.fromString(v1), UUID.fromString(b["id"].stringValue())).expect(200)
        post("/api/web/v1/measurements/${a["id"].stringValue()}/corrections", c.vet, temp(38.4) + ("correctionReason" to "Sobre preterida")).expectProblem(422, "version-rejected")
        assertEquals(1, get("/api/web/v1/encounters/$enc", c.vet).expect(200)["measurements"].size())
    }

    // ------------------------------------------------------------------ tendência de peso

    @Test
    fun `perda de peso na janela gera alerta de tendencia com texto em portugues`() {
        val c = ctx()
        val enc = openEncounter(c)
        fun weight(v: Any, daysAgo: Long) = mapOf("type" to "WEIGHT", "numericValue" to v, "unit" to "kg", "method" to "SCALE", "eventAt" to Instant.now().minusSeconds(daysAgo * 86400).toString())
        assertEquals(0, addMeasurement(enc, weight(10, 14), c.vet).expect(201)["alerts"].size())   // só 1 pesagem: sem tendência
        val r = addMeasurement(enc, weight(9.2, 0), c.vet).expect(201)
        val trend = r["alerts"].first { it["type"].stringValue() == "TREND" }
        assertEquals("PESO-CAN-01", trend["ruleCode"].stringValue())
        assertEquals("perda de peso de 8% em 14 dias", trend["summary"].stringValue())
        // estimativa visual nunca conta
        val visual = addMeasurement(enc, weight(8, 0) + ("method" to "VISUAL_ESTIMATE"), c.vet).expect(201)
        assertTrue(visual["alerts"].none { it["type"].stringValue() == "TREND" })
    }
    @Test
    fun `REV-04 sugestao de peso so existe com peso anterior plausivel`() {
        val c = ctx()
        val enc = openEncounter(c)
        fun weight(v: Any, minutesAgo: Long) = mapOf("type" to "WEIGHT", "numericValue" to v, "unit" to "kg", "method" to "SCALE", "eventAt" to ago(minutesAgo))
        // sem peso anterior: 1000 kg não vira "100" nem "10" por adivinhação
        val first = addMeasurement(enc, weight(1000, 20), c.vet).expectProblem(422, "hard-limit-violation")
        assertTrue(first["errors"][0]["suggestion"] == null || first["errors"][0]["suggestion"].isNull)
        addMeasurement(enc, weight(10, 15), c.vet).expect(201)
        // com 10 kg vigentes, 1000 -> 10 (o candidato dentro do limite e a ±30 % do peso anterior)
        val r = addMeasurement(enc, weight(1000, 10), c.vet).expectProblem(422, "hard-limit-violation")
        assertEquals(0, BigDecimal("10").compareTo(dec(r["errors"][0]["suggestion"])))
        // 250 kg: 25 não está a ±30 % de 10 kg e 2,5 também não
        val far = addMeasurement(enc, weight(250, 9), c.vet).expectProblem(422, "hard-limit-violation")
        assertTrue(far["errors"][0]["suggestion"] == null || far["errors"][0]["suggestion"].isNull)
    }

    @Test
    fun `R-05 corrigir a pesagem resolve a tendencia que ela gerou`() {
        val c = ctx()
        val enc = openEncounter(c)
        fun weight(v: Any, daysAgo: Long) = mapOf("type" to "WEIGHT", "numericValue" to v, "unit" to "kg", "method" to "SCALE", "eventAt" to Instant.now().minusSeconds(daysAgo * 86400).toString())
        addMeasurement(enc, weight(10, 14), c.vet).expect(201)
        val loss = addMeasurement(enc, weight(9.2, 0), c.vet).expect(201)
        val trend = loss["alerts"].first { it["type"].stringValue() == "TREND" }
        val fix = post("/api/web/v1/measurements/${loss["measurement"]["id"].stringValue()}/corrections", c.vet, weight(9.9, 0) + ("correctionReason" to "Balança descalibrada")).expect(201)
        assertTrue(fix["alerts"].none { it["type"].stringValue() == "TREND" })
        val resolved = get("/api/web/v1/alerts/${trend["id"].stringValue()}", c.vet).expect(200)
        assertEquals("RESOLVED", resolved["state"].stringValue())
        assertEquals("Aferição corrigida", resolved["resolved"]["note"].stringValue())
    }

    @Test
    fun `REV-11 e R-05 colica substitui a FC equina e corrigir o TPC desfaz a composta e restaura a FC`() {
        val horse = ctx(species = "EQUINE")
        val enc = openEncounter(horse)
        val hr = addMeasurement(enc, mapOf("type" to "HEART_RATE", "numericValue" to 72, "unit" to "bpm", "method" to "AUSCULTATION", "eventAt" to ago(4)), horse.vet).expect(201)
        val fc = hr["alerts"].first { it["ruleCode"].stringValue() == "FC-EQU-02" }
        val crt = addMeasurement(enc, mapOf("type" to "CRT", "numericValue" to 3.5, "unit" to "s", "eventAt" to ago(3)), horse.vet).expect(201)
        val colic = crt["alerts"].first { it["ruleCode"].stringValue() == "COLICA-EQU-01" }
        val superseded = get("/api/web/v1/alerts/${fc["id"].stringValue()}", horse.vet).expect(200)
        assertEquals("RESOLVED", superseded["state"].stringValue())
        assertEquals("Substituído por COLICA-EQU-01", superseded["resolved"]["note"].stringValue())
        // uma nova FC > 60 no atendimento não recria a regra substituída enquanto a composta está ativa
        val hr2 = addMeasurement(enc, mapOf("type" to "HEART_RATE", "numericValue" to 80, "unit" to "bpm", "method" to "AUSCULTATION", "eventAt" to ago(2)), horse.vet).expect(201)
        assertTrue(hr2["alerts"].none { it["ruleCode"].stringValue() == "FC-EQU-02" })
        // TPC corrigido para normal: a composta é resolvida e a FC volta a sinalizar
        post("/api/web/v1/measurements/${crt["measurement"]["id"].stringValue()}/corrections", horse.vet,
            mapOf("type" to "CRT", "numericValue" to 1.5, "unit" to "s", "eventAt" to ago(3), "correctionReason" to "Valor digitado errado")).expect(201)
        val gone = get("/api/web/v1/alerts/${colic["id"].stringValue()}", horse.vet).expect(200)
        assertEquals("RESOLVED", gone["state"].stringValue())
        assertEquals("Aferição corrigida", gone["resolved"]["note"].stringValue())
        val open = jdbc.sql("SELECT rule_code FROM alert WHERE encounter_id = :e AND state IN ('OPEN', 'ACKNOWLEDGED')").param("e", UUID.fromString(enc)).query(String::class.java).list()
        assertTrue("FC-EQU-02" in open, "FC volta a sinalizar: $open")
        assertTrue("COLICA-EQU-01" !in open)
    }
    @Test
    fun `REV-06 perda de peso apos parto ou aborto recente nao gera tendencia`() {
        for (type in listOf("ABORTION", "BIRTH")) {
            val c = ctx()
            val female = fx.animal(c.address, c.tutor, "FEMALE", "DOG", birthDate = LocalDate.now().minusYears(3))
            fun weight(v: Any, daysAgo: Long) = mapOf(
                "animalId" to female.toString(), "type" to "WEIGHT", "numericValue" to v, "unit" to "kg", "method" to "SCALE",
                "eventAt" to Instant.now().minusSeconds(daysAgo * 86400).toString(),
            )
            val encounter = post("/api/web/v1/encounters", c.vet, mapOf("animalId" to female.toString(), "reason" to "Pós-parto", "startedAt" to ago(60))).expect(201).text("id")
            addMeasurement(encounter, weight(10, 14).minus("animalId"), c.vet).expect(201)
            post("/api/web/v1/reproductive-events", c.vet, mapOf("animalId" to female.toString(), "type" to type, "eventAt" to Instant.now().minusSeconds(10 * 86400).toString())).expect(201)
            val r = addMeasurement(encounter, weight(8.8, 0).minus("animalId"), c.vet).expect(201)
            assertTrue(r["alerts"].none { it["type"].stringValue() == "TREND" }, "$type: ${r["alerts"]}")
        }
    }
    @Test
    fun `REV-12 FC equina acima de 60 em pos-exercicio vira WARNING rebaixado`() {
        val horse = ctx(species = "EQUINE")
        val enc = openEncounter(horse)
        val rest = addMeasurement(enc, mapOf("type" to "HEART_RATE", "numericValue" to 72, "unit" to "bpm", "method" to "AUSCULTATION", "eventAt" to ago(5)), horse.vet).expect(201)
        assertEquals("CRITICAL", rest["alerts"].first { it["ruleCode"].stringValue() == "FC-EQU-02" }["severity"].stringValue())
        val exercise = addMeasurement(enc, mapOf("type" to "HEART_RATE", "numericValue" to 75, "unit" to "bpm", "method" to "AUSCULTATION", "context" to "POST_EXERCISE", "eventAt" to ago(4)), horse.vet).expect(201)
        val fc = exercise["alerts"].first { it["ruleCode"].stringValue() == "FC-EQU-02" }
        assertEquals("WARNING", fc["severity"].stringValue())
        assertTrue(fc["downgraded"].booleanValue())
    }

    @Test
    fun `R-16 pressao de neonato nao gera alerta de pressao`() {
        val c = ctx(birthDate = LocalDate.now().minusDays(3))
        val enc = openEncounter(c)
        val bp = mapOf(
            "type" to "BLOOD_PRESSURE", "unit" to "mmHg", "method" to "DOPPLER", "eventAt" to ago(5),
            "details" to mapOf("site" to "LIMB", "readings" to listOf(mapOf("systolic" to 210), mapOf("systolic" to 205), mapOf("systolic" to 200))),
        )
        val r = addMeasurement(enc, bp, c.vet).expect(201)
        assertTrue(r["alerts"].none { it["ruleCode"].stringValue().startsWith("PA-") }, r["alerts"].toString())
    }
    @Test
    fun `correcao de uma afericao nao recria nem altera alertas de outra afericao do atendimento`() {
        val c = ctx()
        val enc = openEncounter(c)
        val temp = addMeasurement(enc, temp(39.8), c.vet).expect(201)
        val tempAlert = temp["alerts"][0]["id"].stringValue()
        val hr = addMeasurement(enc, mapOf("type" to "HEART_RATE", "numericValue" to 80, "unit" to "bpm", "method" to "AUSCULTATION", "eventAt" to ago(5)), c.vet).expect(201)
        fun alertRows() = jdbc.sql("SELECT id, state, rule_code FROM alert WHERE encounter_id = :e ORDER BY id").param("e", UUID.fromString(enc))
            .query { rs, _ -> Triple(rs.getString("id"), rs.getString("state"), rs.getString("rule_code")) }.list()
        val before = alertRows()
        post("/api/web/v1/measurements/${hr["measurement"]["id"].stringValue()}/corrections", c.vet,
            mapOf("type" to "HEART_RATE", "numericValue" to 82, "unit" to "bpm", "method" to "AUSCULTATION", "eventAt" to ago(5), "correctionReason" to "Ajuste da contagem")).expect(201)
        val after = alertRows()
        assertEquals(before.filter { it.first == tempAlert }, after.filter { it.first == tempAlert })
        assertEquals(1, after.count { it.third == "TEMP-REF-01" }, "o alerta de temperatura não é recriado: $after")
    }
}
