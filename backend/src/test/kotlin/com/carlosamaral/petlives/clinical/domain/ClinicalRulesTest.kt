package com.carlosamaral.petlives.clinical.domain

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

class ClinicalRulesTest {
    private val mapper = ObjectMapper()
    private fun d(s: String) = BigDecimal(s)
    private fun json(s: String) = mapper.readTree(s)

    // ---------------------------------------------------------------- limite rígido

    private val temp = HardLimitRow("HL-TEMP", d("30"), false, d("45"), "degC", listOf(10))

    @Test fun `limite rigido bloqueia valor fora da faixa e sugere dividir por 10`() {
        val error = HardLimitRules.check("numericValue", d("398"), temp, "cães")!!
        assertEquals("HARD_LIMIT", error.code)
        assertEquals(d("39.8"), error.suggestion)
        assertEquals(d("30"), error.min)
        assertEquals("Valor impossível para cães (aceito de 30 a 45 °C). Verifique a digitação.", error.message)
    }

    @Test fun `valor dentro do limite nao gera erro`() {
        assertNull(HardLimitRules.check("numericValue", d("39.8"), temp, "cães"))
        assertNull(HardLimitRules.check("numericValue", d("30"), temp, "cães"))
        assertNull(HardLimitRules.check("numericValue", d("45"), temp, "cães"))
    }

    @Test fun `sugestao e nula quando nenhum divisor encaixa`() {
        val error = HardLimitRules.check("numericValue", d("5000"), temp, "cães")!!
        assertNull(error.suggestion)
    }

    @Test fun `sugestao usa o primeiro divisor do catalogo que cai no limite`() {
        val limit = HardLimitRow("HL", d("30"), false, d("45"), "degC", listOf(100, 10))
        // 3980/100 = 39,8 (primeiro divisor)
        assertEquals(d("39.8"), HardLimitRules.suggestion(d("3980"), limit))
        // 398/100 = 3,98 não cabe; 398/10 = 39,8 cabe
        assertEquals(d("39.8"), HardLimitRules.suggestion(d("398"), limit))
    }

    @Test fun `limite exclusivo recusa o proprio minimo`() {
        val limit = HardLimitRow("HL", d("0"), true, d("100"), "kg", listOf(10))
        assertTrue(HardLimitRules.violates(d("0"), limit))
        assertFalse(HardLimitRules.violates(d("0.1"), limit))
    }

    @Test fun `limite so com maximo`() {
        val limit = HardLimitRow("HL", null, false, d("15"), "percent", listOf(10))
        assertFalse(HardLimitRules.violates(d("-1"), limit))
        assertTrue(HardLimitRules.violates(d("16"), limit))
        assertEquals("Valor impossível para gatos (aceito até 15%). Verifique a digitação.", HardLimitRules.check("numericValue", d("16"), limit, "gatos")!!.message)
    }

    // ---------------------------------------------------------------- grupos etários e porte

    @Test fun `grupo etario segue os limites da especie`() {
        val on = LocalDate.of(2026, 10, 1)
        assertEquals(AgeGroup.NEONATE, AgeGroups.of(on.minusDays(14), on, 14, 365))
        assertEquals(AgeGroup.YOUNG, AgeGroups.of(on.minusDays(15), on, 14, 365))
        assertEquals(AgeGroup.YOUNG, AgeGroups.of(on.minusDays(365), on, 14, 365))
        assertEquals(AgeGroup.ADULT, AgeGroups.of(on.minusDays(366), on, 14, 365))
    }

    @Test fun `sem nascimento ou sem limites da especie e adulto`() {
        val on = LocalDate.of(2026, 10, 1)
        assertEquals(AgeGroup.ADULT, AgeGroups.of(null, on, 14, 365))
        assertEquals(AgeGroup.ADULT, AgeGroups.of(on.minusDays(2), on, null, null))
    }

    private val dogRule = SizeClassRule(d("10"), d("10"), d("25"), d("25"))

