package com.carlosamaral.petlives.alerts

import com.carlosamaral.petlives.alerts.application.AlertScheduleService
import com.carlosamaral.petlives.shared.domain.Uuid7
import com.carlosamaral.petlives.shared.integration.AlertEvaluationPort
import com.carlosamaral.petlives.shared.integration.ClinicalRecordSaved
import com.carlosamaral.petlives.shared.integration.ScheduleCandidate
import com.carlosamaral.petlives.shared.integration.ScheduleEvent
import com.carlosamaral.petlives.support.AbstractIntegrationTest
import java.math.BigDecimal
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.UUID
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired

/** Job de agenda (candidatos falsos), eventos de ambiente e `ScheduleSubjectChanged` pela porta de alertas. */
class ScheduleAndPortsIntegrationTest : AbstractIntegrationTest() {


    @Autowired lateinit var schedule: AlertScheduleService
    @Autowired lateinit var port: AlertEvaluationPort
    @Autowired lateinit var vaccines: FakeVaccineSource
    @Autowired lateinit var feeding: FakeFeedingSource

    @AfterEach
    fun clean() {
        vaccines.items.clear()
        feeding.items.clear()
    }

    private val zone = ZoneId.of("America/Sao_Paulo")
    private fun today(): LocalDate = LocalDate.now(zone)

    private class Scene(val address: UUID, val animal: UUID)

    private fun companyOf(address: UUID): UUID = jdbc.sql("SELECT company_id FROM address WHERE id = :a").param("a", address).query(UUID::class.java).single()

    private fun scene(): Scene {
        val company = fx.company()
        val address = fx.address(company)
        return Scene(address, fx.animal(address, null))
    }

    private fun vaccine(s: Scene, subject: UUID = Uuid7.generate(), due: LocalDate, satisfied: Boolean = false) = ScheduleCandidate(
        event = ScheduleEvent.VACCINE_NEXT_DOSE_DUE, subjectId = subject, animalId = s.animal, addressId = s.address, dueDate = due, scheduledAt = null,
        satisfied = satisfied, sourceValues = mapOf("species.vaccineAlertLeadDays" to 15),
        context = mapOf("vaccineName" to "V10", "doseLabel" to "Reforço anual"), vaccinationId = null,
    )

    private fun alertsOf(subject: UUID) =
        jdbc.sql("SELECT rule_code, state, severity, dedup_key, resolved_by, resolution_note, summary FROM alert WHERE dedup_key LIKE :p ORDER BY rule_code")
            .param("p", "S:%:$subject%").query { rs, _ ->
                mapOf("rule" to rs.getString("rule_code"), "state" to rs.getString("state"), "severity" to rs.getString("severity"), "key" to rs.getString("dedup_key"),
                    "by" to rs.getString("resolved_by"), "note" to rs.getString("resolution_note"), "summary" to rs.getString("summary"))
            }.list()

    @Test
    fun `vacina dentro da antecedencia gera aviso, rodar de novo nao duplica`() {
        val s = scene()
        val subject = Uuid7.generate()
        vaccines.items += vaccine(s, subject, today().plusDays(10))
        val first = schedule.runScheduleEvaluation(Instant.now())
        assertEquals(1, first.created.size)
        val rows = alertsOf(subject)
        assertEquals(1, rows.size)
        assertEquals("VAC-AGENDA-01", rows[0]["rule"])
        assertEquals("INFO", rows[0]["severity"])
        assertEquals("OPEN", rows[0]["state"])
        assertEquals("S:VAC-AGENDA-01:$subject", rows[0]["key"])
        assertTrue((rows[0]["summary"] as String).isNotBlank())
        assertEquals(0, schedule.runScheduleEvaluation(Instant.now()).created.size)
        assertEquals(1, alertsOf(subject).size)
        // vacina fora da antecedência: nenhum alerta
        val far = Uuid7.generate()
        vaccines.items += vaccine(s, far, today().plusDays(40))
        schedule.runScheduleEvaluation(Instant.now())
        assertEquals(0, alertsOf(far).size)
    }

    @Test
    fun `vacina vencida gera alerta de atraso e aparece na central`() {
        val s = scene()
        val subject = Uuid7.generate()
        vaccines.items += vaccine(s, subject, today().minusDays(5))
        schedule.runScheduleEvaluation(Instant.now())
        val rules = alertsOf(subject).map { it["rule"] }
        assertTrue("VAC-AGENDA-02" in rules, "regras: $rules")
        assertTrue("VAC-AGENDA-03" !in rules)
        // 40 dias depois do prazo, a regra de atraso grave também dispara
        val old = Uuid7.generate()
        vaccines.items += vaccine(s, old, today().minusDays(40))
        schedule.runScheduleEvaluation(Instant.now())
        // REV-11: a regra grave substitui a de atraso; o motor nem cria o alerta substituído
        assertEquals(listOf("VAC-AGENDA-03"), alertsOf(old).map { it["rule"] })
        val vet = fx.vet(listOf(companyOf(s.address)), listOf(s.address))
        val page = get("/api/web/v1/alerts?animalId=${s.animal}&ruleCode=VAC-AGENDA-02", vet).expect(200)
        assertEquals(1, page["items"].size())
        assertEquals("SCHEDULE", page["items"][0]["type"].stringValue())
        assertEquals(s.animal.toString(), page["items"][0]["animal"]["id"].stringValue())
    }

