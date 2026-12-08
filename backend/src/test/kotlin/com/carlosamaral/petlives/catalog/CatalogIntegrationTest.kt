package com.carlosamaral.petlives.catalog

import com.carlosamaral.petlives.shared.domain.Uuid7
import com.carlosamaral.petlives.support.AbstractIntegrationTest
import com.carlosamaral.petlives.support.Resp
import java.util.UUID
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Test

class CatalogIntegrationTest : AbstractIntegrationTest() {
    private val admin by lazy { fx.admin() }
    private val base = "/api/admin/v1/catalogs"

    /** O banco é compartilhado: regra de alerta ativa criada aqui dispararia nos testes clínicos e de alertas. */
    @AfterEach
    fun deactivateTestRules() {
        jdbc.sql("UPDATE alert_rule SET active = false WHERE active AND code LIKE 'RULE-TST%'").update()
    }

    private fun code(prefix: String) = "$prefix-${fx.next()}"
    private fun version() = jdbc.sql("SELECT current_version FROM catalog_version WHERE id = 1").query(Long::class.java).single()

    private fun newSpecies(): Resp = post("$base/species", admin, mapOf("code" to code("TST"), "name" to "Espécie de Teste", "source" to "teste automatizado"))

    private fun newHardLimit(speciesId: String, extra: Map<String, Any?> = emptyMap()): Resp =
        post("$base/hard-limits", admin, mapOf("code" to code("HL-TST"), "speciesId" to speciesId, "quantity" to "WEIGHT", "minValue" to 0.1, "maxValue" to 500, "unit" to "kg", "source" to "teste") + extra)

    @Test
    fun `catalogos semeados listam, filtram e so as versoes ativas aparecem por padrao`() {
        val species = get("$base/species?limit=100", admin).expect(200)
        assertTrue(species["items"].size() >= 9)
        assertFalse(species["items"][0]["validated"].booleanValue(), "a semente nasce não validada (regra de ouro 6)")
        val dog = fx.speciesId("DOG")
        val ranges = get("$base/reference-ranges?speciesId=$dog&limit=100", admin).expect(200)
        assertTrue(ranges["items"].size() > 0)
        assertTrue(ranges["items"].all { it["active"].booleanValue() && it["speciesId"].stringValue() == dog.toString() })
        assertTrue(get("$base/alert-rules?q=temperatura&limit=100", admin).expect(200)["items"].size() > 0)
        get("$base/nao-existe", admin).expect(404)
    }

    @Test
    fun `criar registro nasce nao validado, codigo e unico e id do cliente e idempotente`() {
        val created = newSpecies().expect(201)
        assertFalse(created["validated"].booleanValue())
        assertTrue(created["validatedBy"].isNull)
        val code = created.text("code")
        post("$base/species", admin, mapOf("code" to code.lowercase(), "name" to "Outra", "source" to "x")).expectProblem(409, "code-already-used")
        post("$base/species", admin, mapOf("code" to "x y", "name" to "Outra", "source" to "x")).expect(400)
        post("$base/species", admin, mapOf("code" to code("TST"), "name" to "Sem fonte")).expect(400)
        val id = Uuid7.generate().toString()
        val body = mapOf("id" to id, "code" to code("TST"), "name" to "Idem", "source" to "x")
        post("$base/species", admin, body).expect(201)
        post("$base/species", admin, body).expect(200)
        post("$base/species", admin, body + ("code" to code("TST"))).expectProblem(409, "id-already-used")
    }

    @Test
    fun `raca exige especie existente e o codigo e unico por especie`() {
        val sp = newSpecies().expect(201).text("id")
        val sp2 = newSpecies().expect(201).text("id")
        val body = mapOf("code" to "SRD", "speciesId" to sp, "name" to "Sem raça", "source" to "teste")
        post("$base/breeds", admin, body).expect(201)
        post("$base/breeds", admin, body).expectProblem(409, "code-already-used")
        post("$base/breeds", admin, body + ("speciesId" to sp2)).expect(201)
        post("$base/breeds", admin, body + mapOf("code" to "OUTRA", "speciesId" to UUID.randomUUID().toString())).expect(400)
        post("$base/breeds", admin, body + mapOf("code" to "PESO", "adultWeightMinKg" to 30, "adultWeightMaxKg" to 10)).expect(400)
    }

