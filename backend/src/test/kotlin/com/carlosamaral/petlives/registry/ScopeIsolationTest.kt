package com.carlosamaral.petlives.registry

import com.carlosamaral.petlives.support.AbstractIntegrationTest
import java.util.UUID
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** Regra de ouro 1 (escopo = empresa ∩ endereço) e regra de ouro 2 (observador sem dado pessoal de tutor). */
class ScopeIsolationTest : AbstractIntegrationTest() {

    private class World(
        val companyA: UUID, val companyB: UUID, val a1: UUID, val a2: UUID, val b1: UUID,
        val tutorA: UUID, val animalA1: UUID, val animalA2: UUID, val animalB1: UUID,
    )

    private fun world(): World {
        val ca = fx.company(); val cb = fx.company()
        val a1 = fx.address(ca); val a2 = fx.address(ca); val b1 = fx.address(cb)
        val tutor = fx.tutor(ca)
        return World(ca, cb, a1, a2, b1, tutor, fx.animal(a1, tutor), fx.animal(a2, tutor), fx.animal(b1))
    }

    private fun ids(r: com.carlosamaral.petlives.support.Resp) = r["items"].map { it["id"].stringValue() }

    @Test
    fun `veterinario so enxerga animais da empresa e do endereco vinculados`() {
        val w = world()
        val vet = fx.vet(listOf(w.companyA), listOf(w.a1))
        get("/api/web/v1/animals/${w.animalA1}", vet).expect(200)
        get("/api/web/v1/animals/${w.animalA2}", vet).expectProblem(404, "not-found")   // mesma empresa, endereço sem vínculo
        get("/api/web/v1/animals/${w.animalB1}", vet).expectProblem(404, "not-found")   // outra empresa
        val list = ids(get("/api/web/v1/animals", vet).expect(200))
        assertTrue(w.animalA1.toString() in list)
        assertFalse(w.animalA2.toString() in list || w.animalB1.toString() in list)
        // filtro explícito por endereço fora do escopo não vaza: lista vazia
        assertEquals(0, get("/api/web/v1/animals?addressId=${w.b1}", vet).expect(200)["items"].size())
    }

    @Test
    fun `escopo e a interseccao empresa e endereco (endereco de empresa nao vinculada nao conta)`() {
        val w = world()
        // vínculo de empresa A + vínculo de endereço B1 gravado direto (estado inconsistente): B1 não pode valer
        val vet = fx.user(com.carlosamaral.petlives.shared.domain.Profile.VET, listOf(w.companyA), listOf(w.a1, w.b1))
        get("/api/web/v1/animals/${w.animalB1}", vet).expectProblem(404, "not-found")
        get("/api/web/v1/animals/${w.animalA1}", vet).expect(200)
    }

    @Test
    fun `administrador e global`() {
        val w = world()
        val admin = fx.admin()
        get("/api/web/v1/animals/${w.animalA2}", admin).expect(200)
        get("/api/web/v1/animals/${w.animalB1}", admin).expect(200)
    }

    @Test
    fun `usuario sem enderecos vinculados nao enxerga nada`() {
        val w = world()
        val vet = fx.user(com.carlosamaral.petlives.shared.domain.Profile.VET, listOf(w.companyA), emptyList())
        assertEquals(0, get("/api/web/v1/animals", vet).expect(200)["items"].size())
        get("/api/web/v1/animals/${w.animalA1}", vet).expect(404)
    }

    @Test
    fun `escritas fora do escopo respondem 404`() {
        val w = world()
        val vet = fx.vet(listOf(w.companyA), listOf(w.a1))
        val body = mapOf("name" to "Rex", "speciesId" to fx.speciesId().toString(), "breedKind" to "UNDEFINED", "sex" to "MALE")
        post("/api/web/v1/animals", vet, body + ("addressId" to w.a2.toString())).expectProblem(404, "not-found")
        post("/api/web/v1/animals", vet, body + ("addressId" to w.b1.toString())).expectProblem(404, "not-found")
        patch("/api/web/v1/animals/${w.animalA2}", vet, mapOf("baseVersion" to 1, "name" to "X")).expectProblem(404, "not-found")
        delete("/api/web/v1/animals/${w.animalB1}", vet).expectProblem(404, "not-found")
        // transferir para endereço fora do escopo
        patch("/api/web/v1/animals/${w.animalA1}", vet, mapOf("baseVersion" to 1, "addressId" to w.a2.toString())).expectProblem(404, "not-found")
        post("/api/web/v1/animals/${w.animalB1}/identifiers", vet, mapOf("type" to "EAR_TAG", "value" to "123")).expectProblem(404, "not-found")
    }

