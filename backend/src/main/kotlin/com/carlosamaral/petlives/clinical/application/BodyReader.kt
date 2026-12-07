package com.carlosamaral.petlives.clinical.application

import com.carlosamaral.petlives.shared.domain.ClientIds
import com.carlosamaral.petlives.shared.domain.FieldErrors
import com.carlosamaral.petlives.shared.domain.ProblemException
import com.carlosamaral.petlives.shared.domain.ProblemType
import com.carlosamaral.petlives.shared.domain.Problems
import com.carlosamaral.petlives.shared.security.CurrentUser
import com.carlosamaral.petlives.shared.security.ScopeService
import java.math.BigDecimal
import java.time.Instant
import java.time.format.DateTimeParseException
import java.util.UUID
import org.springframework.stereotype.Component
import tools.jackson.databind.JsonNode

/** Leitura tipada do corpo JSON com erros de campo acumulados (400 `validation-error`). */
class BodyReader(private val body: JsonNode, val errors: FieldErrors) {

    private fun node(field: String): JsonNode? = body.get(field)?.takeIf { !it.isNull }

    fun has(field: String): Boolean = node(field) != null

    fun string(field: String, max: Int, required: Boolean = false, min: Int = 0): String? {
        val n = node(field)
        if (n == null) {
            if (required) errors.add(field, "REQUIRED", "Campo obrigatório.")
            return null
        }
        if (!n.isString) { errors.add(field, "INVALID_FORMAT", "Deve ser um texto."); return null }
        val v = n.stringValue().trim()
        if (v.isEmpty()) {
            if (required) errors.add(field, "REQUIRED", "Campo obrigatório.")
            return null
        }
        if (v.length > max || v.length < min) {
            errors.add(field, "INVALID_FORMAT", if (min > 0) "Use de $min a $max caracteres." else "No máximo $max caracteres.")
            return null
        }
        return v
    }

    fun decimal(field: String, required: Boolean = false): BigDecimal? {
        val n = node(field)
        if (n == null) {
            if (required) errors.add(field, "REQUIRED", "Campo obrigatório.")
            return null
        }
        if (!n.isNumber) { errors.add(field, "INVALID_FORMAT", "Deve ser um número."); return null }
        return n.decimalValue()
    }

    fun instant(field: String, required: Boolean = false): Instant? {
        val n = node(field)
        if (n == null) {
            if (required) errors.add(field, "REQUIRED", "Campo obrigatório.")
            return null
        }
        if (!n.isString) { errors.add(field, "INVALID_FORMAT", "Use data e hora ISO-8601 em UTC."); return null }
        return try {
            Instant.parse(n.stringValue()).truncatedTo(java.time.temporal.ChronoUnit.MICROS)
        } catch (e: DateTimeParseException) {
            errors.add(field, "INVALID_FORMAT", "Use data e hora ISO-8601 em UTC (ex.: 2026-09-30T11:52:00Z).")
            null
        }
    }

    fun uuid(field: String, required: Boolean = false): UUID? {
        val n = node(field)
        if (n == null) {
            if (required) errors.add(field, "REQUIRED", "Campo obrigatório.")
            return null
        }
        val text = if (n.isString) n.stringValue() else ""
        if (!ClientIds.isValid(text)) { errors.add(field, "INVALID_FORMAT", "Identificador (UUID) inválido."); return null }
        return UUID.fromString(text)
    }

    fun obj(field: String): JsonNode? {
        val n = node(field) ?: return null
        if (!n.isObject) { errors.add(field, "INVALID_FORMAT", "Deve ser um objeto."); return null }
        return n
    }

    companion object {
        fun of(body: JsonNode?): BodyReader {
            if (body == null || !body.isObject) throw Problems.validation("body", "INVALID_FORMAT", "Envie um objeto JSON.")
            return BodyReader(body, FieldErrors())
        }
    }
}

/** Quem pode gravar dado clínico (contratos §1.5): só `VET`; `ADMIN` recebe 403 `admin-cannot-record-clinical`. */
@Component
class ClinicalGuard(private val scope: ScopeService) {

    /** Criação de registro clínico, abertura e finalização de atendimento. */
    fun requireRecorder(): CurrentUser {
        val user = scope.current()
        if (user.isAdmin) throw ProblemException(ProblemType.ADMIN_CANNOT_RECORD_CLINICAL, "Administradores não registram dados clínicos; apenas veterinários.")
        if (!user.isVet) throw Problems.forbidden()
        return user
    }

    /** Correção de registro clínico: `VET` (autor ou outro) ou `ADMIN` (ADR-016). */
    fun requireCorrector(): CurrentUser {
        val user = scope.current()
        if (!user.isVet && !user.isAdmin) throw Problems.forbidden()
        return user
    }
}