    @Test fun `porte tem minimo inclusivo e maximo exclusivo`() {
        assertEquals("SMALL", SizeClasses.classify(d("9.99"), dogRule))
        assertEquals("MEDIUM", SizeClasses.classify(d("10"), dogRule))
        assertEquals("MEDIUM", SizeClasses.classify(d("24.9"), dogRule))
        assertEquals("LARGE", SizeClasses.classify(d("25"), dogRule))
        assertEquals("MEDIUM", SizeClasses.classify(null, dogRule))
    }

    @Test fun `porte da ave usa o peso em kg e 100 g e medio`() {
        val bird = SizeClassRule(d("0.1"), d("0.1"), d("0.4"), d("0.4"))
        assertEquals("MEDIUM", SizeClasses.classify(d("0.1"), bird))
        assertEquals("SMALL", SizeClasses.classify(d("0.05"), bird))
    }

    @Test fun `peso adulto da raca e a media dos extremos`() {
        assertEquals(d("30.000"), SizeClasses.breedAdultWeight(d("25"), d("35")))
        assertEquals(d("7"), SizeClasses.breedAdultWeight(d("7"), null))
        assertNull(SizeClasses.breedAdultWeight(null, null))
    }

    @Test fun `parse do porte vindo da semente`() {
        val rule = SizeClassRule.parse(json("""{"basis":"X","SMALL":{"maxKg":10},"MEDIUM":{"minKg":10,"maxKg":25},"LARGE":{"minKg":25}}"""))!!
        assertEquals(d("10"), rule.smallMaxKg)
        assertEquals(d("25"), rule.largeMinKg)
        assertNull(SizeClassRule.parse(null))
    }

    // ---------------------------------------------------------------- faixas

    private fun row(age: String, size: String?) = RangeRow(UUID.randomUUID(), "R", age, size, null, d("1"), d("2"), "bpm", false)

    @Test fun `faixa do porte vence a faixa padrao`() {
        val rows = listOf(row("ADULT", null), row("ADULT", "SMALL"), row("ADULT", "LARGE"))
        assertEquals("LARGE", RangePicker.pick(rows, "LARGE")!!.sizeClass)
        assertNull(RangePicker.pick(rows, null)!!.sizeClass)
        assertNull(RangePicker.pick(listOf(row("ADULT", "SMALL")), "LARGE"))
    }

    @Test fun `jovem cai para adulto e neonato nao`() {
        assertEquals(listOf(AgeGroup.YOUNG, AgeGroup.ADULT), RangePicker.ageGroupsToTry(AgeGroup.YOUNG))
        assertEquals(listOf(AgeGroup.NEONATE), RangePicker.ageGroupsToTry(AgeGroup.NEONATE))
    }

    @Test fun `status de referencia tem limites inclusivos`() {
        assertEquals("BELOW", ReferenceRules.status(d("37.4"), d("37.5"), d("39.2")))
        assertEquals("WITHIN", ReferenceRules.status(d("37.5"), d("37.5"), d("39.2")))
        assertEquals("WITHIN", ReferenceRules.status(d("39.2"), d("37.5"), d("39.2")))
        assertEquals("ABOVE", ReferenceRules.status(d("39.3"), d("37.5"), d("39.2")))
        assertEquals("WITHIN", ReferenceRules.status(d("500"), d("1"), null))
    }

    // ---------------------------------------------------------------- pressão arterial

    @Test fun `pressao descarta a primeira leitura quando ha duas ou mais`() {
        assertEquals(0, d("150").compareTo(MeasurementRules.meanSystolic(listOf(d("200"), d("140"), d("160")))))
        assertEquals(0, d("140").compareTo(MeasurementRules.meanSystolic(listOf(d("140")))))
        assertEquals(0, d("150").compareTo(MeasurementRules.meanSystolic(listOf(d("140"), d("160")), discardFirst = false)))
        assertNull(MeasurementRules.meanSystolic(emptyList()))
    }

