package com.carlosamaral.petlives.reproduction

import com.carlosamaral.petlives.reproduction.application.ExpectedParturitionSource
import com.carlosamaral.petlives.reproduction.application.ReproductiveEventPullSource
import com.carlosamaral.petlives.reproduction.application.ReproductiveEventSyncHandler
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
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import tools.jackson.databind.node.ObjectNode

class ReproductionIntegrationTest : ClinicalModulesTestBase() {
    @Autowired lateinit var syncHandler: ReproductiveEventSyncHandler
    @Autowired lateinit var pullSource: ReproductiveEventPullSource
    @Autowired lateinit var scheduleSource: ExpectedParturitionSource

    private val zone = ZoneId.of("America/Sao_Paulo")
    private val base = "/api/web/v1/reproductive-events"

    private fun today(): LocalDate = LocalDate.now(zone)
    private fun at(daysAgo: Long): String = ZonedDateTime.of(today().minusDays(daysAgo), LocalTime.NOON, zone).toInstant().toString()
    private fun mean(species: String) = jdbc.sql("SELECT g.mean_days FROM gestation_reference g JOIN species s ON s.id = g.species_id WHERE s.code = :c AND g.breed_id IS NULL AND g.active")
        .param("c", species).query(Int::class.java).single()

    private fun female(w: ClinicalWorld, species: String = "DOG") = fx.animal(w.address, w.tutorId, "FEMALE", species)
    private fun male(w: ClinicalWorld, species: String = "DOG") = fx.animal(w.address, w.tutorId, "MALE", species)

    private fun mating(animal: UUID, daysAgo: Long, extra: Map<String, Any?> = emptyMap()) =
        mapOf("animalId" to animal.toString(), "type" to "NATURAL_MATING", "eventAt" to at(daysAgo)) + extra

    private fun birth(animal: UUID, daysAgo: Long, extra: Map<String, Any?> = emptyMap()) =
        mapOf("animalId" to animal.toString(), "type" to "BIRTH", "eventAt" to at(daysAgo)) + extra

    private fun status(animal: UUID, user: TestUser) = get("/api/web/v1/animals/$animal/reproduction", user).expect(200)["status"]

    @Test
    fun `cobertura calcula parto previsto e o estado vira BRED com dia da gestacao`() {
        val w = world()
        val f = female(w)
        val r = post(base, w.vet, mating(f, 10, mapOf("sireExternal" to mapOf("name" to "Rex", "registry" to "CBKC-1")))).expect(201)
        assertEquals(today().minusDays(10).plusDays(mean("DOG").toLong()).toString(), r.text("expectedBirthDate"))
        assertEquals("Rex", r["sireExternal"]["name"].stringValue())
        assertTrue(r["sire"].isNull)
        val st = status(f, w.vet)
        assertEquals("BRED", st["status"].stringValue())
        assertEquals(r.text("id"), st["sinceEventId"].stringValue())
        assertEquals(10, st["gestationDay"].intValue())
        assertEquals(mean("DOG"), st["gestationLengthDays"].intValue())
        assertEquals("EMPTY", status(female(w), w.vet)["status"].stringValue())
        assertEquals("NOT_APPLICABLE", status(male(w), w.vet)["status"].stringValue())
    }

