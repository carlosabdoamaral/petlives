package com.carlosamaral.petlives.organization

import com.carlosamaral.petlives.support.AbstractIntegrationTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class OrganizationIntegrationTest : AbstractIntegrationTest() {
    private val admin by lazy { fx.admin() }

    private fun newCompany(extra: Map<String, Any?> = emptyMap()) =
        post("/api/admin/v1/companies", admin, mapOf("legalName" to "Fazenda Modelo ${fx.next()}") + extra)

    private fun cnpj(): String = (10_000_000_000_000L + fx.next()).toString()

    @Test
    fun `empresa criar, ler com enderecos, editar e excluir`() {
        val created = newCompany(mapOf("tradeName" to "Modelo", "contactEmail" to "CONTATO@Modelo.com.br")).expect(201)
        assertEquals("ACTIVE", created.text("status"))
        assertEquals("contato@modelo.com.br", created.text("contactEmail"))
        val id = created.text("id")
        val addr = post("/api/admin/v1/addresses", admin, mapOf("companyId" to id, "name" to "Sede", "type" to "FARM", "city" to "Tubarão", "state" to "sc", "postalCode" to "88701-000", "latitude" to -28.47, "longitude" to -49.0)).expect(201)
        assertEquals("SC", addr.text("state"))
        val detail = get("/api/admin/v1/companies/$id", admin).expect(200)
        assertEquals(1, detail["addresses"].size())
        val patched = patch("/api/admin/v1/companies/$id", admin, mapOf("baseVersion" to detail["version"].asLong(), "tradeName" to "Modelo Agro")).expect(200)
        assertEquals("Modelo Agro", patched.text("tradeName"))
        assertTrue(patched["version"].asLong() > detail["version"].asLong())
        // empresa com endereço ativo não pode ser excluída
        delete("/api/admin/v1/companies/$id", admin).expectProblem(422, "company-has-active-addresses")
        delete("/api/admin/v1/addresses/${addr.text("id")}", admin).expect(204)
        delete("/api/admin/v1/companies/$id", admin).expect(204)
        get("/api/admin/v1/companies/$id", admin).expect(404)
    }

    @Test
    fun `documento duplicado responde 409 e CNPJ exige 14 digitos`() {
        val doc = cnpj()
        newCompany(mapOf("documentType" to "CNPJ", "documentNumber" to doc)).expect(201)
        newCompany(mapOf("documentType" to "CNPJ", "documentNumber" to doc)).expectProblem(409, "document-already-used")
        newCompany(mapOf("documentType" to "CNPJ", "documentNumber" to "123")).expectProblem(400, "validation-error")
        newCompany(mapOf("documentNumber" to "12345678000199")).expectProblem(400, "validation-error")
    }

    @Test
    fun `endereco valida UF, CEP e coordenadas`() {
        val company = newCompany().expect(201).text("id")
        fun create(extra: Map<String, Any?>) = post("/api/admin/v1/addresses", admin, mapOf("companyId" to company, "name" to "Local", "type" to "FARM", "city" to "X", "state" to "SC") + extra)
        create(mapOf("state" to "ZZ")).expectProblem(400, "validation-error")
        create(mapOf("postalCode" to "123")).expectProblem(400, "validation-error")
        create(mapOf("latitude" to 91)).expectProblem(400, "validation-error")
        create(mapOf("longitude" to -181)).expectProblem(400, "validation-error")
        create(mapOf("country" to "AR", "state" to "BUE", "postalCode" to "C1000")).expect(201)
        post("/api/admin/v1/addresses", admin, mapOf("companyId" to java.util.UUID.randomUUID().toString(), "name" to "Local", "type" to "FARM", "city" to "X", "state" to "SC")).expectProblem(400, "validation-error")
    }

    @Test
    fun `endereco com animal ativo nao pode ser excluido`() {
        val company = fx.company(); val address = fx.address(company)
        fx.animal(address)
        delete("/api/admin/v1/addresses/$address", admin).expectProblem(422, "address-has-active-animals")
    }

    @Test
    fun `edicao concorrente no mesmo campo responde 409 field-conflict, em campos diferentes aplica`() {
        val created = newCompany(mapOf("tradeName" to "Original")).expect(201)
        val id = created.text("id"); val v1 = created["version"].asLong()
        // A edita o nome fantasia (v1 -> v2)
        patch("/api/admin/v1/companies/$id", admin, mapOf("baseVersion" to v1, "tradeName" to "Edição A")).expect(200)
        // B ainda está na v1 e mexe em OUTRO campo: aplica (last-write-wins por campo)
        val ok = patch("/api/admin/v1/companies/$id", admin, mapOf("baseVersion" to v1, "contactPhone" to "(48) 3333-4444")).expect(200)
        assertEquals("Edição A", ok.text("tradeName"))
        assertEquals("(48) 3333-4444", ok.text("contactPhone"))
        // C ainda na v1 e mexe no MESMO campo com valor diferente: conflito, nada aplicado
        val conflict = patch("/api/admin/v1/companies/$id", admin, mapOf("baseVersion" to v1, "tradeName" to "Edição C", "contactPhone" to "(48) 1111-2222")).expectProblem(409, "field-conflict")
        assertEquals("FIELD_CONFLICT", conflict["errors"][0]["code"].stringValue())
        assertEquals("Edição A", conflict["errors"][0]["rejectedValue"].stringValue())
        assertEquals("(48) 3333-4444", get("/api/admin/v1/companies/$id", admin).text("contactPhone"))
        // mesmo valor que o servidor já tem não é conflito
        patch("/api/admin/v1/companies/$id", admin, mapOf("baseVersion" to v1, "tradeName" to "Edição A")).expect(200)
    }

    @Test
    fun `patch exige baseVersion e recusa campo desconhecido ou nao editavel`() {
        val company = newCompany().expect(201)
        val id = company.text("id")
        patch("/api/admin/v1/companies/$id", admin, mapOf("tradeName" to "X")).expectProblem(400, "validation-error")
        patch("/api/admin/v1/companies/$id", admin, mapOf("baseVersion" to 1, "inexistente" to "X")).expectProblem(400, "validation-error")
        val addr = post("/api/admin/v1/addresses", admin, mapOf("companyId" to id, "name" to "Local", "type" to "FARM", "city" to "X", "state" to "SC")).expect(201)
        patch("/api/admin/v1/addresses/${addr.text("id")}", admin, mapOf("baseVersion" to 1, "companyId" to java.util.UUID.randomUUID().toString())).expectProblem(400, "validation-error")
    }

    @Test
    fun `rotas administrativas bloqueiam veterinario e as do portal respeitam o escopo`() {
        val c1 = fx.company("Empresa Um ${fx.next()}"); val c2 = fx.company("Empresa Dois ${fx.next()}")
        val a1 = fx.address(c1, "Fazenda do Vale ${fx.next()}"); val a2 = fx.address(c2); val a1b = fx.address(c1)
        val vet = fx.vet(listOf(c1), listOf(a1))
        post("/api/admin/v1/companies", vet, mapOf("legalName" to "Intrusa")).expectProblem(403, "forbidden")
        val companies = get("/api/web/v1/companies", vet).expect(200)
        assertEquals(listOf(c1.toString()), companies["items"].map { it["id"].stringValue() })
        val addresses = get("/api/web/v1/addresses", vet).expect(200)
        assertEquals(listOf(a1.toString()), addresses["items"].map { it["id"].stringValue() })
        // endereço da mesma empresa mas sem vínculo e endereço de outra empresa não aparecem
        assertTrue(addresses["items"].none { it["id"].stringValue() == a1b.toString() || it["id"].stringValue() == a2.toString() })
        // admin vê tudo
        val all = get("/api/web/v1/addresses?companyId=$c2", admin).expect(200)
        assertEquals(a2.toString(), all["items"][0]["id"].stringValue())
        // vet filtrando empresa fora do escopo recebe lista vazia, não vazamento
        assertEquals(0, get("/api/web/v1/addresses?companyId=$c2", vet).expect(200)["items"].size())
    }

    @Test
    fun `paginacao por cursor percorre todas as empresas sem repetir`() {
        repeat(5) { newCompany(mapOf("tradeName" to "Pag")).expect(201) }
        val seen = HashSet<String>()
        var cursor: String? = null
        var guard = 0
        do {
            val page = get("/api/admin/v1/companies?limit=2&q=Modelo" + (cursor?.let { "&cursor=$it" } ?: ""), admin).expect(200)
            page["items"].forEach { assertTrue(seen.add(it["id"].stringValue()), "repetido") }
            cursor = page["nextCursor"]?.takeIf { !it.isNull }?.stringValue()
        } while (cursor != null && ++guard < 100)
        assertTrue(seen.size >= 5, "vistos=${seen.size}")
    }
}