    @Test fun `valores limitados da pressao apontam o caminho de cada leitura`() {
        val details = json("""{"readings":[{"systolic":500,"diastolic":80},{"systolic":150,"mean":100}],"site":"LIMB","diastolic":70}""")
        val values = MeasurementRules.limitedValues("BLOOD_PRESSURE", null, details)
        assertTrue(values.any { it.quantity == "SYSTOLIC_BP" && it.field == "details.readings[0].systolic" })
        assertTrue(values.any { it.quantity == "DIASTOLIC_BP" && it.field == "details.readings[0].diastolic" })
        assertTrue(values.any { it.quantity == "MEAN_BP" && it.field == "details.readings[1].mean" })
        assertTrue(values.any { it.quantity == "DIASTOLIC_BP" && it.field == "details.diastolic" })
    }

    @Test fun `temperatura ambiente e TPC da hidratacao tambem tem limite`() {
        val t = MeasurementRules.limitedValues("TEMPERATURE", d("39"), json("""{"ambientTemperatureC":99}"""))
        assertTrue(t.any { it.quantity == "AMBIENT_TEMPERATURE" && it.field == "details.ambientTemperatureC" })
        val h = MeasurementRules.limitedValues("HYDRATION", d("6"), json("""{"crtSeconds":20}"""))
        assertTrue(h.any { it.quantity == "CRT" && it.field == "details.crtSeconds" })
        assertTrue(h.any { it.quantity == "HYDRATION_PERCENT" })
    }

    // ---------------------------------------------------------------- formato

    @Test fun `formato exige unidade SI e metodo da via`() {
        val e = MeasurementRules.validateFormat("TEMPERATURE", d("39"), "F", null, null)
        assertTrue(e.any { it.field == "unit" && it.code == "INVALID_VALUE" })
        assertTrue(e.any { it.field == "method" && it.code == "REQUIRED" })
        assertTrue(MeasurementRules.validateFormat("TEMPERATURE", d("39"), "degC", "RECTAL", null).isEmpty())
        assertTrue(MeasurementRules.validateFormat("TEMPERATURE", d("39"), "degC", "XYZ", null).any { it.code == "INVALID_VALUE" })
    }

    @Test fun `tipo sem metodo recusa metodo e valor e obrigatorio fora da pressao`() {
        assertTrue(MeasurementRules.validateFormat("CRT", d("2"), "s", "SCALE", null).any { it.field == "method" })
        assertTrue(MeasurementRules.validateFormat("HEART_RATE", null, "bpm", null, null).any { it.field == "numericValue" })
    }

    @Test fun `pressao exige leituras e local`() {
        val e = MeasurementRules.validateFormat("BLOOD_PRESSURE", null, "mmHg", null, json("""{"readings":[{"diastolic":80}]}"""))
        assertTrue(e.any { it.field == "details.readings[0].systolic" })
        assertTrue(e.any { it.field == "details.site" })
        assertTrue(MeasurementRules.validateFormat("BLOOD_PRESSURE", null, "mmHg", "DOPPLER", json("""{"readings":[{"systolic":150}],"site":"LIMB"}""")).isEmpty())
    }

    @Test fun `details recusa chave desconhecida e enum invalido`() {
        val e = MeasurementRules.validateFormat("RESPIRATORY_RATE", d("20"), "mpm", null, json("""{"respiratoryPattern":"WEIRD","foo":1}"""))
        assertTrue(e.any { it.field == "details.respiratoryPattern" })
        assertTrue(e.any { it.field == "details.foo" && it.code == "UNKNOWN_FIELD" })
    }

