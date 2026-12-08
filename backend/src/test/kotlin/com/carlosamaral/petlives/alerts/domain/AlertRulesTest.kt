package com.carlosamaral.petlives.alerts.domain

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
import tools.jackson.databind.ObjectMapper

class AlertRulesTest {
    private val mapper = ObjectMapper()
    private fun d(s: String) = BigDecimal(s)
    private fun json(s: String) = mapper.readTree(s)
    private val dog = UUID.randomUUID()
    private val cat = UUID.randomUUID()

    private fun rule(code: String, severity: Severity, quantity: String?, params: String, species: UUID? = null, type: String = "RANGE") =
        RuleDef(UUID.randomUUID(), code, 1, type, severity, species, quantity, json(params), "descricao", false)

    private fun temp(value: String, status: String = "ABOVE", method: String? = "RECTAL", context: String = "REST", age: String = "ADULT", brachy: Boolean = false, species: UUID = dog) =
        MeasurementFact(UUID.randomUUID(), UUID.randomUUID(), species, "DOG", brachy, age, status, "TEMPERATURE", method, context, d(value), null, null)

    private val tempAbove = rule(
        "TEMP-REF-01", Severity.WARNING, "TEMPERATURE",
        """{"comparison":"ABOVE_REFERENCE","ageGroups":["ADULT","YOUNG","NEONATE"],"temperatureRoutes":["RECTAL","CLOACAL"],"downgradeToOnContext":{"severity":"INFO","contexts":["POST_EXERCISE","RESTRAINT_STRESS","HOT_ENVIRONMENT","POST_TRANSPORT"]}}""",
    )
    private val tempCritical = rule(
        "TEMP-CAN-01", Severity.CRITICAL, "TEMPERATURE",
        """{"operator":">=","threshold":41.0,"ageGroups":["ADULT","YOUNG"],"temperatureRoutes":["RECTAL","CLOACAL"],"downgradeToOnContext":null}""", dog,
    )

    // ---------------------------------------------------------------- faixa, rebaixamento, via

    @Test fun `temperatura acima da faixa dispara WARNING`() {
        val hits = RangeEvaluator.evaluate(listOf(tempAbove, tempCritical), temp("39.8"))
        assertEquals(listOf("TEMP-REF-01"), hits.map { it.rule.code })
        assertEquals(Severity.WARNING, hits.single().effective)
        assertFalse(hits.single().downgraded)
    }

    @Test fun `contexto fora de repouso rebaixa WARNING para INFO e marca downgraded`() {
        val hit = RangeEvaluator.evaluate(listOf(tempAbove), temp("39.8", context = "POST_EXERCISE")).single()
        assertEquals(Severity.INFO, hit.effective)
        assertTrue(hit.downgraded)
    }

    @Test fun `regra critica nunca e rebaixada por contexto`() {
        val hit = RangeEvaluator.evaluate(listOf(tempCritical), temp("41.5", context = "POST_EXERCISE")).single()
        assertEquals(Severity.CRITICAL, hit.effective)
        assertFalse(hit.downgraded)
    }

    @Test fun `via auricular nao dispara nenhuma regra de temperatura`() {
        val fact = temp("42", status = "NOT_COMPARABLE", method = "AURICULAR")
        assertTrue(RangeEvaluator.evaluate(listOf(tempAbove, tempCritical), fact).isEmpty())
    }

    @Test fun `regra de especie nao vale para outra especie e grupo etario filtra`() {
        assertTrue(RangeEvaluator.evaluate(listOf(tempCritical), temp("42", species = cat)).isEmpty())
        assertTrue(RangeEvaluator.evaluate(listOf(tempCritical), temp("42", age = "NEONATE")).isEmpty())
    }

    @Test fun `comparacao com a referencia depende do status gravado`() {
        assertTrue(RangeEvaluator.evaluate(listOf(tempAbove), temp("37", status = "WITHIN")).isEmpty())
        assertTrue(RangeEvaluator.evaluate(listOf(tempAbove), temp("37", status = "BELOW")).isEmpty())
    }

    // ---------------------------------------------------------------- substituição (ADR-018)

    @Test fun `so a regra de maior severidade efetiva vira alerta por grandeza`() {
        val hits = RangeEvaluator.evaluate(listOf(tempAbove, tempCritical), temp("41.5"))
        assertEquals(2, hits.size)
        val winners = Substitution.pick(hits)
        assertEquals(listOf("TEMP-CAN-01"), winners.map { it.rule.code })
    }