    @Test
    fun `diagnostico positivo recalcula a data e negativo volta para vazia`() {
        val w = world()
        val f = female(w)
        post(base, w.vet, mating(f, 30)).expect(201)
        val pos = post(base, w.vet, mapOf("animalId" to f.toString(), "type" to "PREGNANCY_DIAGNOSIS", "eventAt" to at(5), "diagnosisResult" to "POSITIVE", "diagnosisMethod" to "ULTRASOUND", "gestationalAgeDays" to 28)).expect(201)
        assertEquals(today().minusDays(5).plusDays(mean("DOG") - 28L).toString(), pos.text("expectedBirthDate"))
        assertEquals("PREGNANT", status(f, w.vet)["status"].stringValue())
        // sem idade gestacional herda a data da cobertura
        val f2 = female(w)
        val m2 = post(base, w.vet, mating(f2, 20)).expect(201)
        val pos2 = post(base, w.vet, mapOf("animalId" to f2.toString(), "type" to "PREGNANCY_DIAGNOSIS", "eventAt" to at(3), "diagnosisResult" to "POSITIVE")).expect(201)
        assertEquals(m2.text("expectedBirthDate"), pos2.text("expectedBirthDate"))
        post(base, w.vet, mapOf("animalId" to f2.toString(), "type" to "PREGNANCY_DIAGNOSIS", "eventAt" to at(1), "diagnosisResult" to "NEGATIVE")).expect(201)
        assertEquals("EMPTY", status(f2, w.vet)["status"].stringValue())
        // diagnóstico exige resultado; resultado só vale para diagnóstico
        post(base, w.vet, mapOf("animalId" to f.toString(), "type" to "PREGNANCY_DIAGNOSIS", "eventAt" to at(1))).expect(400)
        post(base, w.vet, mating(f, 1, mapOf("diagnosisResult" to "POSITIVE"))).expect(400)
    }

    @Test
    fun `parto cria as crias na mesma transacao herdando mae, pai, especie, endereco e tutor`() {
        val w = world()
        val mother = female(w)
        val father = male(w)
        val coat = fx.coatColorId("DOG")
        val kid1 = Uuid7.generate().toString()
        val body = birth(
            mother, 2,
            mapOf(
                "id" to Uuid7.generate().toString(), "sireAnimalId" to father.toString(), "birthType" to "EUTOCIC", "offspringTotal" to 3, "offspringAlive" to 2, "offspringStillborn" to 1,
                "offspring" to listOf(
                    mapOf("id" to kid1, "name" to "Filhote A", "sex" to "FEMALE", "coatColorId" to coat.toString()),
                    mapOf("name" to "Filhote B", "sex" to "MALE", "markingsDescription" to "mancha branca"),
                ),
            ),
        )
        val r = post(base, w.vet, body).expect(201)
        assertEquals(2, r["offspring"].size())
        assertEquals(father.toString(), r["sire"]["id"].stringValue())
        val kids = jdbc.sql("SELECT id, mother_id, father_id, species_id, address_id, tutor_id, birth_date, birth_event_id, status, sex FROM animal WHERE birth_event_id = :e ORDER BY name")
            .param("e", UUID.fromString(r.text("id"))).query { rs, _ ->
                mapOf("id" to rs.getString("id"), "mother" to rs.getString("mother_id"), "father" to rs.getString("father_id"), "address" to rs.getString("address_id"),
                    "tutor" to rs.getString("tutor_id"), "birth" to rs.getString("birth_date"), "status" to rs.getString("status"), "sex" to rs.getString("sex"))
            }.list()
        assertEquals(2, kids.size)
        kids.forEach {
            assertEquals(mother.toString(), it["mother"]); assertEquals(father.toString(), it["father"]); assertEquals(w.address.toString(), it["address"])
            assertEquals(w.tutorId.toString(), it["tutor"]); assertEquals(today().minusDays(2).toString(), it["birth"]); assertEquals("ACTIVE", it["status"])
        }
        assertEquals(kid1, kids[0]["id"])
        // o tutor vê a cria na ficha (S-TUTOR) e a ficha da mãe mostra o estado
        get("/api/web/v1/animals/$kid1", w.tutorUser).expect(200)
        // repetir o mesmo id com o mesmo conteúdo devolve 200 e não duplica as crias
        post(base, w.vet, body).expect(200)
        assertEquals(2, jdbc.sql("SELECT count(*) FROM animal WHERE birth_event_id = :e").param("e", UUID.fromString(r.text("id"))).query(Int::class.java).single())
        // cadela: pós-parto de 21 dias na referência ativa (REV-07)
        assertEquals("POSTPARTUM", status(mother, w.vet)["status"].stringValue())
        val m2 = female(w)
        post(base, w.vet, birth(m2, 0).plus("eventAt" to nowMinus(10))).expect(201)
        assertEquals("POSTPARTUM", status(m2, w.vet)["status"].stringValue())
    }