    @Test
    fun `tutor ve so os proprios animais`() {
        val w = world()
        val otherTutor = fx.tutor(w.companyA)
        val foreignAnimal = fx.animal(w.a1, otherTutor)
        val tutorUser = fx.tutorUser(w.tutorA, listOf(w.companyA), listOf(w.a1))
        get("/api/web/v1/animals/${w.animalA1}", tutorUser).expect(200)
        get("/api/web/v1/animals/$foreignAnimal", tutorUser).expectProblem(404, "not-found")
        get("/api/web/v1/animals/${w.animalA2}", tutorUser).expectProblem(404, "not-found")   // dele, mas em endereço sem vínculo
        assertEquals(listOf(w.animalA1.toString()), ids(get("/api/web/v1/animals", tutorUser).expect(200)))
        // rotas de tutor e histórico não são do perfil TUTOR
        get("/api/web/v1/tutors", tutorUser).expectProblem(403, "forbidden")
        get("/api/web/v1/history/animal/${w.animalA1}", tutorUser).expectProblem(403, "forbidden")
        post("/api/web/v1/animals/${w.animalA1}/coat-changes", tutorUser, mapOf("changedAt" to "2025-01-01", "coatPattern" to "x")).expectProblem(403, "forbidden")
    }

    @Test
    fun `observador nunca recebe dado pessoal do tutor`() {
        val w = world()
        val obs = fx.observer(listOf(w.companyA), listOf(w.a1))
        val detail = get("/api/web/v1/animals/${w.animalA1}", obs).expect(200)
        assertTrue(detail["tutor"].isNull)
        assertEquals(true, detail["tutorRedacted"].booleanValue())
        val tutorRow = jdbc.sql("SELECT name, email FROM tutor WHERE id = :id").param("id", w.tutorA).query { rs, _ -> rs.getString("name") to rs.getString("email") }.single()
        val raw = detail.toString()
        assertFalse(raw.contains(tutorRow.first) || raw.contains(tutorRow.second!!), "dado pessoal do tutor vazou na ficha")
        val list = get("/api/web/v1/animals", obs).expect(200)
        assertFalse(list.body.toString().contains(tutorRow.first))
        assertTrue(list["items"][0]["tutorRedacted"].booleanValue())
        // busca por nome do tutor não vale para observador (não revela o vínculo)
        assertEquals(0, get("/api/web/v1/animals?q=${tutorRow.first.replace(" ", "+")}", obs).expect(200)["items"].size())
        get("/api/web/v1/animals?tutorId=${w.tutorA}", obs).expect(400)
        get("/api/web/v1/tutors", obs).expectProblem(403, "forbidden")
        get("/api/web/v1/tutors/${w.tutorA}", obs).expectProblem(403, "forbidden")
        get("/api/web/v1/history/animal/${w.animalA1}", obs).expectProblem(403, "forbidden")
        post("/api/web/v1/animals", obs, mapOf("name" to "x")).expectProblem(403, "forbidden")
    }

    @Test
    fun `veterinario ve o tutor, e o autor TUTOR some para o observador`() {
        val w = world()
        val vet = fx.vet(listOf(w.companyA), listOf(w.a1))
        val tutorUser = fx.tutorUser(w.tutorA, listOf(w.companyA), listOf(w.a1))
        val detail = get("/api/web/v1/animals/${w.animalA1}", vet).expect(200)
        assertEquals(w.tutorA.toString(), detail["tutor"]["id"].stringValue())
        assertFalse(detail["tutorRedacted"].booleanValue())
        // o tutor valida? não: cadastro do tutor fica pendente e a autoria dele é anonimizada para o observador
        val created = post("/api/web/v1/animals", tutorUser, mapOf("name" to "Pingo", "speciesId" to fx.speciesId().toString(), "breedKind" to "UNDEFINED", "sex" to "MALE", "addressId" to w.a1.toString())).expect(201)
        assertFalse(created["validated"].booleanValue())
        val obs = fx.observer(listOf(w.companyA), listOf(w.a1))
        val v = post("/api/web/v1/animals/${created.text("id")}/validate", vet).expect(200)
        assertTrue(v["validated"].booleanValue())
        val seenByObserver = get("/api/web/v1/animals/${created.text("id")}", obs).expect(200)
        assertEquals(vet.id.toString(), seenByObserver["validatedBy"]["id"].stringValue())
    }