    @Test fun `rebaixada perde para a de mesma grandeza com severidade maior`() {
        val braq = rule(
            "BRAQ-TEMP-01", Severity.WARNING, "TEMPERATURE",
            """{"operator":">=","threshold":39.5,"breedFlag":"brachycephalic","ageGroups":["ADULT","YOUNG"],"temperatureRoutes":["RECTAL"],"downgradeToOnContext":null,"priority":"HIGH"}""",
        )
        val fact = temp("39.8", context = "HOT_ENVIRONMENT", brachy = true)
        val winners = Substitution.pick(RangeEvaluator.evaluate(listOf(tempAbove, braq), fact))
        assertEquals(listOf("BRAQ-TEMP-01"), winners.map { it.rule.code })
        assertEquals(Severity.WARNING, winners.single().effective)
    }

    @Test fun `empate de severidade e desfeito pela prioridade da regra de raca`() {
        val frAbove = rule("FR-REF-01", Severity.WARNING, "RESPIRATORY_RATE", """{"comparison":"ABOVE_REFERENCE","ageGroups":["ADULT","YOUNG"]}""")
        val braq = rule("BRAQ-RESP-01", Severity.WARNING, "RESPIRATORY_RATE", """{"comparison":"ABOVE_REFERENCE","breedFlag":"brachycephalic","ageGroups":["ADULT","YOUNG"],"priority":"HIGH"}""")
        val fact = MeasurementFact(UUID.randomUUID(), UUID.randomUUID(), dog, "DOG", true, "ADULT", "ABOVE", "RESPIRATORY_RATE", "OBSERVATION", "REST", d("60"), null, null)
        assertEquals(listOf("BRAQ-RESP-01"), Substitution.pick(RangeEvaluator.evaluate(listOf(frAbove, braq), fact)).map { it.rule.code })
        // raça não braquicefálica: a regra de raça nem dispara
        val plain = fact.copy(brachycephalic = false)
        assertEquals(listOf("FR-REF-01"), Substitution.pick(RangeEvaluator.evaluate(listOf(frAbove, braq), plain)).map { it.rule.code })
    }

    @Test fun `grandezas diferentes nao se substituem`() {
        val rate = rule("FR-REF-01", Severity.WARNING, "RESPIRATORY_RATE", """{"comparison":"ABOVE_REFERENCE"}""")
        val pattern = rule("FR-PAD-01", Severity.WARNING, "RESPIRATORY_PATTERN", """{"kind":"CATEGORICAL","anyOf":[{"field":"respiratoryPattern","values":["DYSPNEA"]}]}""")
        val fact = MeasurementFact(
            UUID.randomUUID(), UUID.randomUUID(), dog, "DOG", false, "ADULT", "ABOVE", "RESPIRATORY_RATE", null, "REST", d("60"),
            json("""{"respiratoryPattern":"DYSPNEA"}"""), null,
        )
        assertEquals(2, Substitution.pick(RangeEvaluator.evaluate(listOf(rate, pattern), fact)).size)
    }

    // ---------------------------------------------------------------- categórica, faixas com below/above, pressão, ECC

    @Test fun `categorica dispara pelo padrao e o texto sai em portugues`() {
        val pattern = rule("FR-PAD-01", Severity.WARNING, "RESPIRATORY_PATTERN", """{"kind":"CATEGORICAL","anyOf":[{"field":"respiratoryPattern","values":["DYSPNEA","OPEN_MOUTH"]}]}""")
        val fact = MeasurementFact(UUID.randomUUID(), UUID.randomUUID(), dog, "DOG", false, "ADULT", "WITHIN", "RESPIRATORY_RATE", null, "REST", d("20"), json("""{"respiratoryPattern":"OPEN_MOUTH"}"""), null)
        val hit = RangeEvaluator.evaluateOne(pattern, fact)!!
        assertEquals("respiratoryPattern" to "OPEN_MOUTH", hit.categorical)
        assertEquals("padrão respiratório: respiração de boca aberta", AlertText.categorical("respiratoryPattern", "OPEN_MOUTH"))
        assertNull(RangeEvaluator.evaluateOne(pattern, fact.copy(details = json("""{"respiratoryPattern":"NORMAL"}"""))))
    }

