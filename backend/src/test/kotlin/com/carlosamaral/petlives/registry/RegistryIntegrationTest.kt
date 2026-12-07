package com.carlosamaral.petlives.registry

import com.carlosamaral.petlives.shared.domain.Uuid7
import com.carlosamaral.petlives.support.AbstractIntegrationTest
import com.carlosamaral.petlives.support.Resp
import com.carlosamaral.petlives.support.TestUser
import java.time.LocalDate
import java.util.UUID
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

class RegistryIntegrationTest : AbstractIntegrationTest() {
    private lateinit var company: UUID
    private lateinit var address: UUID
    private lateinit var vet: TestUser

    @BeforeEach
    fun setUp() {
        company = fx.company(); address = fx.address(company)
        vet = fx.vet(listOf(company), listOf(address))
    }

    private fun animalBody(extra: Map<String, Any?> = emptyMap(), species: String = "DOG") =
        mapOf("name" to "Thor", "speciesId" to fx.speciesId(species).toString(), "breedKind" to "UNDEFINED", "sex" to "MALE", "addressId" to address.toString()) + extra

    private fun createAnimal(extra: Map<String, Any?> = emptyMap(), species: String = "DOG"): Resp = post("/api/web/v1/animals", vet, animalBody(extra, species))

    // ------------------------------------------------------------------ tutores

    @Test
    fun `tutor criar, editar com LWW, excluir e anonimizado nao edita`() {
        val created = post("/api/web/v1/tutors", vet, mapOf("companyId" to company.toString(), "name" to "Maria Souza", "phone" to "(48) 99999-1234", "email" to "Maria@Exemplo.com")).expect(201)
        assertEquals("maria@exemplo.com", created.text("email"))
        assertEquals(0, created["animalCount"].asInt())
        val id = created.text("id"); val v1 = created["version"].asLong()
        patch("/api/web/v1/tutors/$id", vet, mapOf("baseVersion" to v1, "phone" to "(48) 3333-0000")).expect(200)
        patch("/api/web/v1/tutors/$id", vet, mapOf("baseVersion" to v1, "email" to null)).expect(200)    // campo diferente: aplica
        patch("/api/web/v1/tutors/$id", vet, mapOf("baseVersion" to v1, "phone" to "(48) 5555-0000")).expectProblem(409, "field-conflict")
        post("/api/web/v1/tutors", vet, mapOf("companyId" to company.toString(), "name" to "X", "phone" to "abc")).expect(400)
        // com animal vinculado não exclui
        fx.animal(address, UUID.fromString(id))
        delete("/api/web/v1/tutors/$id", vet).expectProblem(422, "tutor-has-animals")
        // anonimizado não edita (a anonimização em si é do módulo privacy; aqui basta o estado)
        val other = fx.tutor(company)
        jdbc.sql("UPDATE tutor SET anonymized_at = now() WHERE id = :id").param("id", other).update()
        get("/api/web/v1/tutors/$other", vet).also { assertTrue(it["anonymized"].booleanValue()) }
        patch("/api/web/v1/tutors/$other", vet, mapOf("baseVersion" to 1, "name" to "Novo Nome")).expectProblem(422, "tutor-anonymized")
        val free = fx.tutor(company)
        delete("/api/web/v1/tutors/$free", vet).expect(204)
        get("/api/web/v1/tutors/$free", vet).expect(404)
    }

    @Test
    fun `tutor so e criado em empresa do escopo e a criacao com id do cliente e idempotente`() {
        val foreign = fx.company()
        post("/api/web/v1/tutors", vet, mapOf("companyId" to foreign.toString(), "name" to "Fora de Escopo")).expectProblem(404, "not-found")
        val id = Uuid7.generate().toString()
        val body = mapOf("id" to id, "companyId" to company.toString(), "name" to "Idempotente")
        post("/api/web/v1/tutors", vet, body).expect(201)
        post("/api/web/v1/tutors", vet, body).expect(200)
        post("/api/web/v1/tutors", vet, body + ("name" to "Outro Nome")).expectProblem(409, "id-already-used")
    }