    @Test
    fun `tutor de outra empresa ou de enderecos fora do escopo nao e visivel (S-TUTORREC)`() {
        val w = world()
        val vetA1 = fx.vet(listOf(w.companyA), listOf(w.a1))
        val vetB = fx.vet(listOf(w.companyB), listOf(w.b1))
        val tutorOnlyA2 = fx.tutor(w.companyA); fx.animal(w.a2, tutorOnlyA2)
        val tutorNoAnimals = fx.tutor(w.companyA)
        // tutor com animal ativo em A1: visível ao vet de A1
        get("/api/web/v1/tutors/${w.tutorA}", vetA1).expect(200)
        // tutor só com animal em A2: invisível para o vet de A1
        get("/api/web/v1/tutors/$tutorOnlyA2", vetA1).expectProblem(404, "not-found")
        // tutor sem animais: visível para a empresa vinculada, invisível para outra
        get("/api/web/v1/tutors/$tutorNoAnimals", vetA1).expect(200)
        get("/api/web/v1/tutors/$tutorNoAnimals", vetB).expectProblem(404, "not-found")
        get("/api/web/v1/tutors/${w.tutorA}", vetB).expectProblem(404, "not-found")
        val listed = ids(get("/api/web/v1/tutors?limit=100", vetA1).expect(200))
        assertTrue(w.tutorA.toString() in listed && tutorNoAnimals.toString() in listed && tutorOnlyA2.toString() !in listed)
    }

    @Test
    fun `ascendente fora do escopo aparece so com nome e especie na genealogia`() {
        val w = world()
        val vet = fx.vet(listOf(w.companyA), listOf(w.a1))
        val mother = fx.animal(w.a2, sex = "FEMALE", name = "Mãe Distante", birthDate = java.time.LocalDate.now().minusYears(8))
        val child = jdbc.let {
            val id = fx.animal(w.a1, name = "Filha", birthDate = java.time.LocalDate.now().minusYears(1))
            it.sql("UPDATE animal SET mother_id = :m WHERE id = :id").param("m", mother).param("id", id).update()
            id
        }
        val tree = get("/api/web/v1/animals/$child/genealogy", vet).expect(200)
        val node = tree["root"]["mother"]
        assertEquals(false, node["inScope"].booleanValue())
        assertEquals("Mãe Distante", node["animal"]["name"].stringValue())
        assertTrue(node["animal"]["sex"].isNull && node["animal"]["birthDate"].isNull)
        assertTrue(node["mother"].isNull && node["father"].isNull)
        // o veterinário do endereço da mãe a vê completa
        val vet2 = fx.vet(listOf(w.companyA), listOf(w.a2))
        assertTrue(vet2.let { get("/api/web/v1/animals/$mother/genealogy", it).expect(200) }["root"]["inScope"].booleanValue())
        // e a filha não aparece como descendente no escopo do vet2 (só filhos visíveis)
        assertEquals(0, get("/api/web/v1/animals/$mother/genealogy", vet2).expect(200)["offspring"].size())
    }

    @Test
    fun `historico de alteracoes respeita o escopo do registro`() {
        val w = world()
        val vet = fx.vet(listOf(w.companyA), listOf(w.a1))
        get("/api/web/v1/history/animal/${w.animalA1}", vet).expect(200)
        get("/api/web/v1/history/animal/${w.animalB1}", vet).expectProblem(404, "not-found")
        get("/api/web/v1/history/address/${w.b1}", vet).expectProblem(404, "not-found")
        get("/api/web/v1/history/company/${w.companyB}", vet).expectProblem(404, "not-found")
        get("/api/web/v1/history/company/${w.companyA}", vet).expect(200)
        get("/api/web/v1/history/desconhecida/${w.companyA}", vet).expect(404)
    }
}