    @Test
    fun `R-10 lactacao respeita pos-parto, crias vivas e o limite de lactacao da referencia`() {
        val w = world()
        fun born(daysAgo: Long, alive: Int, species: String = "DOG"): UUID {
            val a = female(w, species)
            post(base, w.vet, birth(a, daysAgo, mapOf("offspringTotal" to alive, "offspringAlive" to alive, "offspringStillborn" to 0))).expect(201)
            return a
        }
        assertEquals("LACTATING", status(born(30, 2), w.vet)["status"].stringValue())
        // sem nenhuma cria viva (cadela exige crias): não há lactação
        assertEquals("EMPTY", status(born(30, 0), w.vet)["status"].stringValue())
        // além do limite de lactação da cadela (56 dias)
        assertEquals("EMPTY", status(born(60, 3), w.vet)["status"].stringValue())
        // bovino não exige crias vivas e lacta por até 300 dias
        assertEquals("LACTATING", status(born(60, 0, "BOVINE"), w.vet)["status"].stringValue())
    }

    @Test
    fun `parto com pai externo grava o pai externo nas crias`() {
        val w = world()
        val mother = female(w)
        val r = post(
            base, w.vet,
            birth(mother, 1, mapOf("sireExternal" to mapOf("name" to "Thor", "registry" to "R-9"), "offspringTotal" to 1, "offspringAlive" to 1, "offspringStillborn" to 0,
                "offspring" to listOf(mapOf("name" to "Filho", "sex" to "UNKNOWN")))),
        ).expect(201)
        val row = jdbc.sql("SELECT father_id, father_external_name, father_external_registry FROM animal WHERE birth_event_id = :e").param("e", UUID.fromString(r.text("id")))
            .query { rs, _ -> Triple(rs.getString(1), rs.getString(2), rs.getString(3)) }.single()
        assertEquals(Triple(null, "Thor", "R-9"), row)
    }

    @Test
    fun `validacoes de sexo, reprodutor e contagens`() {
        val w = world()
        val f = female(w)
        val m = male(w)
        post(base, w.vet, mating(m, 3)).expectProblem(422, "invalid-sex-for-event")
        post(base, w.vet, mapOf("animalId" to m.toString(), "type" to "HEAT", "eventAt" to at(3))).expectProblem(422, "invalid-sex-for-event")
        post(base, w.vet, mapOf("animalId" to m.toString(), "type" to "WEANING", "eventAt" to at(3))).expect(201)
        post(base, w.vet, mapOf("animalId" to f.toString(), "type" to "HEAT", "eventAt" to at(3))).expect(201)
        // reprodutor: macho da mesma espécie
        post(base, w.vet, mating(f, 3, mapOf("sireAnimalId" to female(w).toString()))).expectProblem(422, "invalid-links")
        post(base, w.vet, mating(f, 3, mapOf("sireAnimalId" to male(w, "CAT").toString()))).expectProblem(422, "invalid-links")
        post(base, w.vet, mating(f, 3, mapOf("sireAnimalId" to m.toString(), "sireExternal" to mapOf("name" to "X")))).expect(400)
        post(base, w.vet, mating(f, 3, mapOf("sireAnimalId" to m.toString()))).expect(201)
        // contagens
        post(base, w.vet, birth(f, 1, mapOf("offspringTotal" to 3, "offspringAlive" to 1, "offspringStillborn" to 1))).expect(400)
        post(base, w.vet, birth(f, 1, mapOf("offspringAlive" to 1, "offspring" to listOf(mapOf("name" to "A", "sex" to "MALE"), mapOf("name" to "B", "sex" to "MALE"))))).expect(400)
        post(base, w.vet, mating(f, 1, mapOf("offspring" to listOf(mapOf("name" to "A", "sex" to "MALE"))))).expect(400)
        post(base, w.vet, birth(f, 1, mapOf("offspringAlive" to 1, "offspring" to listOf(mapOf("name" to "A", "sex" to "MALE", "coatColorId" to fx.coatColorId("CAT").toString()))))).expectProblem(422, "invalid-links")
        post(base, w.vet, mating(f, 0).plus("eventAt" to nowPlus(90))).expectProblem(422, "event-in-future")
        post(base, w.vet, mapOf("animalId" to f.toString(), "type" to "XXX", "eventAt" to at(1))).expect(400)
    }

