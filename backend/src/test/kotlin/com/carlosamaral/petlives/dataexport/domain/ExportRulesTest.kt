package com.carlosamaral.petlives.dataexport.domain

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import tools.jackson.databind.ObjectMapper

class ExportRulesTest {
    private val mapper = ObjectMapper()
    private val hasher: (String) -> String = { "H($it)" }
    private fun spec(name: String) = ExportRules.tables.first { it.table == name }

    @Test
    fun `tutor sai sem dados pessoais e com o id pseudonimizado`() {
        val row = mapper.readTree(
            """{"id":"t1","name":"Maria","phone":"4899","email":"m@x.com","company_id":"c1","created_by":"u1","field_versions":{"name":{"by":"u1"}},"server_txid":"1","server_seq":10,"anonymized_at":null}""",
        )
        val out = ExportRules.transform(spec("tutor"), row, mapper, hasher)
        assertEquals("H(t1)", out.get("id").stringValue())
        assertEquals("H(u1)", out.get("created_by").stringValue())
        assertEquals("c1", out.get("company_id").stringValue())
        listOf("name", "phone", "email", "field_versions", "server_txid").forEach { assertFalse(out.has(it), it) }
        assertEquals(10, out.get("server_seq").asInt())
    }

    @Test
    fun `animal perde nome e referencias externas e faz hash do tutor`() {
        val row = mapper.readTree("""{"id":"a1","name":"Rex","tutor_id":"t1","mother_external_name":"Mae","sex":"MALE"}""")
        val out = ExportRules.transform(spec("animal"), row, mapper, hasher)
        assertEquals("a1", out.get("id").stringValue())
        assertEquals("H(t1)", out.get("tutor_id").stringValue())
        assertFalse(out.has("name") || out.has("mother_external_name"))
        assertEquals("MALE", out.get("sex").stringValue())
    }

    @Test
    fun `endereco arredonda coordenadas e remove logradouro`() {
        val row = mapper.readTree("""{"id":"d1","name":"Fazenda","street":"Rua X","postal_code":"88000000","latitude":-28.4667123,"longitude":-49.0123456,"city":"Tubarao"}""")
        val out = ExportRules.transform(spec("address"), row, mapper, hasher)
        assertEquals("-28.47", out.get("latitude").decimalValue().toPlainString())
        assertEquals("-49.01", out.get("longitude").decimalValue().toPlainString())
        assertTrue(listOf("name", "street", "postal_code").none { out.has(it) })
        assertEquals("Tubarao", out.get("city").stringValue())
    }

    @Test
    fun `texto livre de observacao nunca sai`() {
        val row = mapper.readTree("""{"id":"m1","notes":"fulano disse","correction_reason":"x","value":3.2}""")
        val out = ExportRules.transform(ExportTable("measurement"), row, mapper, hasher)
        assertFalse(out.has("notes") || out.has("correction_reason"))
        assertTrue(out.has("value"))
    }
}
