package com.carlosamaral.petlives.seed

import com.carlosamaral.petlives.alerts.application.AlertScheduleService
import com.carlosamaral.petlives.support.AbstractIntegrationTest
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.UUID
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest

/**
 * Semente de demonstração (`910-seed-demo.sql`, contexto `dev`). Esta classe sobe o seu próprio contexto (e o seu próprio
 * Postgres de Testcontainers) com `spring.liquibase.contexts=default,dev`; o contexto compartilhado da suíte continua
 * rodando só `default`, sem a semente. As consultas usam o login real de cada usuário demo.
 */
@SpringBootTest(properties = ["spring.liquibase.contexts=default,dev"])
class DemoSeedIntegrationTest : AbstractIntegrationTest() {

    @Autowired lateinit var schedule: AlertScheduleService

    private val zone = ZoneId.of("America/Sao_Paulo")
    private val demoPassword = "petlives-dev"
    private val helena = "helena.bortolini@petlives.local"

    private fun id(prefix: String, n: Int) = UUID.fromString("019a0000-%s-7000-8000-%012x".format(prefix, n))
    private val thor = id("0005", 1)
    private val thorWeightEncounter = id("0006", 0x0b)
    private val thorTodayEncounter = id("0006", 0x0c)

    private fun login(email: String, password: String = demoPassword) =
        post("/api/web/v1/auth/login", body = mapOf("email" to email, "password" to password))

    private fun token(email: String) = login(email).expect(200).text("accessToken")

    private fun alertsOf(tab: String, token: String) =
        get("/api/web/v1/alerts?tab=$tab&limit=100", token = token).expect(200)["items"].toList()

    @Test
    fun `a semente aplica e traz os 10 animais da demonstracao`() {
        val animals = jdbc.sql("SELECT count(*) FROM animal WHERE deleted_at IS NULL").query(Long::class.java).single()
        assertEquals(10L, animals)
        val species = jdbc.sql("SELECT count(DISTINCT s.code) FROM animal a JOIN species s ON s.id = a.species_id").query(Long::class.java).single()
        assertEquals(5L, species)
        assertEquals(2L, jdbc.sql("SELECT count(*) FROM company").query(Long::class.java).single())
        assertEquals(3L, jdbc.sql("SELECT count(*) FROM address").query(Long::class.java).single())
        // os registros clinicos gravados pelo servidor carregam o seq de sincronizacao
        assertEquals(0L, jdbc.sql("SELECT count(*) FROM measurement WHERE server_seq IS NULL").query(Long::class.java).single())
    }

    @Test
    fun `cada usuario demo entra com a senha de desenvolvimento`() {
        listOf(helena to "VET", "marcos.lemos@petlives.local" to "VET", "aluno@petlives.local" to "OBSERVER", "rafael.menegazzo.tutor@petlives.local" to "TUTOR")
            .forEach { (email, profile) ->
                val r = login(email).expect(200)
                assertEquals(profile, r["user"]["profile"].stringValue(), email)
                assertTrue(r.text("accessToken").isNotBlank())
            }
        assertEquals("ADMIN", login("admin@petlives.local").expect(200)["user"]["profile"].stringValue())
        login(helena, "senha-errada").expect(401)
    }

    @Test
    fun `a linha do tempo do Thor tem o peso corrigido com a versao anterior`() {
        val enc = get("/api/web/v1/encounters/$thorWeightEncounter", token = token(helena)).expect(200)
        val weight = enc["measurements"].toList().single { it["type"].stringValue() == "WEIGHT" }
        assertEquals(0, weight["numericValue"].decimalValue().compareTo("32.1".toBigDecimal()))
        assertFalse(weight["corrected"].booleanValue(), "a versao vigente nao foi substituida")
        assertNotNull(weight["previousVersionId"])
        assertFalse(weight["correctionReason"].stringValue().isBlank())
        val previous = weight["previousVersions"].toList().single()
        assertEquals(0, previous["numericValue"].decimalValue().compareTo("23.1".toBigDecimal()))
        assertTrue(previous["corrected"].booleanValue(), "a versao original consta como corrigida")
        // append-only: as duas versoes existem como linhas, a original intacta
        val rows = jdbc.sql("SELECT count(*) FROM measurement WHERE encounter_id = :e AND type = 'WEIGHT'").param("e", thorWeightEncounter).query(Long::class.java).single()
        assertEquals(2L, rows)
    }