    @Test
    fun `perfis e escopo`() {
        val w = world()
        val f = female(w)
        post(base, w.admin, mating(f, 3)).expectProblem(403, "admin-cannot-record-clinical")
        post(base, w.observer, mating(f, 3)).expectProblem(403, "forbidden")
        post(base, w.tutorUser, mating(f, 3)).expectProblem(403, "forbidden")
        post(base, otherVet(), mating(f, 3)).expectProblem(404, "not-found")
        val id = post(base, w.vet, mating(f, 3)).expect(201).text("id")
        assertEquals(listOf(id), get("/api/web/v1/animals/$f/reproduction", w.observer).expect(200).body!!.ids("events"))
        assertEquals(listOf(id), get("/api/web/v1/animals/$f/reproduction", w.tutorUser).expect(200).body!!.ids("events"))
        get("/api/web/v1/animals/$f/reproduction", otherVet()).expectProblem(404, "not-found")
        get("$base/expected-births", w.tutorUser).expectProblem(403, "forbidden")
        assertEquals(0, get("$base/expected-births?addressId=${w.address}", otherVet()).expect(200)["items"].size())
    }

    @Test
    fun `ficha do animal traz o estado reprodutivo da femea e nulo para macho`() {
        val w = world()
        val f = female(w)
        post(base, w.vet, mating(f, 4)).expect(201)
        val detail = get("/api/web/v1/animals/$f", w.vet).expect(200)
        assertEquals("BRED", detail["reproductiveStatus"]["status"].stringValue())
        assertEquals(4, detail["reproductiveStatus"]["gestationDay"].intValue())
        assertTrue(get("/api/web/v1/animals/${male(w)}", w.vet).expect(200)["reproductiveStatus"].isNull)
        assertEquals("EMPTY", get("/api/web/v1/animals/${female(w)}", w.observer).expect(200)["reproductiveStatus"]["status"].stringValue())
    }

    @Test
    fun `id repetido com outro conteudo devolve 409`() {
        val w = world()
        val f = female(w)
        val b = mating(f, 3, mapOf("id" to Uuid7.generate().toString()))
        post(base, w.vet, b).expect(201)
        post(base, w.vet, b).expect(200)
        post(base, w.vet, b + ("note" to "outra")).expectProblem(409, "id-already-used")
    }

