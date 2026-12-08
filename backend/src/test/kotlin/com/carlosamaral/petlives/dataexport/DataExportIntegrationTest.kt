package com.carlosamaral.petlives.dataexport

import com.carlosamaral.petlives.support.AbstractIntegrationTest
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths
import java.util.UUID
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Value

/** X1 a X3 e o job do RF-B09 (ADR-007): exportação incremental pseudonimizada, sem dado pessoal. */
class DataExportIntegrationTest : AbstractIntegrationTest() {
    @Value("\${petlives.export-dir}") lateinit var exportDir: String

    private fun waitFinished(id: String): String {
        repeat(150) {
            val s = jdbc.sql("SELECT status FROM data_export_run WHERE id = CAST(:id AS uuid)").param("id", id).query(String::class.java).single()
            if (s != "RUNNING") return s
            Thread.sleep(200)
        }
        return "RUNNING"
    }

    private fun filesOf(run: com.carlosamaral.petlives.support.Resp): Map<String, String> =
        run["files"].associate { f -> f["entity"].stringValue() to Files.readString(Paths.get(exportDir).resolve(f["path"].stringValue())) }

    @Test
    fun `execucao manual gera arquivos sem dado pessoal e com ids pseudonimizados`() {
        val admin = fx.admin()
        val c = fx.company("Empresa Reservada ${fx.next()}"); val a = fx.address(c, "Fazenda Reservada ${fx.next()}")
        val tutorName = "Tutor Exportado ${fx.next()}"; val phone = "(48) 95555-${1000 + fx.next() % 9000}"; val email = fx.email("exportado")
        val tutor = fx.tutor(c, tutorName, phone, email)
        val animalName = "Animal Exportado ${fx.next()}"
        val animal = fx.animal(a, tutor, name = animalName, createdBy = admin.id)

        val started = post("/api/admin/v1/data-export-runs", admin).expect(202)
        assertEquals("RUNNING", started["status"].stringValue())
        assertEquals("MANUAL", started["trigger"].stringValue())
        assertEquals(admin.id.toString(), started["triggeredBy"]["id"].stringValue())
        val id = started.text("id")
        assertEquals("SUCCEEDED", waitFinished(id))

        val run = get("/api/admin/v1/data-export-runs/$id", admin).expect(200)
        assertTrue(run["toServerSeq"].asLong() > run["fromServerSeq"].asLong())
        assertTrue(run["rowCounts"]["animal"].asLong() >= 1)
        val files = filesOf(run)
        val everything = files.values.joinToString("\n")
        listOf(tutorName, phone, email, animalName, "Empresa Reservada", "Fazenda Reservada").forEach { assertFalse(everything.contains(it), "vazou: $it") }
        // ids de tutor e de usuário só saem como hash
        assertFalse(everything.contains(tutor.toString()), "id do tutor em claro")
        assertFalse(everything.contains(admin.id.toString()), "id de usuário em claro")
        assertTrue(files.getValue("animal").contains(animal.toString()), "o animal exportado mantém o id próprio")
        run["files"].forEach { assertEquals(64, it["sha256"].stringValue().length) }
        // linhas são JSON válido, uma por linha
        files.getValue("animal").lines().filter { it.isNotBlank() }.forEach { mapper.readTree(it) }
        assertTrue(Files.exists(Paths.get(exportDir).resolve(run["files"][0]["path"].stringValue())))
    }

    @Test
    fun `execucao seguinte e incremental`() {
        val admin = fx.admin()
        val first = post("/api/admin/v1/data-export-runs", admin).expect(202).text("id")
        assertEquals("SUCCEEDED", waitFinished(first))
        val firstRun = get("/api/admin/v1/data-export-runs/$first", admin).expect(200)
        val c = fx.company(); val a = fx.address(c)
        val animal = fx.animal(a)
        val second = post("/api/admin/v1/data-export-runs", admin).expect(202)
        assertEquals(firstRun["toServerSeq"].asLong(), second["fromServerSeq"].asLong())
        assertEquals("SUCCEEDED", waitFinished(second.text("id")))
        val run = get("/api/admin/v1/data-export-runs/${second.text("id")}", admin).expect(200)
        assertTrue(filesOf(run).getValue("animal").contains(animal.toString()))
        assertFalse(filesOf(firstRun).values.any { it.contains(animal.toString()) })
    }

    @Test
    fun `segunda execucao simultanea responde 409 export-already-running`() {
        val admin = fx.admin()
        val fake = UUID.randomUUID()
        jdbc.sql("INSERT INTO data_export_run (id, trigger, triggered_by, status, from_server_seq) VALUES (:id, 'MANUAL', :u, 'RUNNING', 0)").param("id", fake).param("u", admin.id).update()
        try {
            post("/api/admin/v1/data-export-runs", admin).expectProblem(409, "export-already-running")
        } finally {
            jdbc.sql("UPDATE data_export_run SET status = 'FAILED', finished_at = now(), error_message = 'teste' WHERE id = :id").param("id", fake).update()
        }
    }

    @Test
    fun `lista com filtro de status, detalhe 404 e acesso so de administrador`() {
        val admin = fx.admin()
        val id = post("/api/admin/v1/data-export-runs", admin).expect(202).text("id")
        assertEquals("SUCCEEDED", waitFinished(id))
        val list = get("/api/admin/v1/data-export-runs?status=SUCCEEDED", admin).expect(200)
        assertTrue(list["items"].any { it["id"].stringValue() == id })
        assertTrue(list["items"].all { it["status"].stringValue() == "SUCCEEDED" })
        get("/api/admin/v1/data-export-runs?status=NADA", admin).expect(400)
        get("/api/admin/v1/data-export-runs/${UUID.randomUUID()}", admin).expectProblem(404, "not-found")
        val c = fx.company(); val a = fx.address(c)
        val vet = fx.vet(listOf(c), listOf(a))
        get("/api/admin/v1/data-export-runs", vet).expectProblem(403, "forbidden")
        post("/api/admin/v1/data-export-runs", vet).expectProblem(403, "forbidden")
    }
}