    @Test
    fun `catalogo versionado - editar cria a proxima versao, retira a anterior e exige baseVersion atual`() {
        val sp = newSpecies().expect(201).text("id")
        val v1 = newHardLimit(sp).expect(201)
        assertEquals(1, v1["ruleVersion"].asInt())
        val id1 = v1.text("id")
        val v2 = patch("$base/hard-limits/$id1", admin, mapOf("baseVersion" to v1["version"].asLong(), "maxValue" to 400)).expect(201)
        assertEquals(2, v2["ruleVersion"].asInt())
        assertNotEquals(id1, v2.text("id"))
        assertEquals(v1.text("code"), v2.text("code"))
        assertTrue(v2["active"].booleanValue())
        assertFalse(v2["validated"].booleanValue())
        // a versão anterior ficou retirada e não aparece por padrão
        val old = get("$base/hard-limits/$id1", admin).expect(200)
        assertFalse(old["active"].booleanValue()); assertFalse(old["retiredAt"].isNull)
        assertEquals(500, old["maxValue"].asInt())
        val code = v1.text("code")
        assertEquals(1, get("$base/hard-limits?q=$code", admin)["items"].size())
        assertEquals(2, get("$base/hard-limits?q=$code&includeRetired=true", admin)["items"].size())
        // editar a versão já retirada ou com baseVersion velho: 409
        patch("$base/hard-limits/$id1", admin, mapOf("baseVersion" to v1["version"].asLong(), "maxValue" to 300)).expectProblem(409, "version-conflict")
        patch("$base/hard-limits/${v2.text("id")}", admin, mapOf("baseVersion" to 999, "maxValue" to 300)).expectProblem(409, "version-conflict")
        // sem mudança real: não cria versão
        patch("$base/hard-limits/${v2.text("id")}", admin, mapOf("baseVersion" to v2["version"].asLong(), "maxValue" to 400)).expect(200)
            .also { assertEquals(2, it["ruleVersion"].asInt()) }
        // regras de valor
        patch("$base/hard-limits/${v2.text("id")}", admin, mapOf("baseVersion" to v2["version"].asLong(), "minValue" to 900)).expect(400)
        patch("$base/hard-limits/${v2.text("id")}", admin, mapOf("baseVersion" to v2["version"].asLong(), "unit" to "g")).expect(400)
        patch("$base/hard-limits/${v2.text("id")}", admin, mapOf("baseVersion" to v2["version"].asLong(), "code" to "NOVO")).expect(400)
    }

    @Test
    fun `chave ativa duplicada de limite rigido responde 409`() {
        val sp = newSpecies().expect(201).text("id")
        newHardLimit(sp).expect(201)
        newHardLimit(sp).expectProblem(409, "code-already-used")
    }

    @Test
    fun `regra de alerta valida o vocabulario de params`() {
        val params = mapOf("operator" to ">", "threshold" to 40)
        val body = mapOf("code" to code("RULE-TST"), "name" to "Regra de teste", "type" to "RANGE", "severity" to "WARNING", "quantity" to "TEMPERATURE", "params" to params, "description" to "Teste", "source" to "teste")
        post("$base/alert-rules", admin, body + ("params" to mapOf("operator" to ">", "chaveInventada" to 1))).expect(400)
        post("$base/alert-rules", admin, body - "params").expect(400)
        post("$base/alert-rules", admin, body + ("quantity" to "ALTURA")).expect(400)
        val created = post("$base/alert-rules", admin, body).expect(201)
        assertEquals(40, created["params"]["threshold"].asInt())
        val v2 = patch("$base/alert-rules/${created.text("id")}", admin, mapOf("baseVersion" to created["version"].asLong(), "params" to mapOf("operator" to ">=", "threshold" to 39))).expect(201)
        assertEquals(2, v2["ruleVersion"].asInt())
        assertEquals(39, v2["params"]["threshold"].asInt())
        // a regra da semente também é editável gerando nova versão
        val seeded = get("$base/alert-rules?q=TEMP-REF-01", admin)["items"][0]
        patch("$base/alert-rules/${seeded["id"].stringValue()}", admin, mapOf("baseVersion" to seeded["version"].asLong(), "description" to "Descrição revisada")).expect(201)
    }

    @Test
    fun `catalogo simples edita no lugar e usa baseVersion como trava otimista`() {
        val created = post("$base/foods", admin, mapOf("code" to code("FOOD-TST"), "name" to "Ração teste", "defaultUnit" to "kg", "category" to "DRY_FOOD")).expect(201)
        val id = created.text("id"); val v = created["version"].asLong()
        val edited = patch("$base/foods/$id", admin, mapOf("baseVersion" to v, "name" to "Ração revisada")).expect(200)
        assertEquals(id, edited.text("id")); assertTrue(edited["version"].asLong() > v)
        patch("$base/foods/$id", admin, mapOf("baseVersion" to v, "name" to "Velha")).expectProblem(409, "version-conflict")
        post("$base/foods", admin, mapOf("code" to code("F"), "name" to "x", "defaultUnit" to "lb")).expect(400)
        patch("$base/foods/$id", admin, mapOf("name" to "sem versão")).expect(400)
    }