    @Test
    fun `correcao por admin gera nova versao, vigente na listagem, sem crias e divergente na segunda`() {
        val w = world()
        val f = female(w)
        val id = post(base, w.vet, mating(f, 12)).expect(201).text("id")
        val fixed = post("$base/$id/corrections", w.admin, mating(f, 11, mapOf("correctionReason" to "Data errada"))).expect(201)
        assertEquals(id, fixed.text("previousVersionId"))
        assertEquals("ADMIN", fixed["authorship"]["author"]["profile"].stringValue())
        assertEquals(today().minusDays(11).plusDays(mean("DOG").toLong()).toString(), fixed.text("expectedBirthDate"))
        assertEquals(listOf(fixed.text("id")), get("/api/web/v1/animals/$f/reproduction", w.vet).expect(200).body!!.ids("events"))
        assertEquals(fixed.text("id"), status(f, w.vet)["sinceEventId"].stringValue())
        post("$base/$id/corrections", w.vet, mating(f, 11)).expect(400)
        post("$base/${fixed.text("id")}/corrections", w.vet, mating(f, 11, mapOf("correctionReason" to "com crias", "offspring" to listOf(mapOf("name" to "A", "sex" to "MALE"))))).expect(400)
        post("$base/${fixed.text("id")}/corrections", w.observer, mating(f, 11, mapOf("correctionReason" to "xxxxxx"))).expectProblem(403, "forbidden")
        post("$base/$id/corrections", otherVet(), mating(f, 11, mapOf("correctionReason" to "tentativa"))).expectProblem(404, "not-found")
        // segunda correção da mesma versão original
        val second = post("$base/$id/corrections", w.vet, mating(f, 9, mapOf("correctionReason" to "segunda"))).expect(201).text("id")
        val flags = jdbc.sql("SELECT id, divergent_correction FROM reproductive_event WHERE id IN (:a, :b)")
            .param("a", UUID.fromString(fixed.text("id"))).param("b", UUID.fromString(second)).query { rs, _ -> rs.getString("id") to rs.getBoolean("divergent_correction") }.list().toMap()
        assertEquals(mapOf(fixed.text("id") to true, second to true), flags)
    }

    @Test
    fun `corrigir versao preterida e 422`() {
        val w = world()
        val f = female(w)
        val id = post(base, w.vet, mating(f, 3)).expect(201).text("id")
        val c1 = post("$base/$id/corrections", w.vet, mating(f, 3, mapOf("correctionReason" to "primeira"))).expect(201).text("id")
        val c2 = post("$base/$id/corrections", w.admin, mating(f, 4, mapOf("correctionReason" to "segunda"))).expect(201).text("id")
        chooseVersion(w.admin, "reproductive_event", UUID.fromString(id), UUID.fromString(c1)).expect(200)
        assertTrue(jdbc.sql("SELECT rejected_by_conflict_id IS NOT NULL FROM reproductive_event WHERE id = :i").param("i", UUID.fromString(c2)).query(Boolean::class.java).single())
        post("$base/$c2/corrections", w.vet, mating(f, 3, mapOf("correctionReason" to "tentativa"))).expectProblem(422, "version-rejected")
    }

    @Test
    fun `evento e imutavel no banco`() {
        val w = world()
        val id = UUID.fromString(post(base, w.vet, mating(female(w), 3)).expect(201).text("id"))
        assertTrue(runCatching { jdbc.sql("UPDATE reproductive_event SET note = 'x' WHERE id = :id").param("id", id).update() }.isFailure)
        assertTrue(runCatching { jdbc.sql("DELETE FROM reproductive_event WHERE id = :id").param("id", id).update() }.isFailure)
    }

    @Test
    fun `partos previstos listam vencidos e a vencer, sem os resolvidos`() {
        val w = world()
        val soon = female(w); val overdue = female(w); val far = female(w); val born = female(w); val aborted = female(w)
        post(base, w.vet, mating(soon, 10)).expect(201) // +53 dias
        post(base, w.vet, mating(overdue, 100)).expect(201) // atrasado
        post(base, w.vet, mating(far, 1)).expect(201) // +62: fora dos 60 dias
        post(base, w.vet, mating(born, 30)).expect(201)
        post(base, w.vet, birth(born, 1)).expect(201)
        post(base, w.vet, mating(aborted, 30)).expect(201)
        post(base, w.vet, mapOf("animalId" to aborted.toString(), "type" to "ABORTION", "eventAt" to at(1))).expect(201)
        val items = get("$base/expected-births?addressId=${w.address}", w.vet).expect(200)["items"]
        val byAnimal = items.associateBy { it["animal"]["id"].stringValue() }
        assertEquals(setOf(soon.toString(), overdue.toString()), byAnimal.keys)
        assertEquals(10, byAnimal.getValue(soon.toString())["gestationDay"].intValue())
        assertEquals("BRED", byAnimal.getValue(soon.toString())["status"].stringValue())
        assertEquals(100, byAnimal.getValue(overdue.toString())["gestationDay"].intValue())
        assertEquals(overdue.toString(), items[0]["animal"]["id"].stringValue(), "ordenado por data prevista")
        val wide = get("$base/expected-births?addressId=${w.address}&horizonDays=90", w.observer).expect(200)["items"].map { it["animal"]["id"].stringValue() }
        assertTrue(far.toString() in wide)
        assertEquals(0, get("$base/expected-births?addressId=${w.address}&speciesId=${fx.speciesId("CAT")}", w.vet).expect(200)["items"].size())
        get("$base/expected-births?horizonDays=-1", w.vet).expect(400)
    }

