package com.carlosamaral.petlives.shared.clinicalcommon

import com.carlosamaral.petlives.shared.domain.ClientIds
import com.carlosamaral.petlives.shared.domain.FieldErrors
import com.carlosamaral.petlives.shared.domain.Problems
import java.math.BigDecimal
import java.time.Instant
import java.time.LocalDate
import java.time.format.DateTimeParseException
import java.time.temporal.ChronoUnit
import java.util.UUID
import tools.jackson.databind.JsonNode

/**
 * Leitura tipada de um objeto JSON (corpo web ou `payload` do sync) acumulando erros de campo (contratos §1.3).
 * Campos desconhecidos são ignorados. Nomes de campo em camelCase; [prefix] vira `items[0].` em listas.
 */
class JsonIn(private val node: JsonNode, val errors: FieldErrors, private val prefix: String = "") {

    private fun path(name: String) = prefix + name

    private fun raw(name: String): JsonNode? = node.get(name)?.takeUnless { it.isNull || it.isMissingNode }

    fun has(name: String): Boolean = raw(name) != null

    private fun required(name: String) = errors.add(path(name), "REQUIRED", "Campo obrigatório.")

    fun str(name: String, required: Boolean = false, min: Int? = null, max: Int? = null): String? {
        val n = raw(name)
        if (n == null) { if (required) required(name); return null }
        if (!n.isString) { errors.add(path(name), "INVALID_FORMAT", "Deve ser um texto."); return null }
        val text = n.stringValue().trim()
        if (text.isEmpty()) { if (required) required(name); return null }
        if (min != null && text.length < min) { errors.add(path(name), "INVALID_FORMAT", "Mínimo de $min caracteres."); return null }
        if (max != null && text.length > max) { errors.add(path(name), "INVALID_FORMAT", "Máximo de $max caracteres."); return null }
        return text
    }

    fun enum(name: String, allowed: Set<String>, required: Boolean = false): String? {
        val v = str(name, required) ?: return null
        if (v !in allowed) { errors.add(path(name), "INVALID_VALUE", "Valor inválido. Aceitos: ${allowed.joinToString(", ")}."); return null }
        return v
    }

    fun uuid(name: String, required: Boolean = false): UUID? {
        val n = raw(name)
        if (n == null) { if (required) required(name); return null }
        if (!n.isString) { errors.add(path(name), "INVALID_FORMAT", "Deve ser um identificador (UUID)."); return null }
        return try { UUID.fromString(n.stringValue()) } catch (e: IllegalArgumentException) {
            errors.add(path(name), "INVALID_FORMAT", "Identificador (UUID) inválido."); null
        }
    }

    /** `id` enviado pelo cliente (ADR-005): UUID de formato válido ou nulo. */
    fun clientId(name: String = "id"): UUID? {
        val n = raw(name) ?: return null
        val text = if (n.isString) n.stringValue() else ""
        if (!ClientIds.isValid(text)) { errors.add(path(name), "INVALID_FORMAT", "Identificador (UUID) inválido."); return null }
        return UUID.fromString(text)
    }

    fun date(name: String, required: Boolean = false): LocalDate? {
        val n = raw(name)
        if (n == null) { if (required) required(name); return null }
        if (!n.isString) { errors.add(path(name), "INVALID_FORMAT", "Use o formato AAAA-MM-DD."); return null }
        return try { LocalDate.parse(n.stringValue()) } catch (e: DateTimeParseException) {
            errors.add(path(name), "INVALID_FORMAT", "Use o formato AAAA-MM-DD."); null
        }
    }

    fun instant(name: String, required: Boolean = false): Instant? {
        val n = raw(name)
        if (n == null) { if (required) required(name); return null }
        if (!n.isString) { errors.add(path(name), "INVALID_FORMAT", "Use data e hora ISO-8601 em UTC."); return null }
        return try { Instant.parse(n.stringValue()).truncatedTo(ChronoUnit.MICROS) } catch (e: DateTimeParseException) {
            errors.add(path(name), "INVALID_FORMAT", "Use data e hora ISO-8601 em UTC (ex.: 2026-09-30T11:52:00Z)."); null
        }
    }

