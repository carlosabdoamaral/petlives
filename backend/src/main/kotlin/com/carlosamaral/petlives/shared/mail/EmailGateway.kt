package com.carlosamaral.petlives.shared.mail

import com.carlosamaral.petlives.shared.config.PetlivesProperties
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.ObjectProvider
import org.springframework.beans.factory.annotation.Value
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.mail.SimpleMailMessage
import org.springframework.mail.javamail.JavaMailSender

/** Porta de envio de e-mail. Implementações: SMTP (JavaMailSender) ou no-op registrado em log, sem PII. */
interface EmailGateway {
    fun send(to: String, subject: String, text: String)
}

class SmtpEmailGateway(private val sender: JavaMailSender, private val from: String) : EmailGateway {
    private val log = LoggerFactory.getLogger(SmtpEmailGateway::class.java)

    override fun send(to: String, subject: String, text: String) {
        try {
            val message = SimpleMailMessage()
            if (from.isNotBlank()) message.from = from
            message.setTo(to)
            message.subject = subject
            message.text = text
            sender.send(message)
        } catch (e: Exception) {
            // A mensagem de erro do provedor pode conter o endereço do destinatário: registra só a classe.
            log.error("Falha ao enviar e-mail: {}", e.javaClass.name)
        }
    }
}

/** Sem SMTP configurado (MAIL_HOST vazio): não envia e registra apenas que o envio foi dispensado. */
class LoggingEmailGateway : EmailGateway {
    private val log = LoggerFactory.getLogger(LoggingEmailGateway::class.java)

    override fun send(to: String, subject: String, text: String) {
        log.info("E-mail dispensado (MAIL_HOST vazio): assunto='{}'", subject)
    }
}

@Configuration
class EmailConfig {
    @Bean
    fun emailGateway(
        @Value("\${spring.mail.host:}") host: String,
        sender: ObjectProvider<JavaMailSender>,
        props: PetlivesProperties,
    ): EmailGateway =
        if (host.isBlank()) LoggingEmailGateway() else SmtpEmailGateway(sender.getObject(), props.mailFrom)
}
