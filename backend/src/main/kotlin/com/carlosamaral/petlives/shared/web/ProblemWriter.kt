package com.carlosamaral.petlives.shared.web

import com.carlosamaral.petlives.shared.domain.FieldError
import com.carlosamaral.petlives.shared.domain.ProblemType
import jakarta.servlet.http.HttpServletRequest
import jakarta.servlet.http.HttpServletResponse
import org.springframework.http.MediaType
import org.springframework.stereotype.Component
import tools.jackson.databind.ObjectMapper

/** Monta e escreve o corpo RFC 7807. Usado pelo handler MVC e pelos pontos de entrada da segurança. */
@Component
class ProblemWriter(private val mapper: ObjectMapper) {

    fun body(
        type: ProblemType,
        status: Int,
        detail: String?,
        instance: String?,
        errors: List<FieldError> = emptyList(),
        extras: Map<String, Any?> = emptyMap(),
    ): Map<String, Any?> {
        val body = LinkedHashMap<String, Any?>()
        body["type"] = type.urn
        body["title"] = type.title
        body["status"] = status
        body["detail"] = detail
        body["instance"] = instance
        body["correlationId"] = CorrelationIdFilter.current()
        if (errors.isNotEmpty()) body["errors"] = errors
        body.putAll(extras)
        return body
    }

    fun write(
        request: HttpServletRequest,
        response: HttpServletResponse,
        type: ProblemType,
        detail: String?,
        status: Int = type.status,
        errors: List<FieldError> = emptyList(),
        extras: Map<String, Any?> = emptyMap(),
    ) {
        response.status = status
        response.contentType = MediaType.APPLICATION_PROBLEM_JSON_VALUE
        response.characterEncoding = "UTF-8"
        mapper.writeValue(response.outputStream, body(type, status, detail, request.requestURI, errors, extras))
    }
}