    // ------------------------------------------------------------------ animais

    @Test
    fun `criar animal devolve ficha com idade, completude e alertas zerados`() {
        val tutor = fx.tutor(company)
        val r = createAnimal(mapOf("birthDate" to LocalDate.now().minusMonths(26).toString(), "tutorId" to tutor.toString(), "coatColorId" to fx.coatColorId().toString(),
            "identifiers" to listOf(mapOf("type" to "MICROCHIP", "value" to fx.microchip())))).expect(201)
        assertEquals("ACTIVE", r.text("status"))
        assertEquals(26, r["ageMonths"].asInt())
        assertEquals(0, r["activeAlerts"]["critical"].asInt())
        assertEquals(1, r["identifiers"].size())
        assertEquals(100, r["completeness"]["percent"].asInt())
        assertTrue(r["validated"].booleanValue(), "criado por veterinário já nasce validado")
        val bare = createAnimal().expect(201)
        assertTrue(bare["completeness"]["percent"].asInt() < 100)
        assertTrue(bare["completeness"]["missing"].size() > 0)
    }

    @Test
    fun `raca precisa ser da especie e so vale para DEFINED`() {
        val dogBreed = fx.breedId("DOG").toString()
        createAnimal(mapOf("breedKind" to "DEFINED", "breedId" to dogBreed)).expect(201)
        createAnimal(mapOf("breedKind" to "DEFINED", "breedId" to fx.breedId("CAT").toString())).expectProblem(422, "breed-species-mismatch")
        createAnimal(mapOf("breedKind" to "DEFINED")).expect(400)
        createAnimal(mapOf("breedKind" to "UNDEFINED", "breedId" to dogBreed)).expect(400)
        createAnimal(mapOf("breedKind" to "CROSSBREED", "breedOriginIds" to listOf(dogBreed))).expect(201).also { assertEquals(1, it["breedOrigins"].size()) }
        createAnimal(mapOf("breedKind" to "UNDEFINED", "breedOriginIds" to listOf(dogBreed))).expect(400)
        createAnimal(mapOf("birthDate" to LocalDate.now().plusDays(3).toString())).expect(400)
    }

    @Test
    fun `identificacao 15 digitos e unicidade de microchip`() {
        val chip = fx.microchip()
        createAnimal(mapOf("identifiers" to listOf(mapOf("type" to "MICROCHIP", "value" to "123")))).expect(400)
        createAnimal(mapOf("identifiers" to listOf(mapOf("type" to "MICROCHIP", "value" to chip)))).expect(201)
        val dup = createAnimal(mapOf("identifiers" to listOf(mapOf("type" to "MICROCHIP", "value" to chip)))).expectProblem(409, "identifier-already-used")
        assertEquals("identifiers[0].value", dup["errors"][0]["field"].stringValue())
        // N7 em animal existente
        val animal = createAnimal().expect(201).text("id")
        post("/api/web/v1/animals/$animal/identifiers", vet, mapOf("type" to "MICROCHIP", "value" to chip)).expectProblem(409, "identifier-already-used")
        val tag = post("/api/web/v1/animals/$animal/identifiers", vet, mapOf("type" to "EAR_TAG", "value" to "BR-123")).expect(201)
        assertEquals("ACTIVE", tag.text("status"))
        // N8: marcar como perdida e só ativas mudam
        patch("/api/web/v1/animals/$animal/identifiers/${tag.text("id")}", vet, mapOf("status" to "LOST")).expect(200).also { assertEquals("LOST", it.text("status")) }
        patch("/api/web/v1/animals/$animal/identifiers/${tag.text("id")}", vet, mapOf("status" to "REPLACED")).expect(400)
        // busca por valor de identificador
        val found = get("/api/web/v1/animals?q=$chip", vet).expect(200)
        assertEquals(1, found["items"].size())
    }