    @Test fun `faixa com threshold e below e exclusiva no limite superior`() {
        val hidr = rule("HIDR-01", Severity.WARNING, "HYDRATION_PERCENT", """{"operator":">=","threshold":6,"below":10}""")
        fun fact(v: String) = MeasurementFact(UUID.randomUUID(), UUID.randomUUID(), dog, "DOG", false, "ADULT", "NO_REFERENCE", "HYDRATION", null, "REST", d(v), null, null)
        assertNull(RangeEvaluator.evaluateOne(hidr, fact("5.9")))
        assertNotNull(RangeEvaluator.evaluateOne(hidr, fact("6")))
        assertNotNull(RangeEvaluator.evaluateOne(hidr, fact("9.9")))
        assertNull(RangeEvaluator.evaluateOne(hidr, fact("10")))
    }

    @Test fun `ECC com above exclusivo e escala da especie`() {
        val low = rule("ECC-CAN-01", Severity.WARNING, "BCS", """{"operator":"<=","threshold":3,"above":1,"scaleCode":"DOG_1_9"}""", dog)
        fun fact(v: String, scale: String = "DOG_1_9") = MeasurementFact(UUID.randomUUID(), UUID.randomUUID(), dog, "DOG", false, "ADULT", "BELOW", "BCS", null, "REST", d(v), null, scale)
        assertNull(RangeEvaluator.evaluateOne(low, fact("1")))
        assertNotNull(RangeEvaluator.evaluateOne(low, fact("2")))
        assertNotNull(RangeEvaluator.evaluateOne(low, fact("3")))
        assertNull(RangeEvaluator.evaluateOne(low, fact("4")))
        assertNull(RangeEvaluator.evaluateOne(low, fact("2", scale = "CAT_1_9")))
    }

    @Test fun `pressao usa a media das leituras descartando a primeira`() {
        val rule = rule("PA-CAN-02", Severity.WARNING, "SYSTOLIC_BP", """{"operator":">=","threshold":160,"below":180,"useMeanOfReadings":true,"discardFirstReading":true}""", dog)
        val details = json("""{"readings":[{"systolic":220},{"systolic":170},{"systolic":170}],"site":"LIMB"}""")
        val fact = MeasurementFact(UUID.randomUUID(), UUID.randomUUID(), dog, "DOG", false, "ADULT", "ABOVE", "BLOOD_PRESSURE", "DOPPLER", "REST", d("999"), details, null)
        assertEquals(d("170.000"), RangeEvaluator.evaluateOne(rule, fact)!!.observed)
        // sem leituras no details, cai no valor gravado
        assertEquals(d("165"), RangeEvaluator.evaluateOne(rule, fact.copy(details = null, numericValue = d("165")))!!.observed)
    }

    @Test fun `REV-18 TPC da hidratacao so alimenta a composta e aves sao excluidas`() {
        val tpc = rule("TPC-01", Severity.WARNING, "CRT", """{"operator":">","threshold":2,"excludeSpecies":["BIRD"]}""")
        val fact = MeasurementFact(UUID.randomUUID(), UUID.randomUUID(), dog, "DOG", false, "ADULT", "NO_REFERENCE", "HYDRATION", null, "REST", d("8"), json("""{"crtSeconds":2.5}"""), null)
        // REV-18: o TPC da hidratação NÃO gera o alerta TPC-01/02 (só a aferição CRT), mas alimenta a composta
        assertNull(RangeEvaluator.evaluateOne(tpc, fact))
        assertEquals(d("2.5"), fact.hydrationCrt())
        assertEquals(listOf("HYDRATION_PERCENT", "CRT"), fact.fedQuantities())
        val crt = fact.copy(type = "CRT", numericValue = d("2.5"), details = null)
        assertNotNull(RangeEvaluator.evaluateOne(tpc, crt))
        assertNull(RangeEvaluator.evaluateOne(tpc, crt.copy(speciesCode = "BIRD")))
    }

    // ---------------------------------------------------------------- composta e ambiente

    private val colic = rule(
        "COLICA-EQU-01", Severity.CRITICAL, null,
        """{"kind":"COMPOSITE","window":"SAME_ATTENDANCE","ageGroups":["ADULT"],"all":[{"quantity":"HEART_RATE","operator":">","threshold":60},{"quantity":"CRT","operator":">=","threshold":3}]}""", dog,
    )