    fun int(name: String, required: Boolean = false, min: Int? = null, max: Int? = null): Int? {
        val n = raw(name)
        if (n == null) { if (required) required(name); return null }
        if (!n.isIntegralNumber) { errors.add(path(name), "INVALID_FORMAT", "Deve ser um número inteiro."); return null }
        val v = n.decimalValue()
        if (v > BigDecimal(Int.MAX_VALUE) || v < BigDecimal(Int.MIN_VALUE)) { errors.add(path(name), "OUT_OF_RANGE", "Valor fora do limite."); return null }
        if (min != null && v < BigDecimal(min)) { errors.add(path(name), "OUT_OF_RANGE", "Valor mínimo: $min."); return null }
        if (max != null && v > BigDecimal(max)) { errors.add(path(name), "OUT_OF_RANGE", "Valor máximo: $max."); return null }
        return v.toInt()
    }

    fun decimal(name: String, required: Boolean = false, min: BigDecimal? = null, minExclusive: Boolean = false, max: BigDecimal? = null): BigDecimal? {
        val n = raw(name)
        if (n == null) { if (required) required(name); return null }
        if (!n.isNumber) { errors.add(path(name), "INVALID_FORMAT", "Deve ser um número."); return null }
        val v = n.decimalValue()
        if (min != null && (if (minExclusive) v <= min else v < min)) { errors.add(path(name), "OUT_OF_RANGE", "Valor mínimo: $min${if (minExclusive) " (exclusivo)" else ""}."); return null }
        if (max != null && v > max) { errors.add(path(name), "OUT_OF_RANGE", "Valor máximo: $max."); return null }
        return v
    }

    fun bool(name: String): Boolean? {
        val n = raw(name) ?: return null
        if (!n.isBoolean) { errors.add(path(name), "INVALID_FORMAT", "Deve ser verdadeiro ou falso."); return null }
        return n.booleanValue()
    }

    /** Objeto aninhado (ex.: `sireExternal`), ou nulo se ausente. */
    fun obj(name: String): JsonIn? {
        val n = raw(name) ?: return null
        if (!n.isObject) { errors.add(path(name), "INVALID_FORMAT", "Deve ser um objeto."); return null }
        return JsonIn(n, errors, "${path(name)}.")
    }

    /** Objeto aninhado como nó JSON (para validadores de domínio que leem o nó), ou nulo se ausente. */
    fun objectNode(name: String): JsonNode? {
        val n = raw(name) ?: return null
        if (!n.isObject) { errors.add(path(name), "INVALID_FORMAT", "Deve ser um objeto."); return null }
        return n
    }

    /** Lista de objetos; ausente = lista vazia. */
    fun objects(name: String): List<JsonIn> {
        val n = raw(name) ?: return emptyList()
        if (!n.isArray) { errors.add(path(name), "INVALID_FORMAT", "Deve ser uma lista."); return emptyList() }
        return n.mapIndexed { i, child ->
            if (!child.isObject) errors.add("${path(name)}[$i]", "INVALID_FORMAT", "Deve ser um objeto.")
            JsonIn(child, errors, "${path(name)}[$i].")
        }
    }

    /** Lista de textos; ausente = lista vazia. */
    fun strings(name: String): List<String> {
        val n = raw(name) ?: return emptyList()
        if (!n.isArray) { errors.add(path(name), "INVALID_FORMAT", "Deve ser uma lista."); return emptyList() }
        val out = ArrayList<String>()
        n.forEachIndexed { i, child ->
            if (!child.isString) errors.add("${path(name)}[$i]", "INVALID_FORMAT", "Deve ser um texto.") else out += child.stringValue().trim()
        }
        return out
    }

    companion object {
        /** Leitor do corpo da requisição; 400 `validation-error` se o corpo não é um objeto JSON. */
        fun of(body: JsonNode?): JsonIn {
            if (body == null || !body.isObject) throw Problems.validation("body", "INVALID_FORMAT", "Envie um objeto JSON.")
            return JsonIn(body, FieldErrors())
        }
    }
}
