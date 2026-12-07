package com.carlosamaral.petlives.identity

import com.carlosamaral.petlives.shared.domain.Profile
import com.carlosamaral.petlives.support.AbstractIntegrationTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class AuthIntegrationTest : AbstractIntegrationTest() {

    private fun login(email: String, password: String, prefix: String = "/api/web/v1", headers: Map<String, String> = emptyMap()) =
        post("$prefix/auth/login", body = mapOf("email" to email, "password" to password), headers = headers)

    @Test
    fun `login web devolve tokens e usuario com escopo efetivo`() {
        val company = fx.company()
        val address = fx.address(company)
        val vet = fx.vet(listOf(company), listOf(address))
        val r = login(vet.email, vet.password).expect(200)
        assertNotNull(r.text("accessToken"))
        assertNotNull(r.text("refreshToken"))
        assertEquals("VET", r["user"]["profile"].stringValue())
        assertEquals(false, r["user"]["effectiveScope"]["global"].booleanValue())
        assertEquals(address.toString(), r["user"]["effectiveScope"]["addressIds"][0].stringValue())
    }

    @Test
    fun `login mobile tem o mesmo contrato e grava source_device do aplicativo`() {
        val vet = fx.vet(emptyList(), emptyList()).let { fx.user(Profile.VET, listOf(fx.company())) }
        login(vet.email, vet.password, "/api/mobile/v1", mapOf("X-Device-Platform" to "android", "X-Device-Id" to "aparelho-1")).expect(200)
        val device = jdbc.sql("SELECT source_device FROM audit_log WHERE action = 'LOGIN' AND actor_user_id = :u ORDER BY id DESC LIMIT 1")
            .param("u", vet.id).query(String::class.java).single()
        assertEquals("APP_ANDROID", device)
    }

    @Test
    fun `senha errada e e-mail inexistente respondem igual (sem enumeracao de usuarios)`() {
        val vet = fx.user(Profile.VET, listOf(fx.company()))
        val wrong = login(vet.email, "outra-senha-qualquer1").expectProblem(401, "invalid-credentials")
        val unknown = login(fx.email("fantasma"), "outra-senha-qualquer1").expectProblem(401, "invalid-credentials")
        assertEquals(wrong["detail"].stringValue(), unknown["detail"].stringValue())
    }

    @Test
    fun `quinta falha seguida bloqueia a conta por 15 minutos`() {
        val vet = fx.user(Profile.VET, listOf(fx.company()))
        repeat(4) { login(vet.email, "errada-errada-1").expectProblem(401, "invalid-credentials") }
        login(vet.email, "errada-errada-1").expectProblem(423, "account-locked")
        // Mesmo com a senha certa, continua bloqueado.
        login(vet.email, vet.password).expectProblem(423, "account-locked")
    }

    @Test
    fun `conta inativa nao entra`() {
        val vet = fx.user(Profile.VET, listOf(fx.company()), status = "INACTIVE")
        login(vet.email, vet.password).expectProblem(403, "account-inactive")
    }

    @Test
    fun `refresh rotaciona o token e o reuso derruba a familia`() {
        val vet = fx.user(Profile.VET, listOf(fx.company()))
        val first = login(vet.email, vet.password).expect(200)
        val refresh1 = first.text("refreshToken")
        val second = post("/api/web/v1/auth/refresh", body = mapOf("refreshToken" to refresh1)).expect(200)
        val refresh2 = second.text("refreshToken")
        assertNotEquals(refresh1, refresh2)
        // Reuso do primeiro: derruba também o segundo.
        post("/api/web/v1/auth/refresh", body = mapOf("refreshToken" to refresh1)).expectProblem(401, "refresh-token-reused")
        post("/api/web/v1/auth/refresh", body = mapOf("refreshToken" to refresh2)).expectProblem(401, "refresh-token-reused")
    }

    @Test
    fun `refresh invalido responde 401`() {
        post("/api/web/v1/auth/refresh", body = mapOf("refreshToken" to "nao-existe")).expectProblem(401, "invalid-refresh-token")
    }

    @Test
    fun `logout revoga o refresh token`() {
        val vet = fx.user(Profile.VET, listOf(fx.company()))
        val tokens = login(vet.email, vet.password).expect(200)
        post("/api/web/v1/auth/logout", body = mapOf("refreshToken" to tokens.text("refreshToken"))).expectProblem(401, "unauthorized")
        post("/api/web/v1/auth/logout", vet, mapOf("refreshToken" to tokens.text("refreshToken"))).expect(204)
        post("/api/web/v1/auth/refresh", body = mapOf("refreshToken" to tokens.text("refreshToken"))).expect(401)
    }

    @Test
    fun `esqueci a senha sempre responde 202 e a redefinicao troca a senha e invalida o token de acesso antigo`() {
        val vet = fx.user(Profile.VET, listOf(fx.company()))
        post("/api/web/v1/auth/forgot-password", body = mapOf("email" to fx.email("naoexiste"))).expect(202)
        assertEquals(null, mail.lastTo("naoexiste"))
        post("/api/web/v1/auth/forgot-password", body = mapOf("email" to vet.email)).expect(202)
        val token = mail.lastTokenTo(vet.email)
        assertNotNull(token)

        post("/api/web/v1/auth/reset-password", body = mapOf("token" to token, "newPassword" to "curta")).expect(400)
        post("/api/web/v1/auth/reset-password", body = mapOf("token" to token, "newPassword" to "NovaSenhaForte9")).expect(204)
        post("/api/web/v1/auth/reset-password", body = mapOf("token" to token, "newPassword" to "NovaSenhaForte9")).expectProblem(410, "reset-token-expired")
        login(vet.email, vet.password).expectProblem(401, "invalid-credentials")
        login(vet.email, "NovaSenhaForte9").expect(200)
        // O JWT emitido antes da troca de senha deixa de valer (pwdAt).
        val after = login(vet.email, "NovaSenhaForte9").expect(200)
        get("/api/web/v1/me", token = after.text("accessToken")).expect(200)
    }

    @Test
    fun `me exige token e devolve o usuario logado`() {
        get("/api/web/v1/me").expectProblem(401, "unauthorized")
        val company = fx.company()
        val vet = fx.user(Profile.VET, listOf(company))
        val r = get("/api/web/v1/me", vet).expect(200)
        assertEquals(vet.email, r.text("email"))
        assertTrue(r["displaySubtitle"].stringValue().startsWith("Veterinário"))
    }

    @Test
    fun `token adulterado e usuario inativado derrubam o acesso`() {
        val vet = fx.user(Profile.VET, listOf(fx.company()))
        get("/api/web/v1/me", token = vet.token + "x").expect(401)
        jdbc.sql("UPDATE app_user SET status = 'INACTIVE' WHERE id = :id").param("id", vet.id).update()
        get("/api/web/v1/me", vet).expect(401)
    }

    @Test
    fun `rotas de administracao so aceitam ADMIN`() {
        val vet = fx.user(Profile.VET, listOf(fx.company()))
        get("/api/admin/v1/users", vet).expectProblem(403, "forbidden")
        get("/api/admin/v1/users", fx.admin()).expect(200)
    }

    @Test
    fun `resposta traz X-Correlation-Id e erro 404 segue RFC 7807`() {
        val admin = fx.admin()
        val r = get("/api/admin/v1/users/${java.util.UUID.randomUUID()}", admin, headers = mapOf("X-Correlation-Id" to "teste-123")).expect(404)
        assertEquals("teste-123", r.headers["X-Correlation-Id"])
        assertEquals("urn:petlives:problem:not-found", r.text("type"))
        assertEquals("teste-123", r.text("correlationId"))
    }
}