    @Test
    fun `genealogia valida sexo, especie, nascimento e ciclos`() {
        val mother = fx.animal(address, sex = "FEMALE", name = "Mãe", birthDate = LocalDate.now().minusYears(6))
        val father = fx.animal(address, sex = "MALE", name = "Pai", birthDate = LocalDate.now().minusYears(7))
        val cat = fx.animal(address, sex = "FEMALE", speciesCode = "CAT", birthDate = LocalDate.now().minusYears(4))
        val born = LocalDate.now().minusYears(1).toString()
        createAnimal(mapOf("motherId" to mother.toString(), "fatherId" to father.toString(), "birthDate" to born)).expect(201)
            .also { assertEquals(mother.toString(), it["mother"]["id"].stringValue()) }
        createAnimal(mapOf("motherId" to father.toString())).expectProblem(422, "genealogy-invalid").also { assertTrue("MOTHER_NOT_FEMALE" in it.errorCodes()) }
        createAnimal(mapOf("fatherId" to mother.toString())).expectProblem(422, "genealogy-invalid").also { assertTrue("FATHER_NOT_MALE" in it.errorCodes()) }
        createAnimal(mapOf("motherId" to cat.toString())).expectProblem(422, "genealogy-invalid").also { assertTrue("SPECIES_MISMATCH" in it.errorCodes()) }
        createAnimal(mapOf("motherId" to mother.toString(), "birthDate" to LocalDate.now().minusYears(10).toString())).expectProblem(422, "genealogy-invalid")
            .also { assertTrue("BIRTH_BEFORE_PARENT" in it.errorCodes()) }
        // mãe externa e cadastrada ao mesmo tempo
        createAnimal(mapOf("motherId" to mother.toString(), "motherExternal" to mapOf("name" to "Externa"))).expect(400)
        val ext = createAnimal(mapOf("motherExternal" to mapOf("name" to "Rainha do Vale", "registry" to "LO-123"))).expect(201)
        assertEquals("LO-123", ext["motherExternal"]["registry"].stringValue())
        // ciclo: tornar o avô filho do neto
        val grandma = fx.animal(address, sex = "FEMALE", birthDate = LocalDate.now().minusYears(12))
        jdbc.sql("UPDATE animal SET mother_id = :g WHERE id = :m").param("g", grandma).param("m", mother).update()
        val v = get("/api/web/v1/animals/$grandma", vet)["version"].asLong()
        patch("/api/web/v1/animals/$grandma", vet, mapOf("baseVersion" to v, "motherId" to mother.toString())).expectProblem(422, "genealogy-invalid")
            .also { assertTrue("SELF_ANCESTOR" in it.errorCodes()) }
        patch("/api/web/v1/animals/$grandma", vet, mapOf("baseVersion" to v, "motherId" to grandma.toString())).expectProblem(422, "genealogy-invalid")
    }

    @Test
    fun `arvore genealogica respeita a profundidade`() {
        val gm = fx.animal(address, sex = "FEMALE", name = "Avó", birthDate = LocalDate.now().minusYears(12))
        val m = fx.animal(address, sex = "FEMALE", name = "Mãe", birthDate = LocalDate.now().minusYears(6))
        val c = fx.animal(address, name = "Filho", birthDate = LocalDate.now().minusYears(1))
        jdbc.sql("UPDATE animal SET mother_id = :p WHERE id = :id").param("p", gm).param("id", m).update()
        jdbc.sql("UPDATE animal SET mother_id = :p, father_external_name = 'Pai Externo' WHERE id = :id").param("p", m).param("id", c).update()
        val full = get("/api/web/v1/animals/$c/genealogy", vet).expect(200)
        assertEquals(3, full["depth"].asInt())
        assertEquals("Avó", full["root"]["mother"]["mother"]["animal"]["name"].stringValue())
        assertEquals("Pai Externo", full["root"]["father"]["external"]["name"].stringValue())
        val shallow = get("/api/web/v1/animals/$c/genealogy?depth=1", vet).expect(200)
        assertTrue(shallow["root"]["mother"]["mother"].isNull)
        get("/api/web/v1/animals/$c/genealogy?depth=4", vet).expect(400)
        assertEquals(c.toString(), get("/api/web/v1/animals/$m/genealogy", vet)["offspring"][0]["id"].stringValue())
    }

