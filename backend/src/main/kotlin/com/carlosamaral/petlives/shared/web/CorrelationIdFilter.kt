package com.carlosamaral.petlives.shared.web

import jakarta.servlet.FilterChain
import jakarta.servlet.http.HttpServletRequest
import jakarta.servlet.http.HttpServletResponse
import java.util.UUID
import org.slf4j.MDC
import org.springframework.core.Ordered
import org.springframework.core.annotation.Order
import org.springframework.stereotype.Component
import org.springframework.web.filter.OncePerRequestFilter

/**
 * X-Correlation-Id: aceito na requisição (apenas `[A-Za-z0-9._-]{1,64}`), gerado (UUID) se ausente ou inválido,
 * devolvido em toda resposta e publicado no MDC (chave `correlationId`). Roda antes da cadeia de segurança, então
 * respostas 401/403 também carregam o cabeçalho.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
class CorrelationIdFilter : OncePerRequestFilter() {

    override fun doFilterInternal(request: HttpServletRequest, response: HttpServletResponse, chain: FilterChain) {
        val incoming = request.getHeader(HEADER)
        val id = if (incoming != null && VALID.matches(incoming)) incoming else UUID.randomUUID().toString()
        MDC.put(MDC_KEY, id)
        response.setHeader(HEADER, id)
        try {
            chain.doFilter(request, response)
        } finally {
            MDC.remove(MDC_KEY)
        }
    }

    companion object {
        const val HEADER = "X-Correlation-Id"
        const val MDC_KEY = "correlationId"
        private val VALID = Regex("^[A-Za-z0-9._-]{1,64}$")

        /** Id da requisição corrente (nulo fora de uma requisição). */
        fun current(): String? = MDC.get(MDC_KEY)
    }
}
