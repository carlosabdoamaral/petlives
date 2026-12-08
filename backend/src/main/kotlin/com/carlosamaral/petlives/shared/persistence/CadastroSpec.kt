package com.carlosamaral.petlives.shared.persistence

import com.carlosamaral.petlives.shared.domain.FieldError
import java.math.BigDecimal
import java.time.LocalDate
import java.time.format.DateTimeParseException
import java.util.UUID
import tools.jackson.databind.JsonNode

enum class FieldType { STRING, BOOLEAN, INTEGER, DECIMAL, DATE, UUID, ENUM }

/**
 * Descreve um campo de cadastro (company, address, tutor, animal...): nome JSON (camelCase), coluna SQL,
 * tipo e regras de validação. Alimenta [SpecParser] e [LwwPatcher], para que os quatro cadastros com
 * last-write-wins por campo (ADR-009) usem o mesmo código.
 *
 * @property required obrigatório na criação
 * @property nullable aceita `null` explícito (no PATCH, apaga o valor)
 * @property min tamanho mínimo (STRING) ou valor mínimo (INTEGER/DECIMAL)
 * @property max tamanho máximo (STRING) ou valor máximo (INTEGER/DECIMAL)
 * @property patchable `false` = só na criação
 * @property transform normalização aplicada depois da validação de formato (ex.: só dígitos)
 */
data class FieldSpec(
    val name: String,
    val column: String,
    val type: FieldType,
    val required: Boolean = false,
    val nullable: Boolean = true,
    val min: BigDecimal? = null,
    val max: BigDecimal? = null,
    val allowed: Set<String>? = null,
    val pattern: Regex? = null,
    val patternMessage: String = "Formato inválido.",
    val default: Any? = null,
    val patchable: Boolean = true,
    val transform: ((Any) -> Any)? = null,
)

data class ParsedFields(val values: Map<String, Any?>, val errors: List<FieldError>)

enum class ParseMode { CREATE, PATCH }

/** Converte um corpo JSON em valores tipados segundo uma lista de [FieldSpec], coletando erros de campo (pt-BR). */
object SpecParser {

    fun parse(specs: List<FieldSpec>, body: JsonNode, mode: ParseMode, ignore: Set<String> = emptySet()): ParsedFields {
        val values = LinkedHashMap<String, Any?>()
        val errors = ArrayList<FieldError>()
        if (!body.isObject) {
            return ParsedFields(values, listOf(FieldError("body", "INVALID_FORMAT", "O corpo deve ser um objeto JSON.")))
        }
        val byName = specs.associateBy { it.name }
        for (name in body.propertyNames()) {
            if (name !in byName && name !in ignore) errors += FieldError(name, "UNKNOWN_FIELD", "Campo desconhecido.")
        }
        for (spec in specs) {
            val present = body.has(spec.name)
            if (!present) {
                if (mode == ParseMode.CREATE) {
                    if (spec.required) errors += FieldError(spec.name, "REQUIRED", "Campo obrigatório.")
                    else if (spec.default != null) values[spec.name] = spec.default
                }
                continue
            }
            if (mode == ParseMode.PATCH && !spec.patchable) {
                errors += FieldError(spec.name, "NOT_EDITABLE", "Este campo não pode ser alterado.")
                continue
            }
            val node = body.get(spec.name)
            if (node == null || node.isNull) {
                if (spec.required && mode == ParseMode.CREATE || !spec.nullable) {
                    errors += FieldError(spec.name, "REQUIRED", "Campo obrigatório.")
                } else {
                    values[spec.name] = null
                }
                continue
            }
            val parsed = parseValue(spec, node, errors) ?: continue
            if (parsed === BLANK) {
                if (spec.required && mode == ParseMode.CREATE || !spec.nullable) errors += FieldError(spec.name, "REQUIRED", "Campo obrigatório.")
                else values[spec.name] = null
                continue
            }
            values[spec.name] = spec.transform?.invoke(parsed) ?: parsed
        }
        return ParsedFields(values, errors)
    }

    private object BLANK

    private fun parseValue(spec: FieldSpec, node: JsonNode, errors: MutableList<FieldError>): Any? {
        fun bad(code: String, message: String): Any? { errors += FieldError(spec.name, code, message); return null }
        return when (spec.type) {
            FieldType.STRING, FieldType.ENUM -> {
                if (!node.isString) return bad("INVALID_FORMAT", "Deve ser um texto.")
                val text = node.stringValue().trim()
                if (text.isEmpty()) return BLANK
                spec.min?.let { if (text.length < it.toInt()) return bad("INVALID_FORMAT", "Mínimo de ${it.toInt()} caracteres.") }
                spec.max?.let { if (text.length > it.toInt()) return bad("INVALID_FORMAT", "Máximo de ${it.toInt()} caracteres.") }
                spec.allowed?.let { if (text !in it) return bad("INVALID_VALUE", "Valor inválido. Aceitos: ${it.joinToString(", ")}.") }
                spec.pattern?.let { if (!it.matches(text)) return bad("INVALID_FORMAT", spec.patternMessage) }
                text
            }
            FieldType.BOOLEAN -> if (node.isBoolean) node.booleanValue() else bad("INVALID_FORMAT", "Deve ser verdadeiro ou falso.")
            FieldType.INTEGER -> {
                if (!node.isIntegralNumber) return bad("INVALID_FORMAT", "Deve ser um número inteiro.")
                val v = node.decimalValue()
                spec.min?.let { if (v < it) return bad("OUT_OF_RANGE", "Valor mínimo: $it.") }
                spec.max?.let { if (v > it) return bad("OUT_OF_RANGE", "Valor máximo: $it.") }
                v.toInt()
            }
            FieldType.DECIMAL -> {
                if (!node.isNumber) return bad("INVALID_FORMAT", "Deve ser um número.")
                val v = node.decimalValue()
                spec.min?.let { if (v < it) return bad("OUT_OF_RANGE", "Valor mínimo: $it.") }
                spec.max?.let { if (v > it) return bad("OUT_OF_RANGE", "Valor máximo: $it.") }
                v
            }
            FieldType.DATE -> {
                if (!node.isString) return bad("INVALID_FORMAT", "Use o formato AAAA-MM-DD.")
                try { LocalDate.parse(node.stringValue()) } catch (e: DateTimeParseException) { bad("INVALID_FORMAT", "Use o formato AAAA-MM-DD.") }
            }
            FieldType.UUID -> {
                if (!node.isString) return bad("INVALID_FORMAT", "Deve ser um identificador (UUID).")
                try { UUID.fromString(node.stringValue()) } catch (e: IllegalArgumentException) { bad("INVALID_FORMAT", "Identificador (UUID) inválido.") }
            }
        }
    }
}

/** Leitura do `baseVersion` do PATCH (obrigatório, inteiro >= 1): é a versão em que o cliente baseou a edição (ADR-009). */
object BaseVersion {
    fun read(body: JsonNode, errors: com.carlosamaral.petlives.shared.domain.FieldErrors): Long {
        val node = body.get("baseVersion")
        if (node == null || !node.isIntegralNumber || node.asLong() < 1) {
            errors.add("baseVersion", "REQUIRED", "Informe a versão (baseVersion) em que a edição se baseou.")
            return 0
        }
        return node.asLong()
    }
}
