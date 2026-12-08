package com.carlosamaral.petlives.support

import com.carlosamaral.petlives.shared.security.CurrentUserLoader
import com.carlosamaral.petlives.shared.security.PetlivesAuthentication
import java.time.Instant
import java.time.temporal.ChronoUnit
import java.util.UUID
import org.junit.jupiter.api.Assertions.assertNotNull
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.security.core.context.SecurityContextHolder
import org.springframework.security.oauth2.jwt.Jwt
import tools.jackson.databind.JsonNode

/** Cenário padrão dos testes de health, reproduction, nutrition e environment: empresa, endereço, veterinário e observador. */
class ClinicalWorld(
    val company: UUID, val address: UUID, val vet: TestUser, val observer: TestUser, val admin: TestUser,
    val tutorId: UUID, val tutorUser: TestUser,
)

abstract class ClinicalModulesTestBase : AbstractIntegrationTest() {
    @Autowired lateinit var userLoader: CurrentUserLoader

    /**
     * Linha real de `sync_operation` para testes que chamam um `SyncEntityHandler` direto: no push o framework grava a
     * operação na mesma transação, e `sync_conflict.sync_operation_id` tem FK (adiada) para ela.
     */
    fun syncOperationId(userId: java.util.UUID, entity: String, entityId: java.util.UUID): java.util.UUID {
        val id = java.util.UUID.randomUUID()
        jdbc.sql(
            "INSERT INTO sync_operation (id, user_id, idempotency_key, device_id, source_device, entity, entity_id, op, status, request_hash, response) " +
                "VALUES (:id, :u, :k, 'dev-1', 'APP_ANDROID', :e, :eid, 'UPSERT', 'APPLIED', :h, CAST('{}' AS jsonb))",
        ).param("id", id).param("u", userId).param("k", java.util.UUID.randomUUID()).param("e", entity).param("eid", entityId)
            .param("h", "0".repeat(64)).update()
        return id
    }

    fun world(): ClinicalWorld {
        val company = fx.company()
        val address = fx.address(company)
        val tutorId = fx.tutor(company)
        return ClinicalWorld(
            company, address, fx.vet(listOf(company), listOf(address)), fx.observer(listOf(company), listOf(address)), fx.admin(),
            tutorId, fx.tutorUser(tutorId, listOf(company), listOf(address)),
        )
    }

    fun otherVet(): TestUser {
        val c = fx.company()
        return fx.vet(listOf(c), listOf(fx.address(c)))
    }

    fun nowMinus(minutes: Long): String = Instant.now().minus(minutes, ChronoUnit.MINUTES).truncatedTo(ChronoUnit.SECONDS).toString()
    fun nowPlus(minutes: Long): String = Instant.now().plus(minutes, ChronoUnit.MINUTES).truncatedTo(ChronoUnit.SECONDS).toString()

    /** Executa [block] com o usuário no contexto de segurança (para chamar `SyncPullSource`/`SyncEntityHandler` direto). */
    fun <T> asUser(user: TestUser, block: () -> T): T {
        val current = userLoader.loadActive(user.id)
        assertNotNull(current)
        val jwt = Jwt.withTokenValue("teste").header("alg", "none").subject(user.id.toString()).build()
        val previous = SecurityContextHolder.getContext().authentication
        SecurityContextHolder.getContext().authentication = PetlivesAuthentication(jwt, current!!)
        try {
            return block()
        } finally {
            SecurityContextHolder.getContext().authentication = previous
        }
    }

    fun JsonNode.ids(field: String = "items"): List<String> = this[field].map { it["id"].stringValue() }
}