    @Test fun `composta exige todas as condicoes no mesmo atendimento`() {
        assertTrue(CompositeEvaluator.matches(colic, dog, "ADULT", mapOf("HEART_RATE" to d("72"), "CRT" to d("3"))))
        assertFalse(CompositeEvaluator.matches(colic, dog, "ADULT", mapOf("HEART_RATE" to d("72"), "CRT" to d("2.9"))))
        assertFalse(CompositeEvaluator.matches(colic, dog, "ADULT", mapOf("HEART_RATE" to d("72"))))
        assertFalse(CompositeEvaluator.matches(colic, dog, "YOUNG", mapOf("HEART_RATE" to d("72"), "CRT" to d("3"))))
        assertFalse(CompositeEvaluator.matches(colic, cat, "ADULT", mapOf("HEART_RATE" to d("72"), "CRT" to d("3"))))
        assertEquals(listOf("HEART_RATE", "CRT"), CompositeEvaluator.quantities(colic))
    }

    @Test fun `regra composta clinica nao e avaliada como faixa`() {
        val fact = temp("39")
        assertNull(RangeEvaluator.evaluateOne(colic, fact))
    }

    @Test fun `ambiente usa o indice e os itens criticos da regra`() {
        val idx = rule("AMB-IDX-01", Severity.WARNING, "ENVIRONMENT_INDEX", """{"kind":"COMPOSITE","operator":"<","threshold":50}""")
        assertFalse(CompositeEvaluator.isClinical(idx))
        assertTrue(EnvironmentEvaluator.indexHit(idx, d("49.9")))
        assertFalse(EnvironmentEvaluator.indexHit(idx, d("50")))
        assertFalse(EnvironmentEvaluator.indexHit(idx, null))
        val crit = rule("AMB-CRIT-01", Severity.WARNING, "ENVIRONMENT_ITEM", """{"kind":"CATEGORICAL","anyItemCodes":["WATER_QUALITY","SICK_ISOLATION"],"value":"INADEQUATE"}""")
        val hits = EnvironmentEvaluator.itemHits(crit, mapOf("WATER_QUALITY" to "INADEQUATE", "SICK_ISOLATION" to "ADEQUATE", "OTHER" to "INADEQUATE"))
        assertEquals(listOf("WATER_QUALITY"), hits)
    }

    // ---------------------------------------------------------------- tendência de peso

    private val t0 = Instant.parse("2026-09-01T10:00:00Z")
    private fun pt(day: Long, v: String, method: String? = "SCALE") = WeightPoint(UUID.randomUUID(), d(v), method, t0.plusSeconds(day * 86400))
    private val trend5 = json("""{"windowDays":30,"compareTo":"MAX_WEIGHT_IN_WINDOW","minMeasurements":2,"sameMethodOnly":true,"excludeMethods":["VISUAL_ESTIMATE"],"excludeAgeGroups":["NEONATE"],"lossPercent":5,"below":10}""")

    @Test fun `perda igual ao limiar dispara e compara com o maior peso da janela`() {
        val history = listOf(pt(0, "20"), pt(5, "19.5"))
        val hit = TrendEvaluator.evaluate(trend5, pt(10, "19"), "ADULT", history)!!
        assertEquals(0, d("5").compareTo(hit.lossPercent))
        assertEquals(10, hit.elapsedDays)
        assertEquals("perda de peso de 5% em 10 dias", AlertText.trend(hit.lossPercent, hit.elapsedDays))
    }

    @Test fun `abaixo do limiar nao dispara e acima de below sai da faixa`() {
        assertNull(TrendEvaluator.evaluate(trend5, pt(10, "19.1"), "ADULT", listOf(pt(0, "20"))))
        assertNull(TrendEvaluator.evaluate(trend5, pt(10, "17"), "ADULT", listOf(pt(0, "20"))))   // 15 % >= below 10
        val critical = json("""{"windowDays":30,"minMeasurements":2,"sameMethodOnly":true,"excludeMethods":["VISUAL_ESTIMATE"],"excludeAgeGroups":["NEONATE"],"lossPercent":10}""")
        assertNotNull(TrendEvaluator.evaluate(critical, pt(10, "17"), "ADULT", listOf(pt(0, "20"))))
    }

