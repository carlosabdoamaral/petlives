package com.carlosamaral.petlives.shared.persistence

import java.math.BigDecimal
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import tools.jackson.databind.json.JsonMapper

class SpecParserTest {
    private val mapper = JsonMapper.builder().build()
    private val specs = listOf(
        FieldSpec("name", "name", FieldType.STRING, required = true, nullable = false, min = BigDecimal(2), max = BigDecimal(10)),
        FieldSpec("kind", "kind", FieldType.ENUM, allowed = setOf("A", "B")),
        FieldSpec("age", "age", FieldType.INTEGER, min = BigDecimal(0), max = BigDecimal(30)),
        FieldSpec("weight", "weight", FieldType.DECIMAL),
        FieldSpec("born", "born", FieldType.DATE),
        FieldSpec("owner", "owner", FieldType.UUID),
        FieldSpec("code", "code", FieldType.STRING, patchable = false),
        FieldSpec("active", "active", FieldType.BOOLEAN, nullable = false, default = true),
    )
    private fun parse(json: String, mode: ParseMode = ParseMode.CREATE) = SpecParser.parse(specs, mapper.readTree(json), mode)
    private fun codes(json: String, mode: ParseMode = ParseMode.CREATE) = parse(json, mode).errors.map { "${it.field}:${it.code}" }

    @Test fun `criacao valida aplica default e normaliza texto`() {
        val r = parse("""{"name":"  Rex  ","age":3,"weight":12.5,"born":"2024-01-31"}""")
        assertTrue(r.errors.isEmpty())
        assertEquals("Rex", r.values["name"])
        assertEquals(true, r.values["active"])
        assertEquals(3, r.values["age"])
    }

    @Test fun `obrigatorio, desconhecido e formato`() {
        assertEquals(listOf("name:REQUIRED"), codes("{}"))
        assertTrue("zzz:UNKNOWN_FIELD" in codes("""{"name":"Rex","zzz":1}"""))
        assertTrue("name:INVALID_FORMAT" in codes("""{"name":"R"}"""))
        assertTrue("name:INVALID_FORMAT" in codes("""{"name":"nome-muito-comprido"}"""))
        assertTrue("kind:INVALID_VALUE" in codes("""{"name":"Rex","kind":"C"}"""))
        assertTrue("age:OUT_OF_RANGE" in codes("""{"name":"Rex","age":31}"""))
        assertTrue("age:INVALID_FORMAT" in codes("""{"name":"Rex","age":1.5}"""))
        assertTrue("born:INVALID_FORMAT" in codes("""{"name":"Rex","born":"31/01/2024"}"""))
        assertTrue("owner:INVALID_FORMAT" in codes("""{"name":"Rex","owner":"nao-e-uuid"}"""))
    }

    @Test fun `null explicito apaga campo anulavel e e recusado em obrigatorio`() {
        val r = parse("""{"name":"Rex","age":null}""")
        assertTrue(r.values.containsKey("age") && r.values["age"] == null)
        assertTrue("name:REQUIRED" in codes("""{"name":null}"""))
        assertTrue("active:REQUIRED" in codes("""{"name":"Rex","active":null}"""))
    }

    @Test fun `texto em branco conta como ausente`() {
        assertTrue("name:REQUIRED" in codes("""{"name":"   "}"""))
        val r = parse("""{"kind":"  "}""", ParseMode.PATCH)
        assertTrue(r.values.containsKey("kind") && r.values["kind"] == null)
    }

    @Test fun `patch nao aplica default e recusa campo so de criacao`() {
        val r = parse("""{"age":4}""", ParseMode.PATCH)
        assertTrue(r.errors.isEmpty())
        assertEquals(mapOf<String, Any?>("age" to 4), r.values)
        assertEquals(listOf("code:NOT_EDITABLE"), codes("""{"code":"X"}""", ParseMode.PATCH))
    }

    @Test fun `corpo que nao e objeto e recusado`() {
        assertEquals(listOf("body:INVALID_FORMAT"), codes("[1,2]"))
    }
}