    @Test
    fun `edicao LWW, transferencia de endereco e troca de pelagem`() {
        val a = createAnimal().expect(201)
        val id = a.text("id"); val v1 = a["version"].asLong()
        patch("/api/web/v1/animals/$id", vet, mapOf("baseVersion" to v1, "name" to "Thor II")).expect(200)
        patch("/api/web/v1/animals/$id", vet, mapOf("baseVersion" to v1, "hairType" to "curto")).expect(200)
            .also { assertEquals("Thor II", it.text("name")); assertEquals("curto", it["coat"]["hairType"].stringValue()) }
        patch("/api/web/v1/animals/$id", vet, mapOf("baseVersion" to v1, "name" to "Outro")).expectProblem(409, "field-conflict")
        patch("/api/web/v1/animals/$id", vet, mapOf("baseVersion" to v1, "speciesId" to fx.speciesId("CAT").toString())).expect(400)
        // transferência para outro endereço do escopo
        val addr2 = fx.address(company)
        val vet2 = fx.vet(listOf(company), listOf(address, addr2))
        val now = get("/api/web/v1/animals/$id", vet2)["version"].asLong()
        patch("/api/web/v1/animals/$id", vet2, mapOf("baseVersion" to now, "addressId" to addr2.toString())).expect(200).also { assertEquals(addr2.toString(), it["address"]["id"].stringValue()) }
        get("/api/web/v1/animals/$id", vet).expect(404)   // o veterinário do endereço antigo perde o acesso
        // N9 pelagem
        val coat = post("/api/web/v1/animals/$id/coat-changes", vet2, mapOf("coatColorId" to fx.coatColorId().toString(), "coatPattern" to "rajado", "changedAt" to "2025-03-01", "note" to "mudou")).expect(201)
        assertEquals("rajado", coat.text("coatPattern"))
        assertEquals("WEB_PORTAL", coat["authorship"]["sourceDevice"].stringValue())
        get("/api/web/v1/animals/$id", vet2).also { assertEquals("rajado", it["coat"]["pattern"].stringValue()) }
        post("/api/web/v1/animals/$id/coat-changes", vet2, mapOf("changedAt" to "2025-03-01")).expect(400)
        post("/api/web/v1/animals/$id/coat-changes", vet2, mapOf("coatPattern" to "x", "changedAt" to LocalDate.now().plusDays(1).toString())).expect(400)
    }

    @Test
    fun `tutor cria o proprio animal pendente, edita ate a validacao e depois so a equipe edita`() {
        val tutor = fx.tutor(company)
        val tutorUser = fx.tutorUser(tutor, listOf(company), listOf(address))
        val otherTutor = fx.tutor(company)
        // tutorId do corpo é ignorado e forçado ao próprio
        val created = post("/api/web/v1/animals", tutorUser, animalBody(mapOf("tutorId" to otherTutor.toString()))).expect(201)
        assertEquals(tutor.toString(), created["tutor"]["id"].stringValue())
        assertEquals(false, created["validated"].booleanValue())
        val id = created.text("id")
        patch("/api/web/v1/animals/$id", tutorUser, mapOf("baseVersion" to created["version"].asLong(), "name" to "Nome Corrigido")).expect(200)
        patch("/api/web/v1/animals/$id", tutorUser, mapOf("baseVersion" to 1, "status" to "INACTIVE")).expect(400)
        post("/api/web/v1/animals/$id/identifiers", tutorUser, mapOf("type" to "NAME", "value" to "Pingo")).expect(201)
        post("/api/web/v1/animals/$id/validate", tutorUser).expectProblem(403, "forbidden")
        post("/api/web/v1/animals/$id/validate", vet).expect(200)
        post("/api/web/v1/animals/$id/validate", vet).expectProblem(422, "already-validated")
        patch("/api/web/v1/animals/$id", tutorUser, mapOf("baseVersion" to 1, "name" to "Depois")).expectProblem(403, "forbidden")
        delete("/api/web/v1/animals/$id", tutorUser).expectProblem(403, "forbidden")
    }