    @Test fun `hidratacao aceita sinais nao avaliados mas valida o tipo dos informados`() {
        assertTrue(MeasurementRules.validateFormat("HYDRATION", d("6"), "percent", null, json("""{}""")).isEmpty())
        assertTrue(MeasurementRules.validateFormat("HYDRATION", d("0"), "percent", null, json("""{"skinTurgor":null,"mucousMembranes":null,"enophthalmos":null}""")).isEmpty())
        assertTrue(MeasurementRules.validateFormat("HYDRATION", d("6"), "percent", null, json("""{"crtSeconds":2.5,"enophthalmos":true}""")).isEmpty())
        val e = MeasurementRules.validateFormat("HYDRATION", d("6"), "percent", null, json("""{"skinTurgor":"WEIRD","enophthalmos":"sim"}"""))
        assertTrue(e.any { it.field == "details.skinTurgor" && it.code == "INVALID_VALUE" })
        assertTrue(e.any { it.field == "details.enophthalmos" && it.code == "INVALID_FORMAT" })
    }

    @Test fun `pesagem por formula exige codigo e medidas`() {
        val e = MeasurementRules.validateFormat("WEIGHT", d("400"), "kg", "FORMULA", json("""{}"""))
        assertTrue(e.any { it.field == "details.weightFormulaCode" })
        assertTrue(e.any { it.field == "details.inputs.HEART_GIRTH" })
    }

    // ---------------------------------------------------------------- ECC

    private val scale = BcsScaleRow(UUID.randomUUID(), "DOG_1_9", d("1"), d("9"), d("1"), d("4"), d("5"), false)

    @Test fun `ECC valida faixa e passo da escala`() {
        assertTrue(BcsRules.outOfRange(d("10"), scale))
        assertFalse(BcsRules.outOfRange(d("9"), scale))
        assertTrue(BcsRules.offStep(d("4.5"), scale))
        assertFalse(BcsRules.offStep(d("4"), scale))
        val quarter = scale.copy(min = d("1"), max = d("5"), step = d("0.25"))
        assertFalse(BcsRules.offStep(d("3.75"), quarter))
        assertTrue(BcsRules.offStep(d("3.8"), quarter))
    }

    // ---------------------------------------------------------------- hidratação

    private val refs = listOf(
        HydrationRef("HYD-01", d("0"), d("5"), json("""{"mucousMembranes":"MOIST","skinTurgor":"NORMAL","crtMaxSeconds":2,"enophthalmos":false}""")),
        HydrationRef("HYD-02", d("5"), d("6"), json("""{"mucousMembranes":"TACKY","skinTurgor":"NORMAL"}""")),
        HydrationRef("HYD-03", d("6"), d("8"), json("""{"skinTurgor":"DECREASED","crtMinSeconds":2,"crtMaxSeconds":3}""")),
        HydrationRef("HYD-04", d("8"), d("10"), json("""{"skinTurgor":"MARKEDLY_DECREASED","enophthalmos":true,"mucousMembranes":"DRY"}""")),
        HydrationRef("HYD-05", d("10"), d("12"), json("""{"skinTurgor":"MARKEDLY_DECREASED","enophthalmos":true,"crtMinSeconds":3.01}""")),
        HydrationRef("HYD-06", d("12"), d("15"), null),
    )

    private fun signs(turgor: String? = null, mucous: String? = null, enoph: Boolean? = null, crt: String? = null) =
        HydrationSigns(turgor, mucous, enoph, crt?.let { d(it) })

    @Test fun `hidratacao sugere a faixa pelos sinais e nunca o choque`() {
        assertEquals("HYD-01", HydrationRules.suggest(signs("NORMAL", "MOIST", false, "1.5"), refs)!!.code)
        assertEquals("HYD-02", HydrationRules.suggest(signs("NORMAL", "TACKY"), refs)!!.code)
        assertEquals("HYD-03", HydrationRules.suggest(signs("DECREASED", "TACKY", false, "2.5"), refs)!!.code)
        assertEquals("HYD-04", HydrationRules.suggest(signs("MARKEDLY_DECREASED", "DRY", true), refs)!!.code)
        assertEquals("HYD-05", HydrationRules.suggest(signs("MARKEDLY_DECREASED", "DRY", true, "3.5"), refs)!!.code)
        assertNotNull(refs.last().minPercent)
        assertTrue(refs.filter { it.rule == null }.none { r -> HydrationRules.suggest(signs("NORMAL", "MOIST", false), refs)?.code == r.code })
    }