    @Test
    fun `vacina grava doses e o PATCH substitui o conjunto inteiro`() {
        val sp = fx.speciesId("DOG").toString()
        val created = post("$base/vaccines", admin, mapOf(
            "code" to code("VAC-TST"), "name" to "Vacina de teste", "speciesId" to sp, "core" to true, "source" to "teste",
            "doses" to listOf(mapOf("doseNumber" to 1, "label" to "1ª dose", "ageWeeks" to 8), mapOf("doseNumber" to 2, "label" to "2ª dose", "intervalDaysFromPrevious" to 21)),
        )).expect(201)
        assertEquals(2, created["doses"].size())
        assertEquals("${created.text("code")}-D1", created["doses"][0]["code"].stringValue())
        val replaced = patch("$base/vaccines/${created.text("id")}", admin, mapOf("baseVersion" to created["version"].asLong(), "doses" to listOf(mapOf("code" to "${created.text("code")}-D1", "doseNumber" to 1, "label" to "Dose única")))).expect(200)
        assertEquals(1, replaced["doses"].size())
        assertEquals("Dose única", replaced["doses"][0]["label"].stringValue())
        post("$base/vaccines", admin, mapOf("code" to code("V"), "name" to "x", "speciesId" to sp, "source" to "t", "doses" to listOf(mapOf("doseNumber" to 1, "label" to "a"), mapOf("doseNumber" to 1, "label" to "b")))).expect(400)
    }

    @Test
    fun `retirar nunca apaga e validar registra quem validou`() {
        val food = post("$base/foods", admin, mapOf("code" to code("FOOD-RET"), "name" to "Retirável", "defaultUnit" to "g")).expect(201).text("id")
        delete("$base/foods/$food", admin).expect(204)
        get("$base/foods/$food", admin).expect(200).also { assertFalse(it["active"].booleanValue()) }
        delete("$base/foods/$food", admin).expect(204)
        val bundleFoods = get("/api/web/v1/catalogs", admin).expect(200)["foods"].map { it["id"].stringValue() }
        assertFalse(food in bundleFoods)
        // validar
        val sp = newSpecies().expect(201).text("id")
        val validated = post("$base/species/$sp/validate", admin).expect(200)
        assertTrue(validated["validated"].booleanValue())
        assertEquals(admin.id.toString(), validated["validatedBy"]["id"].stringValue())
        assertFalse(validated["validatedAt"].isNull)
        post("$base/foods/$food/validate", admin).expect(400)
    }

    @Test
    fun `somente administrador acessa a administracao de catalogos`() {
        val vet = fx.vet(listOf(fx.company()), emptyList())
        get("$base/species", vet).expectProblem(403, "forbidden")
        post("$base/species", vet, mapOf("code" to "X")).expectProblem(403, "forbidden")
        get("/api/admin/v1/catalog-suggestions", vet).expectProblem(403, "forbidden")
    }

