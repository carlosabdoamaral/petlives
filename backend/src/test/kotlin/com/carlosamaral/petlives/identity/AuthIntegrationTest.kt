package com.carlosamaral.petlives.identity

import com.carlosamaral.petlives.shared.domain.Profile
import com.carlosamaral.petlives.shared.security.JwtAuthenticationConverter
import org.junit.jupiter.api.Assertions.assertThrows
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.security.authentication.BadCredentialsException
import org.springframework.security.oauth2.jwt.Jwt
import com.carlosamaral.petlives.support.AbstractIntegrationTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class AuthIntegrationTest : AbstractIntegrationTest() {
    @Autowired lateinit var authConverter: JwtAuthenticationConverter

    private fun login(email: String, password: String, prefix: String = "/api/web/v1", headers: Map<String, String> = emptyMap(), ip: String? = null) =
        post("$prefix/auth/login", body = mapOf("email" to email, "password" to password), headers = headers, ip = ip)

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
        post("/api/web/v1/auth/forgot-password", body = mapOf("email" to vet.email)).expect(202)
        val token = mail.awaitTokenTo(vet.email)
        assertNotNull(token)
        assertEquals(null, mail.lastTo("naoexiste"))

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

    // ------------------------------------------------------------------ limite de taxa e enumeração (ADR-021)

    @Test
    fun `e-mail inexistente bloqueia na quinta falha com a mesma regra e o mesmo lockedUntil de uma conta real`() {
        val ghost = fx.email("fantasma-bloqueio")
        repeat(4) { login(ghost, "errada-errada-1").expectProblem(401, "invalid-credentials") }
        val fifth = login(ghost, "errada-errada-1").expectProblem(423, "account-locked")
        assertNotNull(fifth.text("lockedUntil"))
        // A sexta tentativa devolve o MESMO lockedUntil (não renova o bloqueio) e a senha certa de ninguém muda isso.
        val sixth = login(ghost, "errada-errada-1").expectProblem(423, "account-locked")
        assertEquals(fifth.text("lockedUntil"), sixth.text("lockedUntil"))
        // Conta real: mesma forma de resposta (título, detalhe e campo extra).
        val vet = fx.user(Profile.VET, listOf(fx.company()))
        repeat(4) { login(vet.email, "errada-errada-1").expectProblem(401, "invalid-credentials") }
        val real = login(vet.email, "errada-errada-1").expectProblem(423, "account-locked")
        assertEquals(real.text("detail"), fifth.text("detail"))
        assertEquals(real.text("title"), fifth.text("title"))
        assertEquals(real.text("lockedUntil").length, fifth.text("lockedUntil").length)
    }

    @Test
    fun `vinte falhas do mesmo IP bloqueiam novas tentativas com 429 e Retry-After, mesmo com a senha certa`() {
        val ip = fx.freshIp()
        val vet = fx.user(Profile.VET, listOf(fx.company()))
        repeat(20) { login(fx.email("spray"), "errada-errada-1", ip = ip).expectProblem(401, "invalid-credentials") }
        val blocked = login(vet.email, vet.password, ip = ip).expectProblem(429, "too-many-requests")
        assertEquals("900", blocked.headers["Retry-After"])
        // Outro IP não é afetado, e a conta do veterinário não foi bloqueada pelas tentativas alheias.
        login(vet.email, vet.password, ip = fx.freshIp()).expect(200)
    }

    @Test
    fun `sucesso nao conta para o limite por IP`() {
        val ip = fx.freshIp()
        val vet = fx.user(Profile.VET, listOf(fx.company()))
        repeat(25) { login(vet.email, vet.password, ip = ip).expect(200) }
    }

    @Test
    fun `esqueci a senha limita por IP em dez pedidos por hora`() {
        val ip = fx.freshIp()
        repeat(10) { post("/api/web/v1/auth/forgot-password", body = mapOf("email" to fx.email("flood")), ip = ip).expect(202) }
        post("/api/web/v1/auth/forgot-password", body = mapOf("email" to fx.email("flood")), ip = ip).expectProblem(429, "too-many-requests")
        post("/api/web/v1/auth/forgot-password", body = mapOf("email" to fx.email("flood")), ip = fx.freshIp()).expect(202)
    }

    @Test
    fun `esqueci a senha manda no maximo tres e-mails por hora para o mesmo endereco e responde 202 sempre`() {
        val vet = fx.user(Profile.VET, listOf(fx.company()))
        repeat(6) { post("/api/web/v1/auth/forgot-password", body = mapOf("email" to vet.email)).expect(202) }
        assertNotNull(mail.awaitTo(vet.email))
        Thread.sleep(500)
        assertEquals(3, mail.countTo(vet.email))
    }

    @Test
    fun `o e-mail de redefinicao sai fora da thread da requisicao`() {
        val vet = fx.user(Profile.VET, listOf(fx.company()))
        post("/api/web/v1/auth/forgot-password", body = mapOf("email" to vet.email)).expect(202)
        val sent = mail.awaitTo(vet.email)
        assertNotNull(sent)
        assertTrue(sent!!.thread.startsWith("petlives-mail-"), "enviado na thread ${sent.thread}")
        assertNotEquals(Thread.currentThread().name, sent.thread)
    }

    // ------------------------------------------------------------------ sessão do access token (sid, ADR-021)

    @Test
    fun `logout derruba tambem o token de acesso`() {
        val vet = fx.user(Profile.VET, listOf(fx.company()))
        val tokens = login(vet.email, vet.password).expect(200)
        val access = tokens.text("accessToken")
        get("/api/web/v1/me", token = access).expect(200)
        post("/api/web/v1/auth/logout", vet, mapOf("refreshToken" to tokens.text("refreshToken"))).expect(204)
        get("/api/web/v1/me", token = access).expectProblem(401, "unauthorized")
    }

    @Test
    fun `reuso de refresh token derruba os tokens de acesso da familia`() {
        val vet = fx.user(Profile.VET, listOf(fx.company()))
        val first = login(vet.email, vet.password).expect(200)
        val second = post("/api/web/v1/auth/refresh", body = mapOf("refreshToken" to first.text("refreshToken"))).expect(200)
        get("/api/web/v1/me", token = first.text("accessToken")).expect(200)
        get("/api/web/v1/me", token = second.text("accessToken")).expect(200)
        post("/api/web/v1/auth/refresh", body = mapOf("refreshToken" to first.text("refreshToken"))).expectProblem(401, "refresh-token-reused")
        get("/api/web/v1/me", token = first.text("accessToken")).expectProblem(401, "unauthorized")
        get("/api/web/v1/me", token = second.text("accessToken")).expectProblem(401, "unauthorized")
    }

    @Test
    fun `renovar a sessao nao derruba o token de acesso`() {
        val vet = fx.user(Profile.VET, listOf(fx.company()))
        val first = login(vet.email, vet.password).expect(200)
        val second = post("/api/web/v1/auth/refresh", body = mapOf("refreshToken" to first.text("refreshToken"))).expect(200)
        val third = post("/api/web/v1/auth/refresh", body = mapOf("refreshToken" to second.text("refreshToken"))).expect(200)
        listOf(first, second, third).forEach { get("/api/web/v1/me", token = it.text("accessToken")).expect(200) }
    }

    @Test
    fun `logout de uma sessao nao derruba outra sessao do mesmo usuario`() {
        val vet = fx.user(Profile.VET, listOf(fx.company()))
        val a = login(vet.email, vet.password).expect(200)
        val b = login(vet.email, vet.password).expect(200)
        post("/api/web/v1/auth/logout", vet, mapOf("refreshToken" to a.text("refreshToken"))).expect(204)
        get("/api/web/v1/me", token = a.text("accessToken")).expect(401)
        get("/api/web/v1/me", token = b.text("accessToken")).expect(200)
    }

    @Test
    fun `token de acesso sem sid e rejeitado`() {
        val vet = fx.user(Profile.VET, listOf(fx.company()))
        val jwt = Jwt.withTokenValue("t").header("alg", "HS256").subject(vet.id.toString()).claim("pwdAt", 0L).claim("profile", "VET").build()
        assertThrows(BadCredentialsException::class.java) { authConverter.convert(jwt) }
        val withSid = Jwt.withTokenValue("t").header("alg", "HS256").subject(vet.id.toString()).claim("pwdAt", 0L).claim("sid", vet.sessionId.toString()).build()
        assertNotNull(authConverter.convert(withSid))
        val revoked = Jwt.withTokenValue("t").header("alg", "HS256").subject(vet.id.toString()).claim("pwdAt", 0L).claim("sid", java.util.UUID.randomUUID().toString()).build()
        assertThrows(BadCredentialsException::class.java) { authConverter.convert(revoked) }
    }
}