    @Test fun `sinal nao avaliado nunca casa uma faixa`() {
        // nenhum sinal avaliado: sem sugestão (antes casava a faixa de menor critério)
        assertNull(HydrationRules.suggest(signs(), refs))
        // mucosas pegajosas sem turgor avaliado não bastam para HYD-02 (exige turgor normal)
        assertNull(HydrationRules.suggest(signs(mucous = "TACKY"), refs))
        // turgor normal e mucosas úmidas sem enoftalmia avaliada: HYD-01 exige enoftalmia = falso
        assertNull(HydrationRules.suggest(signs("NORMAL", "MOIST", null, "1.5"), refs))
    }

    @Test fun `faixa que exige TPC nunca e sugerida sem TPC medido`() {
        // R-07: antes caía em HYD-03/HYD-05 (10–12%, CRITICAL) sem TPC
        assertNull(HydrationRules.suggest(signs("DECREASED", "TACKY", false), refs))
        assertNull(HydrationRules.suggest(signs("NORMAL", "MOIST", false), refs)) // HYD-01 tem critério de TPC (≤ 2 s)
        assertEquals("HYD-04", HydrationRules.suggest(signs("MARKEDLY_DECREASED", "DRY", true), refs)!!.code)
        // turgor muito diminuído, enoftalmia e mucosas pegajosas, sem TPC: nada casa (HYD-04 exige mucosas secas, HYD-05 exige TPC)
        assertNull(HydrationRules.suggest(signs("MARKEDLY_DECREASED", "TACKY", true), refs))
    }

    @Test fun `percentual sugerido e zero abaixo de 5 e o ponto medio nas demais faixas`() {
        assertEquals(0, d("0").compareTo(HydrationRules.suggestedPercent(refs[0])))
        assertEquals(0, d("5.5").compareTo(HydrationRules.suggestedPercent(refs[1])))
        assertEquals(0, d("7").compareTo(HydrationRules.suggestedPercent(refs[2])))
        assertEquals(0, d("9").compareTo(HydrationRules.suggestedPercent(refs[3])))
        assertEquals(0, d("11").compareTo(HydrationRules.suggestedPercent(refs[4])))
        assertEquals(0, d("13.5").compareTo(HydrationRules.suggestedPercent(refs[5])))
    }

    @Test fun `deficit e peso vezes percentual vezes 10 e nao existe com percentual zero`() {
        assertEquals(d("1500"), HydrationRules.deficitMl(d("25"), d("6")))
        assertNull(HydrationRules.deficitMl(null, d("6")))
        assertNull(HydrationRules.deficitMl(d("20"), d("0")))
        assertNull(HydrationRules.deficitMl(d("20"), null))
    }

    // ---------------------------------------------------------------- sugestão do limite rígido (REV-04)

    private fun weightLimit(max: String, min: String = "0.05") = HardLimitRow("HL-WEIGHT", d(min), false, d(max), "kg", listOf(10, 100, 1000), "WEIGHT")

    @Test fun `peso de ave digitado com virgula errada sugere a pesagem anterior mais proxima com 3 casas`() {
        val bird = weightLimit("3.0", "0.001")
        // 4,5 kg → 0,450 (÷10) com pesagem anterior de 0,46 kg
        assertEquals(d("0.450"), HardLimitRules.suggestion(d("4.5"), bird, d("0.46")))
        assertEquals(d("0.450"), HardLimitRules.check("numericValue", d("4.5"), bird, "aves", d("0.46"))!!.suggestion)
    }

    @Test fun `gramas digitadas no campo de kg sugerem dividir por 1000`() {
        val bird = weightLimit("3.0", "0.001")
        assertEquals(d("0.035"), HardLimitRules.suggestion(d("35"), bird, d("0.034")))
    }