    @Test
    fun `sugestao do veterinario - aceitar cria, aceitar edita, rejeitar exige motivo e nao revisa duas vezes`() {
        val company = fx.company(); val address = fx.address(company)
        val vet = fx.vet(listOf(company), listOf(address))
        val suggest = "/api/web/v1/catalog-suggestions"
        post(suggest, admin, mapOf("catalog" to "foods", "payload" to mapOf("name" to "x"), "justification" to "teste")).expectProblem(403, "forbidden")
        post(suggest, vet, mapOf("catalog" to "inexistente", "payload" to mapOf<String, Any>(), "justification" to "x")).expect(400)
        post(suggest, vet, mapOf("catalog" to "foods", "payload" to mapOf("name" to "x"))).expect(400)

        val newCode = code("FOOD-SUG")
        val s1 = post(suggest, vet, mapOf("catalog" to "foods", "payload" to mapOf("code" to newCode, "name" to "Sugerida", "defaultUnit" to "kg"), "justification" to "Falta no catálogo")).expect(201)
        assertEquals("PENDING", s1.text("status")); assertEquals(vet.id.toString(), s1["suggestedBy"]["id"].stringValue())
        val pending = get("/api/admin/v1/catalog-suggestions?catalog=foods&limit=100", admin).expect(200)
        assertTrue(pending["items"].any { it["id"].stringValue() == s1.text("id") })
        post("/api/admin/v1/catalog-suggestions/${s1.text("id")}/review", admin, mapOf("decision" to "ACCEPT")).expect(200).also { assertEquals("ACCEPTED", it["status"].stringValue()) }
        assertEquals(1, get("$base/foods?q=$newCode", admin)["items"].size())
        post("/api/admin/v1/catalog-suggestions/${s1.text("id")}/review", admin, mapOf("decision" to "REJECT", "reviewNote" to "tarde")).expectProblem(422, "suggestion-already-reviewed")

        // edição de alvo existente
        val food = post("$base/foods", admin, mapOf("code" to code("FOOD-ALV"), "name" to "Alvo", "defaultUnit" to "g")).expect(201)
        val s2 = post(suggest, vet, mapOf("catalog" to "FOOD", "targetId" to food.text("id"), "payload" to mapOf("name" to "Alvo corrigido"), "justification" to "Nome errado")).expect(201)
        post("/api/admin/v1/catalog-suggestions/${s2.text("id")}/review", admin, mapOf("decision" to "ACCEPT")).expect(200)
        assertEquals("Alvo corrigido", get("$base/foods/${food.text("id")}", admin)["name"].stringValue())

        // rejeição
        val s3 = post(suggest, vet, mapOf("catalog" to "foods", "payload" to mapOf("name" to "x"), "justification" to "x")).expect(201)
        post("/api/admin/v1/catalog-suggestions/${s3.text("id")}/review", admin, mapOf("decision" to "REJECT")).expect(400)
        post("/api/admin/v1/catalog-suggestions/${s3.text("id")}/review", admin, mapOf("decision" to "REJECT", "reviewNote" to "Já existe")).expect(200).also { assertEquals("REJECTED", it["status"].stringValue()) }
        // payload inválido: aceitar falha e a sugestão continua pendente
        val s4 = post(suggest, vet, mapOf("catalog" to "foods", "payload" to mapOf("name" to "sem código"), "justification" to "x")).expect(201)
        post("/api/admin/v1/catalog-suggestions/${s4.text("id")}/review", admin, mapOf("decision" to "ACCEPT")).expect(400)
        assertEquals("PENDING", jdbc.sql("SELECT status FROM catalog_suggestion WHERE id = :id").param("id", UUID.fromString(s4.text("id"))).query(String::class.java).single())
    }

    @Test
    fun `pacote de catalogos web e mobile com ETag, 304 e upToDate`() {
        val vet = fx.vet(listOf(fx.company()), emptyList())
        val bundle = get("/api/web/v1/catalogs", vet).expect(200)
        for (section in listOf("species", "breeds", "coatColors", "vaccines", "foods", "referenceRanges", "hardLimits", "alertRules", "bcsScales", "gestationReferences",
            "bodyMeasurementTypes", "weightFormulas", "breedPredispositions", "anamnesisTemplates", "environmentChecklistItems", "clinicalSettings", "dismissReasons",
            "hydrationReferences", "completenessFields")) {
            assertTrue(bundle[section].isArray, "seção ausente: $section")
        }
        assertTrue(bundle["alertRules"].size() >= 106 && bundle["species"].size() >= 9)
        // REV-07: lactationMaxDays é só leitura e vem preenchido na versão 2 (901); apenas a versão ativa vai no pacote
        val gestation = bundle["gestationReferences"]
        assertTrue(gestation.all { it.has("lactationMaxDays") })
        assertTrue(gestation.any { !it["lactationMaxDays"].isNull && it["ruleVersion"].intValue() >= 2 })
        assertTrue(bundle["completenessFields"][0]["speciesId"].isNull)
        assertEquals(false, bundle["upToDate"].booleanValue())
        val etag = bundle.headers["ETag"]!!
        get("/api/web/v1/catalogs", vet, headers = mapOf("If-None-Match" to etag)).expect(304)
        // mobile: versão igual → upToDate; versão antiga → pacote completo
        val current = bundle["version"].asLong()
        val mobile = get("/api/mobile/v1/catalogs?version=$current", vet).expect(200)
        assertEquals(true, mobile["upToDate"].booleanValue()); assertTrue(mobile.body!!.get("species") == null)
        assertTrue(get("/api/mobile/v1/catalogs?version=${current - 1}", vet).expect(200)["species"].isArray)
        // uma escrita muda a versão e invalida o ETag
        newSpecies().expect(201)
        assertTrue(version() > current)
        get("/api/web/v1/catalogs", vet, headers = mapOf("If-None-Match" to etag)).expect(200)
        get("/api/web/v1/catalogs").expect(401)
    }
}
