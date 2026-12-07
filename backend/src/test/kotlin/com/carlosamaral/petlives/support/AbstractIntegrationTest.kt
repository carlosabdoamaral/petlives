package com.carlosamaral.petlives.support

import org.junit.jupiter.api.Assertions.assertEquals
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc
import org.springframework.context.annotation.Import
import org.springframework.http.HttpMethod
import org.springframework.http.MediaType
import org.springframework.jdbc.core.simple.JdbcClient
import org.springframework.test.context.ActiveProfiles
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders
import tools.jackson.databind.JsonNode
import tools.jackson.databind.ObjectMapper

/** Resposta de uma chamada de teste: status, cabeçalhos e corpo JSON (ou `null` quando vazio). */
class Resp(val status: Int, val body: JsonNode?, val headers: Map<String, String>) {
    operator fun get(field: String): JsonNode = body?.get(field) ?: throw AssertionError("Campo '$field' ausente em: $body")
    fun text(field: String): String = get(field).stringValue()
    fun problem(): String = body?.get("type")?.stringValue()?.removePrefix("urn:petlives:problem:") ?: "(sem corpo)"
    fun expect(status: Int): Resp { assertEquals(status, this.status, "Esperado HTTP $status, veio ${this.status}: $body"); return this }
    fun expectProblem(status: Int, slug: String): Resp { expect(status); assertEquals(slug, problem(), "Problema inesperado: $body"); return this }
    fun errorCodes(): List<String> = body?.get("errors")?.map { it.get("code").stringValue() } ?: emptyList()
}

/**
 * Base dos testes de integração: sobe o contexto completo com Postgres 16 real (Testcontainers) e expõe um cliente
 * HTTP mínimo sobre MockMvc. NÃO use `@DirtiesContext` nem `@MockitoBean` (cada um cria um contexto novo e um
 * container novo); NÃO coloque propriedades por classe (`@TestPropertySource`, `@SpringBootTest(properties)`):
 * um contexto único é compartilhado por todas as classes. Dados: use [fx] (únicos por chamada, sem truncate).
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(PostgresTestConfig::class, TestSupportConfig::class)
abstract class AbstractIntegrationTest {
    @Autowired lateinit var mvc: MockMvc
    @Autowired lateinit var mapper: ObjectMapper
    @Autowired lateinit var fx: TestFixtures
    @Autowired lateinit var jdbc: JdbcClient
    @Autowired lateinit var mail: CapturingEmailGateway

    /**
     * [ip] = endereço do cliente. Sem ele cada chamada usa um IP próprio e único: o limite de falhas por IP (ADR-021) olha
     * a tabela `login_attempt`, que todas as classes compartilham, e um IP fixo (127.0.0.1) acumularia falhas entre testes.
     */
    fun call(method: HttpMethod, path: String, user: TestUser? = null, body: Any? = null, headers: Map<String, String> = emptyMap(), token: String? = user?.token, ip: String? = null): Resp {
        val builder = MockMvcRequestBuilders.request(method, path)
        val clientIp = ip ?: fx.freshIp()
        builder.with { it.remoteAddr = clientIp; it }
        token?.let { builder.header("Authorization", "Bearer $it") }
        headers.forEach { (k, v) -> builder.header(k, v) }
        if (body != null) builder.contentType(MediaType.APPLICATION_JSON).content(if (body is String) body else mapper.writeValueAsString(body))
        val result = mvc.perform(builder).andReturn()
        val text = result.response.contentAsString
        val hdrs = result.response.headerNames.associateWith { result.response.getHeader(it) ?: "" }
        return Resp(result.response.status, if (text.isBlank()) null else mapper.readTree(text), hdrs)
    }

    fun get(path: String, user: TestUser? = null, headers: Map<String, String> = emptyMap(), token: String? = user?.token) = call(HttpMethod.GET, path, user, headers = headers, token = token)
    fun post(path: String, user: TestUser? = null, body: Any? = emptyMap<String, Any>(), headers: Map<String, String> = emptyMap(), ip: String? = null) = call(HttpMethod.POST, path, user, body, headers, ip = ip)
    fun patch(path: String, user: TestUser? = null, body: Any? = emptyMap<String, Any>()) = call(HttpMethod.PATCH, path, user, body)
    fun put(path: String, user: TestUser? = null, body: Any? = emptyMap<String, Any>()) = call(HttpMethod.PUT, path, user, body)
    fun delete(path: String, user: TestUser? = null) = call(HttpMethod.DELETE, path, user)

    /** Conflito `DIVERGENT_CORRECTION` aberto que o servidor gravou para a versão-base (duas correções da mesma versão). */
    fun divergentConflictId(entity: String, baseVersionId: java.util.UUID): java.util.UUID =
        jdbc.sql("SELECT id FROM sync_conflict WHERE kind = 'DIVERGENT_CORRECTION' AND entity = :e AND entity_id = :b AND state = 'OPEN'")
            .param("e", entity).param("b", baseVersionId).query(java.util.UUID::class.java).single()

    /** S3 `CHOOSE_VERSION`: mantém [chosen] e preterite as outras versões concorrentes (`rejected_by_conflict_id`). */
    fun chooseVersion(admin: TestUser, entity: String, baseVersionId: java.util.UUID, chosen: java.util.UUID): Resp =
        post("/api/web/v1/sync-conflicts/${divergentConflictId(entity, baseVersionId)}/resolve", admin, mapOf("resolution" to "CHOOSE_VERSION", "chosenVersionId" to chosen.toString()))
}