    @Test
    fun `candidatos de agenda trazem a origem, valores da gestacao e marcam o atendido`() {
        val w = world()
        val f = female(w)
        val m = post(base, w.vet, mating(f, 10)).expect(201).text("id")
        val horizon = today().plusDays(120)
        val open = scheduleSource.candidates(Instant.now(), horizon).first { it.subjectId.toString() == m }
        assertEquals(ScheduleEvent.EXPECTED_PARTURITION, open.event)
        assertFalse(open.satisfied)
        assertEquals(f, open.animalId)
        assertEquals(w.address, open.addressId)
        assertEquals(today().minusDays(10).plusDays(mean("DOG").toLong()), open.dueDate)
        assertEquals(7, open.sourceValues["gestation.alertDaysBefore"]!!.toInt())
        assertEquals(5, open.sourceValues["gestation.overdueAfterDays"]!!.toInt())
        post(base, w.vet, birth(f, 1)).expect(201)
        assertTrue(scheduleSource.candidates(Instant.now(), horizon).first { it.subjectId.toString() == m }.satisfied)
    }

    @Test
    fun `sync cria com crias, duplica, rejeita conteudo diferente e delete, e o pull respeita escopo`() {
        val w = world()
        val f = female(w)
        val id = Uuid7.generate()
        val payload = mapper.valueToTree<ObjectNode>(
            mapOf("animalId" to f.toString(), "type" to "BIRTH", "offspringTotal" to 1, "offspringAlive" to 1, "offspringStillborn" to 0,
                "offspring" to listOf(mapOf("name" to "Sync", "sex" to "FEMALE"))),
        )
        val eventAt = Instant.now().minusSeconds(3600).truncatedTo(ChronoUnit.SECONDS)
        fun cmd(op: SyncOp = SyncOp.UPSERT, p: ObjectNode = payload) = SyncOperationCommand(syncOperationId(w.vet.id, "reproductive_event", id), "reproductive_event", op, id, null, null, p, eventAt, Instant.now(), true, "dev-1")
        assertEquals(SyncStatus.APPLIED, asUser(w.vet) { syncHandler.apply(cmd()) }.status)
        assertEquals(1, jdbc.sql("SELECT count(*) FROM animal WHERE birth_event_id = :e").param("e", id).query(Int::class.java).single())
        assertEquals(SyncStatus.DUPLICATE, asUser(w.vet) { syncHandler.apply(cmd()) }.status)
        assertEquals(1, jdbc.sql("SELECT count(*) FROM animal WHERE birth_event_id = :e").param("e", id).query(Int::class.java).single())
        val ex = runCatching { asUser(w.vet) { syncHandler.apply(cmd(p = payload.deepCopy().put("note", "outra"))) } }.exceptionOrNull() as ProblemException
        assertEquals("immutable-record", ex.type.slug)
        val del = runCatching { asUser(w.vet) { syncHandler.apply(cmd(SyncOp.DELETE)) } }.exceptionOrNull() as ProblemException
        assertEquals("immutable-record", del.type.slug)
        fun pulled(user: TestUser) = asUser(user) { pullSource.changesSince(0, 100000) }.map { it.id }
        assertTrue(id in pulled(w.vet))
        assertTrue(id in pulled(w.observer))
        assertTrue(id in pulled(w.tutorUser))
        assertFalse(id in pulled(otherVet()))
    }
}