    @Test fun `janela exclui pesagens antigas e exige minimo de pesagens`() {
        assertNull(TrendEvaluator.evaluate(trend5, pt(40, "18"), "ADULT", listOf(pt(0, "20"))))
        val min3 = json("""{"windowDays":30,"minMeasurements":3,"lossPercent":5}""")
        assertNull(TrendEvaluator.evaluate(min3, pt(10, "18"), "ADULT", listOf(pt(0, "20"))))
        assertNotNull(TrendEvaluator.evaluate(min3, pt(10, "18"), "ADULT", listOf(pt(0, "20"), pt(5, "19.9"))))
    }

    @Test fun `so compara o mesmo metodo e nunca estimativa visual`() {
        assertNull(TrendEvaluator.evaluate(trend5, pt(10, "18", "WEIGHT_TAPE"), "ADULT", listOf(pt(0, "20", "SCALE"))))
        assertNull(TrendEvaluator.evaluate(trend5, pt(10, "18", "VISUAL_ESTIMATE"), "ADULT", listOf(pt(0, "20", "VISUAL_ESTIMATE"))))
        assertNull(TrendEvaluator.evaluate(trend5, pt(10, "18"), "ADULT", listOf(pt(0, "20", "VISUAL_ESTIMATE"))))
    }

    @Test fun `neonato e excluido e o pos parto pode ser ignorado`() {
        assertNull(TrendEvaluator.evaluate(trend5, pt(10, "18"), "NEONATE", listOf(pt(0, "20"))))
        val horse = json("""{"windowDays":30,"minMeasurements":2,"lossPercent":10,"excludeDaysAfterParturition":30}""")
        assertNull(TrendEvaluator.evaluate(horse, pt(10, "400"), "ADULT", listOf(pt(0, "500")), daysSinceParturition = 20))
        assertNotNull(TrendEvaluator.evaluate(horse, pt(10, "400"), "ADULT", listOf(pt(0, "500")), daysSinceParturition = 31))
        assertNotNull(TrendEvaluator.evaluate(horse, pt(10, "400"), "ADULT", listOf(pt(0, "500")), daysSinceParturition = null))
    }

    @Test fun `REV-06 pesagem anterior ao parto ou aborto nao e base para pesagem posterior`() {
        val rule = json("""{"windowDays":30,"minMeasurements":2,"lossPercent":10}""")
        val before = pt(0, "500")
        val parturition = t0.plusSeconds(5 * 86400)
        // sem o parto, a perda de 20 % dispara; com o parto no meio, a pesagem anterior sai da linha de base
        assertNotNull(TrendEvaluator.evaluate(rule, pt(10, "400"), "ADULT", listOf(before)))
        assertNull(TrendEvaluator.evaluate(rule, pt(10, "400"), "ADULT", listOf(before), lastParturitionAt = parturition))
        // pesagem depois do parto continua valendo como base
        assertNotNull(TrendEvaluator.evaluate(rule, pt(10, "400"), "ADULT", listOf(pt(6, "500")), lastParturitionAt = parturition))
        // pesagem nova ANTES do parto (correção retroativa) mantém o histórico anterior
        assertNotNull(TrendEvaluator.evaluate(rule, pt(3, "400"), "ADULT", listOf(before), lastParturitionAt = parturition))
    }

    @Test fun `REV-11 regra lista os codigos que substitui`() {
        assertEquals(listOf("FC-EQU-02"), rule("COLICA-EQU-01", Severity.CRITICAL, null, """{"kind":"COMPOSITE","supersedes":["FC-EQU-02"]}""").supersedes)
        assertTrue(rule("X", Severity.INFO, "CRT", "{}").supersedes.isEmpty())
    }

    @Test fun `o proprio ponto e ignorado na linha de base`() {
        val me = pt(10, "19")
        assertNull(TrendEvaluator.evaluate(trend5, me, "ADULT", listOf(me)))
    }

    // ---------------------------------------------------------------- agenda

    private val today = LocalDate.of(2026, 10, 10)
    private val asOf = Instant.parse("2026-10-10T15:00:00Z")