    @Test
    fun `o atendimento de hoje do Thor foi gravado offline com 39,8 graus acima da faixa`() {
        val enc = get("/api/web/v1/encounters/$thorTodayEncounter", token = token(helena)).expect(200)
        val temp = enc["measurements"].toList().single { it["type"].stringValue() == "TEMPERATURE" }
        assertEquals(0, temp["numericValue"].decimalValue().compareTo("39.8".toBigDecimal()))
        assertEquals("ABOVE", temp["referenceStatus"].stringValue())
        assertEquals("FINISHED", enc["status"].stringValue())
        val offline = jdbc.sql("SELECT recorded_offline FROM encounter WHERE id = :e").param("e", thorTodayEncounter).query(Boolean::class.java).single()
        assertTrue(offline)
        val startedToday = jdbc.sql("SELECT (started_at AT TIME ZONE 'America/Sao_Paulo')::date = (now() AT TIME ZONE 'America/Sao_Paulo')::date FROM encounter WHERE id = :e")
            .param("e", thorTodayEncounter).query(Boolean::class.java).single()
        assertTrue(startedToday)
        assertEquals(thor.toString(), enc["animal"]["id"].stringValue())
    }

    @Test
    fun `os alertas abertos, descartado e resolvido aparecem nas abas`() {
        val t = token(helena)
        val active = alertsOf("ACTIVE", t)
        val byRule = active.groupBy { it["ruleCode"].stringValue() }
        listOf("FC-EQU-02", "TEMP-REF-01", "PESO-CAN-01", "VAC-AGENDA-01", "PARTO-AGENDA-01").forEach { assertTrue(byRule.containsKey(it), "falta alerta $it") }
        assertEquals(2, byRule["VAC-AGENDA-02"]?.size, "duas vacinas atrasadas")
        assertEquals("CRITICAL", byRule.getValue("FC-EQU-02").single()["severity"].stringValue())
        assertEquals("ACKNOWLEDGED", byRule.getValue("PESO-CAN-01").single()["state"].stringValue())
        assertEquals("temperatura 39,8 °C", byRule.getValue("TEMP-REF-01").single()["summary"].stringValue())
        assertEquals(1, alertsOf("DISMISSED", t).size)
        assertEquals(1, alertsOf("RESOLVED", t).size)
        // o observador tambem enxerga os alertas do seu escopo
        assertTrue(alertsOf("ACTIVE", token("aluno@petlives.local")).isNotEmpty())
    }

    @Test
    fun `tres conflitos de sincronizacao FIELD ficam abertos`() {
        val t = token(helena)
        val page = get("/api/web/v1/sync-conflicts?state=OPEN", token = t).expect(200)
        assertEquals(3L, page["totalCount"].longValue())
        assertTrue(page["items"].toList().all { it["kind"].stringValue() == "FIELD" })
        assertEquals(3, get("/api/web/v1/me", token = t).expect(200)["counters"]["openSyncConflicts"].intValue())
    }

    @Test
    fun `a adesao do Thor nos ultimos 7 dias e de cerca de 82 por cento (parcial vale meia)`() {
        val t = token(helena)
        val today = LocalDate.now(zone)
        val week = get("/api/web/v1/feeding/adherence?animalId=$thor&from=${today.minusDays(7)}&to=${today.minusDays(1)}", token = t).expect(200)
        assertEquals(82, week["adherencePercent"].intValue(), "janela fechada de 7 dias: $week")
        // janela padrao (hoje-6..hoje) depende da hora do dia: so a faixa e estavel
        val default = get("/api/web/v1/feeding/adherence?animalId=$thor", token = t).expect(200)
        assertTrue(default["adherencePercent"].intValue() in 70..92, "adesao padrao fora da faixa: $default")
    }

    @Test
    fun `o motor de alertas nao duplica nem resolve os alertas semeados`() {
        val before = jdbc.sql("SELECT dedup_key FROM alert WHERE state IN ('OPEN','ACKNOWLEDGED')").query(String::class.java).list().toSet()
        val result = schedule.runScheduleEvaluation(Instant.now())
        assertTrue(result.resolved.isEmpty(), "o motor resolveria alertas da semente: ${result.resolved}")
        val after = jdbc.sql("SELECT dedup_key, rule_code FROM alert WHERE state IN ('OPEN','ACKNOWLEDGED')").query { rs, _ -> rs.getString(1) to rs.getString(2) }.list()
        assertTrue(after.map { it.first }.containsAll(before))
        // so podem surgir alertas de execucao pendente (dependem da hora do dia), nunca de vacina ou parto
        val novos = after.filter { it.first !in before }.map { it.second }
        assertTrue(novos.all { it.startsWith("PLANO-EXEC") }, "alertas novos inesperados: $novos")
    }
}
