package com.carlosamaral.petlives.shared.config

import java.net.URI
import org.springframework.beans.factory.config.BeanFactoryPostProcessor
import org.springframework.beans.factory.config.ConfigurableListableBeanFactory
import org.springframework.context.EnvironmentAware
import org.springframework.core.env.Environment
import org.springframework.stereotype.Component

/**
 * Recusa a subida quando o contexto Liquibase `dev` está ativo e `petlives.app-url` não aponta para a máquina local.
 * O contexto `dev` cria o ADMIN `admin@petlives.local` com senha pública (migração 905); em homologação ou produção
 * isso é uma conta global aberta (revisão de segurança, achado 5). Sem Spring: a regra fica em [check].
 */
object DevContextRules {
    private val LOCAL_HOSTS = setOf("localhost", "127.0.0.1", "[::1]", "::1")

    fun hasDevContext(contexts: String?): Boolean =
        contexts.orEmpty().split(',', ' ', ';').map { it.trim().lowercase() }.any { it == "dev" }

    fun isLocalUrl(appUrl: String?): Boolean {
        val host = try {
            URI(appUrl.orEmpty().trim()).host?.lowercase()
        } catch (e: java.net.URISyntaxException) {
            null
        } ?: return false
        return host in LOCAL_HOSTS || host.endsWith(".localhost")
    }

    /** @throws IllegalStateException com a instrução de correção quando a combinação é insegura. */
    fun check(contexts: String?, appUrl: String?) {
        if (hasDevContext(contexts) && !isLocalUrl(appUrl)) {
            throw IllegalStateException(
                "LIQUIBASE_CONTEXTS inclui 'dev' (cria o administrador com senha pública), mas APP_URL não é local. " +
                    "Use LIQUIBASE_CONTEXTS=default fora do desenvolvimento, ou aponte APP_URL para localhost/127.0.0.1.",
            )
        }
    }
}

/** Roda como [BeanFactoryPostProcessor]: antes de qualquer singleton, portanto antes do Liquibase aplicar a migração 905. */
@Component
class DevContextGuard : BeanFactoryPostProcessor, EnvironmentAware {
    private lateinit var environment: Environment

    override fun setEnvironment(environment: Environment) {
        this.environment = environment
    }

    override fun postProcessBeanFactory(beanFactory: ConfigurableListableBeanFactory) {
        DevContextRules.check(
            environment.getProperty("spring.liquibase.contexts"),
            environment.getProperty("petlives.app-url", "http://localhost:5173"),
        )
    }
}