    @Test
    fun `REV-11 alerta mais grave resolve o anterior com a nota Substituido por e nao oscila`() {
        val s = scene()
        val subject = Uuid7.generate()
        vaccines.items += vaccine(s, subject, today().plusDays(5))
        schedule.runScheduleEvaluation(Instant.now())
        assertEquals(listOf("VAC-AGENDA-01"), alertsOf(subject).map { it["rule"] })
        // venceu: VAC-AGENDA-02 substitui a antecipada
        vaccines.items.clear()
        vaccines.items += vaccine(s, subject, today().minusDays(3))
        schedule.runScheduleEvaluation(Instant.now())
        val rows = alertsOf(subject).associateBy { it["rule"] }
        assertEquals("RESOLVED", rows.getValue("VAC-AGENDA-01")["state"])
        assertEquals("Substituído por VAC-AGENDA-02", rows.getValue("VAC-AGENDA-01")["note"])
        assertEquals(null, rows.getValue("VAC-AGENDA-01")["by"])
        assertEquals("OPEN", rows.getValue("VAC-AGENDA-02")["state"])
        // nova rodada: nada é criado nem resolvido de novo
        val again = schedule.runScheduleEvaluation(Instant.now())
        assertEquals(0, again.created.size)
        assertEquals(0, again.resolved.size)
    }

    @Test
    fun `candidato atendido resolve o alerta aberto com a nota Prazo atendido`() {
        val s = scene()
        val subject = Uuid7.generate()
        vaccines.items += vaccine(s, subject, today().plusDays(5))
        schedule.runScheduleEvaluation(Instant.now())
        assertEquals("OPEN", alertsOf(subject).single()["state"])
        vaccines.items.clear()
        vaccines.items += vaccine(s, subject, today().plusDays(5), satisfied = true)
        val r = schedule.runScheduleEvaluation(Instant.now())
        assertEquals(1, r.resolved.size)
        val row = alertsOf(subject).single()
        assertEquals("RESOLVED", row["state"])
        assertEquals("Prazo atendido", row["note"])
        assertEquals(null, row["by"])
        assertEquals(1, jdbc.sql("SELECT count(*) FROM audit_log WHERE entity = 'alert' AND entity_id = :id AND action = 'STATE_CHANGE' AND source_device = 'SYSTEM'")
            .param("id", r.resolved[0]).query(Long::class.java).single().toInt())
    }

    @Test
    fun `alerta descartado por pessoa nao e recriado pelo job`() {
        val s = scene()
        val subject = Uuid7.generate()
        vaccines.items += vaccine(s, subject, today().plusDays(5))
        schedule.runScheduleEvaluation(Instant.now())
        val alertId = jdbc.sql("SELECT id FROM alert WHERE dedup_key = :k").param("k", "S:VAC-AGENDA-01:$subject").query(UUID::class.java).single()
        val vet = fx.vet(listOf(companyOf(s.address)), listOf(s.address))
        post("/api/web/v1/alerts/$alertId/dismiss", vet, mapOf("reasonCode" to "DR-11")).expect(200)
        assertEquals(0, schedule.runScheduleEvaluation(Instant.now()).created.size)
        assertEquals("DISMISSED", alertsOf(subject).single()["state"])
    }

    @Test
    fun `ocorrencia do plano alimentar usa o horario previsto na chave e dispara depois de 4 horas`() {
        val s = scene()
        val subject = Uuid7.generate()
        val scheduledAt = Instant.now().minusSeconds(5 * 3600).let { Instant.ofEpochSecond(it.epochSecond) }
        feeding.items += ScheduleCandidate(
            event = ScheduleEvent.FEEDING_OCCURRENCE, subjectId = subject, animalId = s.animal, addressId = s.address, dueDate = null, scheduledAt = scheduledAt,
            satisfied = false, sourceValues = emptyMap(), context = mapOf("foodName" to "Ração", "scheduledAt" to scheduledAt.toString()), feedingPlanItemId = null,
        )
        schedule.runScheduleEvaluation(Instant.now())
        val rows = alertsOf(subject)
        assertEquals(listOf("PLANO-EXEC-01"), rows.map { it["rule"] })
        assertEquals("S:PLANO-EXEC-01:$subject:$scheduledAt", rows[0]["key"])
        // 25 h depois do horário a regra de 24 h também dispara
        schedule.runScheduleEvaluation(Instant.now().plusSeconds(25 * 3600))
        assertEquals(listOf("PLANO-EXEC-01", "PLANO-EXEC-02"), alertsOf(subject).map { it["rule"] })
    }