    @Test fun `antes dispara dentro da janela de N dias ate o prazo`() {
        val p = json("""{"event":"VACCINE_NEXT_DOSE_DUE","daysBeforeSource":"species.vaccineAlertLeadDays","defaultDaysBefore":15}""")
        val src = mapOf<String, Number>("species.vaccineAlertLeadDays" to 30)
        assertTrue(ScheduleMath.decide(p, src, today.plusDays(30), null, today, asOf)!!.trigger)
        assertFalse(ScheduleMath.decide(p, src, today.plusDays(31), null, today, asOf)!!.trigger)
        assertTrue(ScheduleMath.decide(p, src, today, null, today, asOf)!!.trigger)
        assertFalse(ScheduleMath.decide(p, src, today.minusDays(1), null, today, asOf)!!.trigger)
        // sem valor na fonte: usa o padrao da regra (15)
        assertTrue(ScheduleMath.decide(p, emptyMap(), today.plusDays(15), null, today, asOf)!!.trigger)
        assertFalse(ScheduleMath.decide(p, emptyMap(), today.plusDays(16), null, today, asOf)!!.trigger)
    }

    @Test fun `depois dispara a partir de prazo mais N dias`() {
        val p = json("""{"event":"VACCINE_NEXT_DOSE_DUE","daysAfter":1}""")
        assertFalse(ScheduleMath.decide(p, emptyMap(), today, null, today, asOf)!!.trigger)
        assertTrue(ScheduleMath.decide(p, emptyMap(), today.minusDays(1), null, today, asOf)!!.trigger)
        val gest = json("""{"event":"EXPECTED_PARTURITION","daysAfterSource":"gestation.overdueAfterDays"}""")
        val src = mapOf<String, Number>("gestation.overdueAfterDays" to 5)
        assertFalse(ScheduleMath.decide(gest, src, today.minusDays(4), null, today, asOf)!!.trigger)
        assertTrue(ScheduleMath.decide(gest, src, today.minusDays(5), null, today, asOf)!!.trigger)
        assertFalse(ScheduleMath.decide(gest, emptyMap(), today.minusDays(50), null, today, asOf)!!.trigger)
    }

    @Test fun `horas depois do horario previsto`() {
        val p = json("""{"event":"FEEDING_OCCURRENCE","hoursAfterScheduled":4}""")
        val scheduled = Instant.parse("2026-10-10T11:00:00Z")
        assertTrue(ScheduleMath.decide(p, emptyMap(), null, scheduled, today, asOf)!!.trigger)
        assertFalse(ScheduleMath.decide(p, emptyMap(), null, scheduled, today, Instant.parse("2026-10-10T14:59:59Z"))!!.trigger)
        assertFalse(ScheduleMath.decide(p, emptyMap(), null, null, today, asOf)!!.trigger)
    }

    @Test fun `tipo de regra de agenda e evento`() {
        assertEquals(ScheduleKind.BEFORE, ScheduleMath.kind(json("""{"event":"X","daysBeforeSource":"a"}""")))
        assertEquals(ScheduleKind.AFTER, ScheduleMath.kind(json("""{"event":"X","daysAfter":1}""")))
        assertEquals(ScheduleKind.HOURS, ScheduleMath.kind(json("""{"event":"X","hoursAfterScheduled":4}""")))
        assertNull(ScheduleMath.kind(json("""{"event":"X"}""")))
        assertEquals("X", ScheduleMath.event(json("""{"event":"X"}""")))
    }

    // ---------------------------------------------------------------- chaves e textos

    @Test fun `chaves de deduplicacao seguem o modelo de dados`() {
        val id = UUID.fromString("00000000-0000-7000-8000-000000000001")
        assertEquals("R:TEMP-REF-01:M:$id", DedupKeys.range("TEMP-REF-01", id))
        assertEquals("R:COLICA-EQU-01:E:$id", DedupKeys.encounter("COLICA-EQU-01", id))
        assertEquals("R:AMB-IDX-01:EA:$id", DedupKeys.environment("AMB-IDX-01", id))
        assertEquals("T:PESO-CAN-01:A:$id", DedupKeys.trend("PESO-CAN-01", id))
        assertEquals("S:VAC-AGENDA-01:$id", DedupKeys.schedule("VAC-AGENDA-01", id))
        assertEquals("S:PLANO-EXEC-01:$id:2026-10-10T11:00:00Z", DedupKeys.schedule("PLANO-EXEC-01", id, Instant.parse("2026-10-10T11:00:00.123Z")))
        assertTrue(DedupKeys.schedule("PLANO-EXEC-01", id, t0).startsWith(DedupKeys.schedulePrefix("PLANO-EXEC-01", id)))
    }

