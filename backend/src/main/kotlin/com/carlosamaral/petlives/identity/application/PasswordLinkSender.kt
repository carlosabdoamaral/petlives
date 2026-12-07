package com.carlosamaral.petlives.identity.application

import com.carlosamaral.petlives.shared.config.PetlivesProperties
import com.carlosamaral.petlives.shared.domain.Uuid7
import com.carlosamaral.petlives.shared.mail.EmailGateway
import com.carlosamaral.petlives.shared.security.Pseudonymizer
import jakarta.annotation.PreDestroy
import java.security.SecureRandom
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.util.Base64
import java.util.UUID
import java.util.concurrent.RejectedExecutionException
import java.util.concurrent.ThreadPoolExecutor
import org.slf4j.LoggerFactory
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor
import org.springframework.stereotype.Component

/**
 * Cria o token de redefinição (1 h) e envia o link por e-mail.
 *
 * [send] é síncrono (criação de usuário, U3). [requestAsync] atende o "esqueci a senha" (A4): a busca do usuário, o token e o
 * envio SMTP rodam num executor próprio, e a requisição HTTP volta com o mesmo trabalho para e-mail existente ou não, então
 * o tempo de resposta não revela se a conta existe (revisão de segurança, achado 2d). O executor não é um bean para não
 * desligar o `applicationTaskExecutor` do Spring Boot. Fila cheia descarta o pedido (registrado só com a classe do erro).
 */
@Component
class PasswordLinkSender(
    private val users: AuthUserRepository,
    private val tokens: TokenRepository,
    private val mail: EmailGateway,
    private val props: PetlivesProperties,
    private val clock: Clock,
) {
    private val log = LoggerFactory.getLogger(PasswordLinkSender::class.java)
    private val random = SecureRandom()

    private val executor = ThreadPoolTaskExecutor().apply {
        corePoolSize = 2
        maxPoolSize = 2
        queueCapacity = 200
        setThreadNamePrefix(THREAD_PREFIX)
        setRejectedExecutionHandler(ThreadPoolExecutor.AbortPolicy())
        setWaitForTasksToCompleteOnShutdown(true)
        setAwaitTerminationSeconds(10)
        initialize()
    }

    @PreDestroy
    fun shutdown() = executor.shutdown()

    fun send(userId: UUID, email: String, subject: String, intro: String) {
        val now = Instant.now(clock)
        val token = newOpaqueToken()
        tokens.insertReset(Uuid7.generate(), userId, Pseudonymizer.sha256Hex(token), now.plus(RESET_VALIDITY), now)
        val link = "${props.appUrl.trimEnd('/')}/redefinir-senha?token=$token"
        mail.send(email, subject, "$intro\n\nAbra o link para definir uma nova senha (válido por 1 hora):\n$link\n\nSe você não pediu isso, ignore esta mensagem.")
    }

    /** Enfileira o pedido de redefinição para [email] (já normalizado). Nunca lança e nunca espera o SMTP. */
    fun requestAsync(email: String) {
        try {
            executor.execute {
                try {
                    val user = users.findByEmail(email)
                    if (user != null && user.status == "ACTIVE") {
                        send(user.id, user.email, "PetLives: redefinição de senha", "Recebemos um pedido para redefinir sua senha no PetLives.")
                    }
                } catch (e: Exception) {
                    log.error("Falha ao processar a recuperação de senha: {}", e.javaClass.name)
                }
            }
        } catch (e: RejectedExecutionException) {
            log.warn("Fila de recuperação de senha cheia: pedido descartado")
        }
    }

    private fun newOpaqueToken(): String {
        val bytes = ByteArray(32)
        random.nextBytes(bytes)
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)
    }

    companion object {
        const val THREAD_PREFIX = "petlives-mail-"
        val RESET_VALIDITY: Duration = Duration.ofHours(1)
    }
}