    @Test
    fun `excluir animal e logico e some das listas`() {
        val id = createAnimal().expect(201).text("id")
        delete("/api/web/v1/animals/$id", vet).expect(204)
        get("/api/web/v1/animals/$id", vet).expect(404)
        assertEquals(1, jdbc.sql("SELECT count(*) FROM animal WHERE id = :id AND deleted_at IS NOT NULL").param("id", UUID.fromString(id)).query(Int::class.java).single())
        // o histórico da exclusão fica no audit_log
        val actions = jdbc.sql("SELECT action FROM audit_log WHERE entity = 'animal' AND entity_id = :id ORDER BY id").param("id", UUID.fromString(id)).query(String::class.java).list()
        assertEquals(listOf("CREATE", "DELETE"), actions)
    }

    @Test
    fun `listagem filtra por status, especie e ordena`() {
        createAnimal(mapOf("name" to "Aaa Filtro")).expect(201)
        val inactive = createAnimal(mapOf("name" to "Bbb Filtro")).expect(201)
        patch("/api/web/v1/animals/${inactive.text("id")}", vet, mapOf("baseVersion" to inactive["version"].asLong(), "status" to "INACTIVE")).expect(200)
        val active = get("/api/web/v1/animals?q=Filtro&addressId=$address", vet).expect(200)
        assertEquals(1, active["items"].size())
        val inact = get("/api/web/v1/animals?q=Filtro&status=INACTIVE&addressId=$address", vet).expect(200)
        assertEquals("Bbb Filtro", inact["items"][0]["name"].stringValue())
        get("/api/web/v1/animals?status=XYZ", vet).expect(400)
        assertEquals(0, get("/api/web/v1/animals?addressId=$address&speciesId=${fx.speciesId("CAT")}&q=Filtro", vet).expect(200)["items"].size())
        assertEquals(0, get("/api/web/v1/animals?addressId=$address&hasActiveAlerts=true", vet).expect(200)["items"].size())
    }

    @Test
    fun `historico de alteracoes de animal lista as acoes sem dado pessoal`() {
        val tutor = fx.tutor(company, name = "Fulana Sigilosa", email = "sigilo@exemplo.com")
        post("/api/web/v1/tutors", vet, mapOf("companyId" to company.toString(), "name" to "Beltrano Reservado", "email" to "reservado@exemplo.com")).expect(201)
        val created = createAnimal().expect(201)
        patch("/api/web/v1/animals/${created.text("id")}", vet, mapOf("baseVersion" to created["version"].asLong(), "name" to "Renomeado")).expect(200)
        val history = get("/api/web/v1/history/animal/${created.text("id")}", vet).expect(200)
        assertEquals(listOf("UPDATE", "CREATE"), history["items"].map { it["action"].stringValue() })
        val tutorHistory = jdbc.sql("SELECT CAST(changes AS text) FROM audit_log WHERE entity = 'tutor' AND action = 'CREATE' ORDER BY id DESC LIMIT 1").query(String::class.java).single()
        assertTrue(!tutorHistory.contains("reservado@exemplo.com") && !tutorHistory.contains("Beltrano"), "PII em claro no audit_log: $tutorHistory")
        assertTrue(tutor != UUID(0, 0))
    }
}