    @Test
    fun `ScheduleSubjectChanged pela porta fecha os alertas do sujeito que a fonte nao lista mais`() {
        val s = scene()
        val subject = Uuid7.generate()
        vaccines.items += vaccine(s, subject, today().plusDays(3))
        schedule.runScheduleEvaluation(Instant.now())
        assertEquals("OPEN", alertsOf(subject).single()["state"])
        vaccines.items.clear() // a vacina foi aplicada: o módulo dono deixa de listar o sujeito
        port.onRecordSaved(ClinicalRecordSaved.ScheduleSubjectChanged(Uuid7.generate(), null, ScheduleEvent.VACCINE_NEXT_DOSE_DUE, subject))
        val row = alertsOf(subject).single()
        assertEquals("RESOLVED", row["state"])
        assertEquals("Prazo atendido", row["note"])
    }

    /** Linha real de `environment_assessment` (o alerta tem FK para ela). */
    private fun assessmentRow(address: UUID, previous: UUID? = null): UUID {
        val id = Uuid7.generate()
        jdbc.sql(
            "INSERT INTO environment_assessment (id, source_device, event_at, recorded_at, address_id, previous_version_id, correction_reason) " +
                "VALUES (:id, 'SYSTEM', now(), now(), :a, :p, :r)",
        ).param("id", id).param("a", address).param("p", previous).param("r", if (previous == null) null else "correção de teste").update()
        return id
    }

    // ------------------------------------------------------------------ ambiente

    @Test
    fun `avaliacao ambiental com indice baixo e item critico inadequado gera alertas de endereco`() {
        val s = scene()
        val assessment = assessmentRow(s.address)
        val alerts = port.onRecordSaved(
            ClinicalRecordSaved.EnvironmentAssessment(
                assessment, null, s.address, BigDecimal("42.5"),
                mapOf("WATER_QUALITY" to "INADEQUATE", "SICK_ISOLATION" to "ADEQUATE", "CARCASS_DISPOSAL" to "INADEQUATE"),
            ),
        )
        assertEquals(2, alerts.size)
        val rows = jdbc.sql("SELECT rule_code, animal_id, address_id, environment_assessment_id, dedup_key, summary FROM alert WHERE environment_assessment_id = :e ORDER BY rule_code")
            .param("e", assessment).query { rs, _ -> listOf(rs.getString("rule_code"), rs.getString("animal_id"), rs.getString("address_id"), rs.getString("dedup_key"), rs.getString("summary")) }.list()
        assertEquals(listOf("AMB-CRIT-01", "AMB-IDX-01"), rows.map { it[0] })
        assertTrue(rows.all { it[1] == null && it[2] == s.address.toString() })
        assertEquals("R:AMB-IDX-01:EA:$assessment", rows[1][3])
        // a mesma avaliação enviada de novo não duplica
        assertEquals(0, port.onRecordSaved(ClinicalRecordSaved.EnvironmentAssessment(assessment, null, s.address, BigDecimal("42.5"), mapOf("WATER_QUALITY" to "INADEQUATE"))).size)
        // aparece na central do endereço, sem animal
        val vet = fx.vet(listOf(companyOf(s.address)), listOf(s.address))
        val page = get("/api/web/v1/alerts?addressId=${s.address}", vet).expect(200)
        assertEquals(2, page["items"].size())
        assertTrue(page["items"].all { it["animal"] == null || it["animal"].isNull })
        // índice bom e nenhum item inadequado: nada
        assertEquals(0, port.onRecordSaved(ClinicalRecordSaved.EnvironmentAssessment(assessmentRow(s.address), null, s.address, BigDecimal("80"), mapOf("WATER_QUALITY" to "ADEQUATE"))).size)
        // correção da avaliação (nova versão) resolve os alertas da versão anterior
        port.onRecordSaved(ClinicalRecordSaved.EnvironmentAssessment(assessmentRow(s.address, assessment), assessment, s.address, BigDecimal("80"), mapOf("WATER_QUALITY" to "ADEQUATE")))
        assertEquals(0, get("/api/web/v1/alerts?addressId=${s.address}", vet).expect(200)["items"].size())
        assertEquals(2, get("/api/web/v1/alerts?addressId=${s.address}&tab=RESOLVED", vet).expect(200)["items"].size())
    }
}
