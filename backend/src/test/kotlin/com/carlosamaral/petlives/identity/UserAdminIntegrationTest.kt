package com.carlosamaral.petlives.identity

import com.carlosamaral.petlives.support.AbstractIntegrationTest
import com.carlosamaral.petlives.support.Resp
import java.util.UUID
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class UserAdminIntegrationTest : AbstractIntegrationTest() {
    private val admin by lazy { fx.admin() }

    private fun newVet(company: UUID, address: UUID, email: String = fx.email("vet"), id: UUID? = null): Resp0 =
        Resp0(post("/api/admin/v1/users", admin, buildMap {
            if (id != null) put("id", id.toString())
            put("name", "Veterinária Teste"); put("email", email); put("profile", "VET")
            put("companyIds", listOf(company.toString())); put("addressIds", listOf(address.toString()))
        }), email)

    private class Resp0(val r: Resp, val email: String)

    @Test
    fun `criar veterinario grava vinculos, envia e-mail de senha e permite o primeiro acesso por redefinicao`() {
        val company = fx.company(); val address = fx.address(company)
        val created = newVet(company, address)
        created.r.expect(201)
        assertEquals("VET", created.r.text("profile"))
        assertEquals(company.toString(), created.r["companies"][0]["id"].stringValue())
        assertEquals(address.toString(), created.r["addresses"][0]["id"].stringValue())
        val token = mail.lastTokenTo(created.email)
        assertNotNull(token)
        post("/api/web/v1/auth/reset-password", body = mapOf("token" to token, "newPassword" to "PrimeiraSenha123")).expect(204)
        post("/api/web/v1/auth/login", body = mapOf("email" to created.email, "password" to "PrimeiraSenha123")).expect(200)
    }

    @Test
    fun `criacao com id do cliente e idempotente`() {
        val company = fx.company(); val address = fx.address(company)
        val id = UUID.randomUUID().let { com.carlosamaral.petlives.shared.domain.Uuid7.generate() }
        val email = fx.email("idem")
        newVet(company, address, email, id).r.expect(201)
        newVet(company, address, email, id).r.expect(200)
        newVet(company, address, fx.email("outro"), id).r.expectProblem(409, "id-already-used")
    }

    @Test
    fun `regras de cardinalidade de vinculos por perfil`() {
        val company = fx.company(); val address = fx.address(company); val other = fx.company()
        fun create(body: Map<String, Any?>) = post("/api/admin/v1/users", admin, body + mapOf("name" to "Fulano de Tal", "email" to fx.email("c")))
        create(mapOf("profile" to "VET", "companyIds" to emptyList<String>(), "addressIds" to emptyList<String>())).expectProblem(422, "invalid-links")
        create(mapOf("profile" to "ADMIN", "companyIds" to listOf(company.toString()), "addressIds" to emptyList<String>())).expectProblem(422, "invalid-links")
        create(mapOf("profile" to "OBSERVER", "companyIds" to listOf(company.toString(), other.toString()), "addressIds" to listOf(address.toString()))).expectProblem(422, "invalid-links")
        // endereço de uma empresa que não está na lista
        create(mapOf("profile" to "VET", "companyIds" to listOf(other.toString()), "addressIds" to listOf(address.toString()))).expectProblem(422, "invalid-links")
        // tutor sem tutorId
        create(mapOf("profile" to "TUTOR", "companyIds" to listOf(company.toString()), "addressIds" to listOf(address.toString()))).expectProblem(422, "invalid-links")
        // administrador sem vínculos é aceito
        create(mapOf("profile" to "ADMIN", "companyIds" to emptyList<String>(), "addressIds" to emptyList<String>())).expect(201)
    }

    @Test
    fun `perfil tutor exige tutor da mesma empresa e cada tutor tem um unico usuario`() {
        val company = fx.company(); val address = fx.address(company); val other = fx.company()
        val tutor = fx.tutor(company); val foreign = fx.tutor(other)
        fun create(tutorId: UUID) = post("/api/admin/v1/users", admin, mapOf(
            "name" to "Tutor Usuário", "email" to fx.email("t"), "profile" to "TUTOR", "tutorId" to tutorId.toString(),
            "companyIds" to listOf(company.toString()), "addressIds" to listOf(address.toString()),
        ))
        create(foreign).expectProblem(422, "invalid-links")
        create(tutor).expect(201)
        create(tutor).expectProblem(422, "invalid-links")
    }

    @Test
    fun `e-mail duplicado responde 409 e perfil nao muda`() {
        val company = fx.company(); val address = fx.address(company)
        val first = newVet(company, address)
        first.r.expect(201)
        newVet(company, address, first.email.uppercase()).r.expectProblem(409, "email-already-used")
        val id = first.r.text("id")
        patch("/api/admin/v1/users/$id", admin, mapOf("baseVersion" to first.r["version"].asLong(), "profile" to "ADMIN")).expectProblem(422, "profile-immutable")
    }

    @Test
    fun `inativar usuario revoga a sessao e excluir a si mesmo e proibido`() {
        val company = fx.company(); val address = fx.address(company)
        val vet = fx.vet(listOf(company), listOf(address))
        val dto = get("/api/admin/v1/users/${vet.id}", admin).expect(200)
        patch("/api/admin/v1/users/${vet.id}", admin, mapOf("baseVersion" to dto["version"].asLong(), "status" to "INACTIVE")).expect(200)
        get("/api/web/v1/me", vet).expect(401)
        delete("/api/admin/v1/users/${admin.id}", admin).expectProblem(422, "cannot-delete-self")
        delete("/api/admin/v1/users/${vet.id}", admin).expect(204)
        get("/api/admin/v1/users/${vet.id}", admin).expect(404)
    }

    @Test
    fun `substituir vinculos e listar com filtros`() {
        val company = fx.company(); val a1 = fx.address(company); val a2 = fx.address(company)
        val vet = fx.vet(listOf(company), listOf(a1))
        val updated = put("/api/admin/v1/users/${vet.id}/links", admin, mapOf("companyIds" to listOf(company.toString()), "addressIds" to listOf(a2.toString()))).expect(200)
        assertEquals(1, updated["addresses"].size())
        assertEquals(a2.toString(), updated["addresses"][0]["id"].stringValue())
        val list = get("/api/admin/v1/users?profile=VET&companyId=$company&limit=5", admin).expect(200)
        assertTrue(list["items"].any { it["id"].stringValue() == vet.id.toString() })
        get("/api/admin/v1/users?q=${vet.email}", admin).expect(200).also { assertEquals(1, it["items"].size()) }
    }
}