    @Test fun `resumos em portugues`() {
        assertEquals("temperatura 39,8 °C", AlertText.range("TEMPERATURE", d("39.800")))
        assertEquals("frequência cardíaca 72 bpm", AlertText.range("HEART_RATE", d("72.000")))
        assertEquals("desidratação 6%", AlertText.range("HYDRATION_PERCENT", d("6")))
        assertEquals("perda de peso de 8% em 14 dias", AlertText.trend(d("8.0123"), 14))
        assertEquals("perda de peso de 8,3% em 1 dia", AlertText.trend(d("8.3"), 1))
        assertEquals("itens críticos inadequados: Qualidade da água", AlertText.environmentItems(listOf("Qualidade da água")))
        assertEquals("índice da avaliação ambiental 42,5 (abaixo de 50)", AlertText.environmentIndex(d("42.5"), d("50")))
        assertEquals(
            "vacina V8/V10 (2ª dose) com próxima dose prevista para 22/10/2026",
            AlertText.schedule("VACCINE_NEXT_DOSE_DUE", ScheduleKind.BEFORE, mapOf("vaccineName" to "V8/V10", "doseLabel" to "2ª dose"), today.plusDays(12), null),
        )
        assertEquals(
            "vacina V8/V10 atrasada (prevista para 08/10/2026)",
            AlertText.schedule("VACCINE_NEXT_DOSE_DUE", ScheduleKind.AFTER, mapOf("vaccineName" to "V8/V10"), today.minusDays(2), null),
        )
        assertEquals("parto previsto para 15/10/2026", AlertText.schedule("EXPECTED_PARTURITION", ScheduleKind.BEFORE, emptyMap(), today.plusDays(5), null))
        assertEquals("parto previsto para 05/10/2026 sem registro", AlertText.schedule("EXPECTED_PARTURITION", ScheduleKind.AFTER, emptyMap(), today.minusDays(5), null))
        assertEquals("refeição de Ração prevista às 08:00 sem registro de execução", AlertText.schedule("FEEDING_OCCURRENCE", ScheduleKind.HOURS, mapOf("foodName" to "Ração"), null, "08:00"))
    }

    @Test fun `T-01 e T-07 terminologia dos ruidos e ECC com a escala`() {
        assertEquals("ruído respiratório: ronco (estertor de vias aéreas superiores)", AlertText.categorical("respiratoryNoise", "STERTOR"))
        assertEquals("ruído respiratório: crepitação (estertores crepitantes)", AlertText.categorical("respiratoryNoise", "CRACKLES"))
        assertEquals("ruído respiratório: estridor", AlertText.categorical("respiratoryNoise", "STRIDOR"))
        assertEquals("escore de condição corporal (ECC) 8/9", AlertText.range("BCS", d("8"), d("9")))
        assertEquals("escore de condição corporal (ECC) 4/5", AlertText.range("BCS", d("4.0"), d("5")))
    }

    @Test fun `REV-13 pressao com menos leituras que o recomendado informa a quantidade`() {
        assertEquals("pressão sistólica 170 mmHg (1 leitura)", AlertText.range("SYSTOLIC_BP", d("170"), readings = 1, recommendedReadings = 3))
        assertEquals("pressão sistólica 170 mmHg (2 leituras)", AlertText.range("SYSTOLIC_BP", d("170"), readings = 2, recommendedReadings = 3))
        assertEquals("pressão sistólica 170 mmHg", AlertText.range("SYSTOLIC_BP", d("170"), readings = 3, recommendedReadings = 3))
        assertEquals("pressão sistólica 170 mmHg", AlertText.range("SYSTOLIC_BP", d("170")))
    }

    @Test fun `transicoes de estado`() {
        assertTrue(AlertStates.canAcknowledge("OPEN"))
        assertFalse(AlertStates.canAcknowledge("ACKNOWLEDGED"))
        assertTrue(AlertStates.canClose("ACKNOWLEDGED"))
        assertFalse(AlertStates.canClose("RESOLVED"))
        assertFalse(AlertStates.canClose("DISMISSED"))
    }
}