    @Test fun `peso escolhe o divisor mais proximo da pesagem anterior e nao o primeiro que cabe`() {
        val dog = weightLimit("130")
        // 1234: ÷10 = 123,4 também cabe no limite do cão, mas 12,34 é o que está perto dos 12,5 anteriores
        assertEquals(d("12.340"), HardLimitRules.suggestion(d("1234"), dog, d("12.5")))
    }

    @Test fun `peso sem pesagem anterior ou fora de 30 por cento nao tem sugestao`() {
        val dog = weightLimit("130")
        assertNull(HardLimitRules.suggestion(d("1234"), dog, null))
        assertNull(HardLimitRules.suggestion(d("1234"), dog, d("30"))) // 12,34 está 59% abaixo de 30
        assertNull(HardLimitRules.suggestion(d("1234"), dog, d("0")))
        assertNull(HardLimitRules.check("numericValue", d("1234"), dog, "cães")!!.suggestion)
    }

    @Test fun `FC e FR sugerem numero inteiro e temperatura e TPC uma casa`() {
        val hr = HardLimitRow("HL-HR", d("10"), false, d("400"), "bpm", listOf(10), "HEART_RATE")
        assertEquals(d("125"), HardLimitRules.suggestion(d("1250"), hr))
        assertEquals(0, HardLimitRules.suggestion(d("1255"), hr)!!.scale())
        val crt = HardLimitRow("HL-CRT", d("0"), false, d("15"), "s", listOf(10), "CRT")
        assertEquals(d("2.5"), HardLimitRules.suggestion(d("25"), crt))
        val temp = HardLimitRow("HL-T", d("30"), false, d("45"), "degC", listOf(10), "TEMPERATURE")
        assertEquals(d("39.8"), HardLimitRules.suggestion(d("398"), temp))
    }

    // ---------------------------------------------------------------- tempo e anamnese

    private val sections = json(
        """[{"code":"COMPLAINT","title":"Queixa","fields":[
            {"code":"REASON","type":"SELECT","options":["Retorno","Vacinação"],"required":true},
            {"code":"SIGNS","type":"MULTISELECT","options":["Apatia","Tosse"]},
            {"code":"NOTE","type":"TEXT"},{"code":"MEALS","type":"NUMBER"},{"code":"ON_MED","type":"BOOLEAN"}]}]""",
    )

    @Test fun `anamnese valida opcoes tipos e obrigatorios`() {
        assertTrue(AnamnesisRules.validate(sections, json("""{"COMPLAINT":{"REASON":"Retorno","SIGNS":["Tosse"],"NOTE":"x","MEALS":2,"ON_MED":true}}""")).isEmpty())
        val e = AnamnesisRules.validate(sections, json("""{"COMPLAINT":{"REASON":"Outra","SIGNS":["X"],"NOTE":1,"MEALS":"2","ON_MED":"s","GHOST":1},"OTHER":{}}"""))
        val paths = e.map { it.field }
        assertTrue("answers.COMPLAINT.REASON" in paths && "answers.COMPLAINT.SIGNS" in paths && "answers.COMPLAINT.NOTE" in paths)
        assertTrue("answers.COMPLAINT.MEALS" in paths && "answers.COMPLAINT.ON_MED" in paths && "answers.COMPLAINT.GHOST" in paths && "answers.OTHER" in paths)
        val missing = AnamnesisRules.validate(sections, json("""{}"""))
        assertEquals("REQUIRED", missing.single().code)
    }

    @Test fun `formatacao pt-BR de numeros e unidades`() {
        assertEquals("39,8", Pt.number(d("39.800")))
        assertEquals("130", Pt.number(d("130.000")))
        assertEquals(" °C", Pt.unit("degC"))
        assertEquals("%", Pt.unit("percent"))
        assertEquals("", Pt.unit("score"))
        assertEquals(" bpm", Pt.unit("bpm"))
    }
}
