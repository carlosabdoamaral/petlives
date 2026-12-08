package com.carlosamaral.petlives.support

import com.carlosamaral.petlives.shared.mail.EmailGateway
import java.util.concurrent.CopyOnWriteArrayList
import org.springframework.boot.test.context.TestConfiguration
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Primary

/** E-mail capturado pelos testes (substitui o gateway real; nenhum envio acontece). */
data class SentMail(val to: String, val subject: String, val text: String, val thread: String = Thread.currentThread().name)

class CapturingEmailGateway : EmailGateway {
    private val sent = CopyOnWriteArrayList<SentMail>()
    override fun send(to: String, subject: String, text: String) { sent += SentMail(to, subject, text) }

    /** Último e-mail enviado ao endereço, ou nulo. */
    fun lastTo(address: String): SentMail? = sent.lastOrNull { it.to.equals(address, ignoreCase = true) }

    fun countTo(address: String): Int = sent.count { it.to.equals(address, ignoreCase = true) }

    /** O envio de "esqueci a senha" é assíncrono: espera o e-mail chegar (ou `null` ao fim do prazo). */
    fun awaitTo(address: String, timeoutMs: Long = 5000): SentMail? {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            lastTo(address)?.let { return it }
            Thread.sleep(20)
        }
        return null
    }

    fun awaitTokenTo(address: String, timeoutMs: Long = 5000): String? =
        awaitTo(address, timeoutMs)?.text?.let { Regex("token=([A-Za-z0-9_-]+)").find(it)?.groupValues?.get(1) }

    /** Extrai o token do link `...?token=XYZ` do último e-mail ao endereço. */
    fun lastTokenTo(address: String): String? =
        lastTo(address)?.text?.let { Regex("token=([A-Za-z0-9_-]+)").find(it)?.groupValues?.get(1) }
}

@TestConfiguration(proxyBeanMethods = false)
class TestSupportConfig {
    @Bean
    @Primary
    fun capturingEmailGateway(): CapturingEmailGateway = CapturingEmailGateway()

    @Bean
    fun testFixtures(jdbc: org.springframework.jdbc.core.simple.JdbcClient, encoder: org.springframework.security.crypto.password.PasswordEncoder,
                     jwt: com.carlosamaral.petlives.shared.security.JwtService): TestFixtures = TestFixtures(jdbc, encoder, jwt)
}
