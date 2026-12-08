package com.carlosamaral.petlives.catalog.application

import com.carlosamaral.petlives.catalog.adapter.persistence.CatalogFilter
import com.carlosamaral.petlives.catalog.adapter.persistence.CatalogRecord
import com.carlosamaral.petlives.catalog.adapter.persistence.CatalogRepository
import com.carlosamaral.petlives.catalog.adapter.persistence.DoseRow
import com.carlosamaral.petlives.catalog.domain.CatalogRules
import com.carlosamaral.petlives.organization.application.readClientId
import com.carlosamaral.petlives.shared.audit.AuditAction
import com.carlosamaral.petlives.shared.audit.AuditWriter
import com.carlosamaral.petlives.shared.audit.AuthorRefs
import com.carlosamaral.petlives.shared.domain.FieldError
import com.carlosamaral.petlives.shared.domain.FieldErrors
import com.carlosamaral.petlives.shared.domain.Page
import com.carlosamaral.petlives.shared.domain.PageRequest
import com.carlosamaral.petlives.shared.domain.ProblemException
import com.carlosamaral.petlives.shared.domain.ProblemType
import com.carlosamaral.petlives.shared.domain.Problems
import com.carlosamaral.petlives.shared.domain.Uuid7
import com.carlosamaral.petlives.shared.persistence.BaseVersion
import com.carlosamaral.petlives.shared.persistence.FieldSpec
import com.carlosamaral.petlives.shared.persistence.FieldType
import com.carlosamaral.petlives.shared.persistence.ParseMode
import com.carlosamaral.petlives.shared.persistence.SpecParser
import com.carlosamaral.petlives.shared.security.ScopeService
import com.carlosamaral.petlives.shared.web.SourceDeviceResolver
import java.math.BigDecimal
import java.util.UUID
import org.springframework.dao.DuplicateKeyException
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import tools.jackson.databind.JsonNode

/** Resultado de uma escrita: o catálogo e se uma linha nova foi criada (201) ou não (200). */
data class CatalogWrite(val dto: Map<String, Any?>, val created: Boolean)

/** K1–K6: CRUD genérico dos catálogos editáveis, só ADMIN. */
@Service
class CatalogService(
    private val repo: CatalogRepository,
    private val audit: AuditWriter,
    private val authors: AuthorRefs,
    private val scope: ScopeService,
    private val devices: SourceDeviceResolver,
) {
    private val codeSpec = FieldSpec("code", "code", FieldType.STRING, required = true, nullable = false, patchable = false)

    fun descriptor(slug: String): CatalogDescriptor = CatalogDescriptors.bySlug(slug) ?: throw Problems.notFound("Catálogo não encontrado.")

    // ---------------------------------------------------------------- K1 / K2

    fun list(d: CatalogDescriptor, filter: CatalogFilter, request: PageRequest): Page<Map<String, Any?>> {
        val page = repo.page(d, filter, request)
        val dtos = toDtos(d, page.items)
        return Page(dtos, page.nextCursor, page.totalCount)
    }

    fun get(d: CatalogDescriptor, id: UUID): Map<String, Any?> =
        toDtos(d, listOf(repo.find(d, id) ?: throw Problems.notFound("Registro não encontrado."))).single()

    fun toDtos(d: CatalogDescriptor, records: List<CatalogRecord>): List<Map<String, Any?>> {
        val doses = if (d.hasDoses) repo.doses(records.map { it.id }) else emptyMap()
        val people = if (d.validatable) authors.byIds(records.mapNotNull { it.validatedBy }, redactTutors = false) else emptyMap()
        return records.map { r ->
            val m = LinkedHashMap<String, Any?>()
            m["id"] = r.id; m["code"] = r.code
            m.putAll(r.values)
            m["active"] = r.active; m["version"] = r.version
            if (d.versioned) { m["ruleVersion"] = r.ruleVersion; m["retiredAt"] = r.retiredAt }
            if (d.validatable) { m["validated"] = r.validated; m["validatedBy"] = r.validatedBy?.let { people[it] }; m["validatedAt"] = r.validatedAt }
            if (d.hasDoses) m["doses"] = (doses[r.id] ?: emptyList()).map {
                mapOf("id" to it.id, "code" to it.code, "doseNumber" to it.doseNumber, "label" to it.label, "ageWeeks" to it.ageWeeks, "intervalDaysFromPrevious" to it.intervalDaysFromPrevious)
            }
            m
        }
    }

    // ---------------------------------------------------------------- K3

    @Transactional
    fun create(d: CatalogDescriptor, body: JsonNode): CatalogWrite {
        val errors = FieldErrors()
        val parsed = parse(d, body, ParseMode.CREATE, errors)
        val clientId = readClientId(body, errors)
        errors.throwIfAny()
        val code = parsed.code!!
        crossValidate(d, parsed.values, errors, creating = true)
        errors.throwIfAny()

        val scopeValue = d.codeScopeColumn?.let { parsed.values["speciesId"] as UUID? }
        val id = clientId ?: Uuid7.generate()
        if (clientId != null && repo.idExists(d, clientId)) {
            val existing = repo.find(d, clientId)
            if (existing != null && existing.code == code) return CatalogWrite(get(d, clientId), false)
            throw ProblemException(ProblemType.ID_ALREADY_USED, "Este identificador já foi usado por outro registro.")
        }
        if (repo.codeTaken(d, code, scopeValue)) throw codeUsed()
        val doses = parsed.doses?.let { withDoseCodes(it, code, null) }

        val actor = scope.current()
        val device = devices.resolve(actor.profile)
        try {
            repo.insert(d, id, code, parsed.values, if (d.versioned) 1 else null, actor.id, device)
            if (doses != null) repo.replaceDoses(id, doses, actor.id, device)
        } catch (e: DuplicateKeyException) {
            throw codeUsed()
        }
        audit.record(AuditAction.CREATE, d.table, id, changes = AuditWriter.created(parsed.values.mapValues { jsonSafe(it.value) }), metadata = mapOf("code" to code))
        return CatalogWrite(get(d, id), true)
    }

    // ---------------------------------------------------------------- K4

    @Transactional
    fun patch(d: CatalogDescriptor, id: UUID, body: JsonNode): CatalogWrite {
        val errors = FieldErrors()
        val parsed = parse(d, body, ParseMode.PATCH, errors)
        val baseVersion = BaseVersion.read(body, errors)
        errors.throwIfAny()
        val current = repo.find(d, id, forUpdate = true) ?: throw Problems.notFound("Registro não encontrado.")
        if (current.version != baseVersion) {
            throw ProblemException(ProblemType.VERSION_CONFLICT, "O registro foi alterado depois da versão que você abriu. Recarregue e tente de novo.")
        }
        val changes = parsed.values.filter { (name, value) -> !same(current.values[name], value) }
        if (changes.isNotEmpty()) {
            crossValidate(d, current.values + changes, errors, creating = false)
            errors.throwIfAny()
        }
        val actor = scope.current()
        val device = devices.resolve(actor.profile)

        if (d.versioned) {
            if (changes.isEmpty()) return CatalogWrite(get(d, id), false)
            if (!current.active) throw ProblemException(ProblemType.VERSION_CONFLICT, "Esta versão da regra já foi retirada. Edite a versão ativa.")
            val newId = Uuid7.generate()
            try {
                repo.retire(d, id, actor.id, device)
                repo.insert(d, newId, current.code, current.values + changes, (current.ruleVersion ?: 1) + 1, actor.id, device)
            } catch (e: DuplicateKeyException) {
                throw codeUsed()
            }
            audit.record(
                AuditAction.UPDATE, d.table, newId, changes = diff(current.values, changes),
                metadata = mapOf("code" to current.code, "previousId" to id, "ruleVersion" to (current.ruleVersion ?: 1) + 1),
            )
            return CatalogWrite(get(d, newId), true)
        }

        val doses = parsed.doses?.let { withDoseCodes(it, current.code, id) }
        if (changes.isEmpty() && doses == null) return CatalogWrite(get(d, id), false)
        try {
            if (changes.isNotEmpty()) repo.update(d, id, changes, actor.id, device)
            if (doses != null) repo.replaceDoses(id, doses, actor.id, device)
        } catch (e: DuplicateKeyException) {
            throw codeUsed()
        }
        audit.record(AuditAction.UPDATE, d.table, id, changes = diff(current.values, changes), metadata = if (doses != null) mapOf("dosesReplaced" to true) else null)
        return CatalogWrite(get(d, id), false)
    }

    // ---------------------------------------------------------------- K5 / K6

    @Transactional
    fun retire(d: CatalogDescriptor, id: UUID) {
        val current = repo.find(d, id, forUpdate = true) ?: throw Problems.notFound("Registro não encontrado.")
        if (!current.active) return
        val actor = scope.current()
        repo.retire(d, id, actor.id, devices.resolve(actor.profile))
        audit.record(AuditAction.DELETE, d.table, id, metadata = mapOf("code" to current.code, "retired" to true))
    }

    @Transactional
    fun validate(d: CatalogDescriptor, id: UUID): Map<String, Any?> {
        if (!d.validatable) throw Problems.validation("catalog", "NOT_SUPPORTED", "Este catálogo não tem registro de validação.")
        val current = repo.find(d, id, forUpdate = true) ?: throw Problems.notFound("Registro não encontrado.")
        if (!current.validated) {
            val actor = scope.current()
            repo.markValidated(d, id, actor.id, devices.resolve(actor.profile))
            audit.record(AuditAction.VALIDATE, d.table, id, metadata = mapOf("code" to current.code))
        }
        return get(d, id)
    }

    // ---------------------------------------------------------------- leitura do corpo

    private class Parsed(val code: String?, val values: LinkedHashMap<String, Any?>, val doses: List<DoseRow>?)

    private fun parse(d: CatalogDescriptor, body: JsonNode, mode: ParseMode, errors: FieldErrors): Parsed {
        val special = d.fields.filter { it.kind != Kind.SCALAR }.map { it.name }.toMutableSet()
        if (d.hasDoses) special += "doses"
        if (mode == ParseMode.CREATE) special += "id" else special += "baseVersion"
        val specs = listOf(codeSpec) + d.scalarFields.map { it.spec }
        val scalar = SpecParser.parse(specs, body, mode, ignore = special)
        errors.addAll(scalar.errors)
        val values = LinkedHashMap<String, Any?>()
        var code: String? = null
        for ((name, value) in scalar.values) if (name == "code") code = value as String? else values[name] = value
        if (code != null) CatalogRules.validateCode(code)?.let { errors.add(it) }

        for (f in d.fields.filter { it.kind != Kind.SCALAR }) {
            if (!body.has(f.name)) {
                if (mode == ParseMode.CREATE) {
                    if (f.spec.required) errors.add(f.name, "REQUIRED", "Campo obrigatório.") else if (f.spec.default != null) values[f.name] = f.spec.default
                }
                continue
            }
            val node = body.get(f.name)
            if (node.isNull) {
                if (f.spec.required || !f.spec.nullable) errors.add(f.name, "REQUIRED", "Campo obrigatório.") else values[f.name] = null
                continue
            }
            when (f.kind) {
                Kind.JSON -> if (node.isObject) values[f.name] = node else errors.add(f.name, "INVALID_FORMAT", "Deve ser um objeto JSON.")
                Kind.INT_ARRAY -> {
                    val list = ArrayList<Int>()
                    if (!node.isArray) errors.add(f.name, "INVALID_FORMAT", "Deve ser uma lista de inteiros.")
                    else node.forEachIndexed { i, item ->
                        if (item.isIntegralNumber && item.asInt() > 0) list += item.asInt() else errors.add("${f.name}[$i]", "INVALID_FORMAT", "Deve ser um inteiro positivo.")
                    }
                    if (list.isEmpty() && node.isArray && node.size() == 0) errors.add(f.name, "REQUIRED", "Informe ao menos um valor.")
                    values[f.name] = list
                }
                Kind.SCALAR -> Unit
            }
        }
        val doses = if (d.hasDoses && body.has("doses")) parseDoses(body.get("doses"), errors) else null
        return Parsed(code, values, doses)
    }

    private fun parseDoses(node: JsonNode, errors: FieldErrors): List<DoseRow>? {
        if (!node.isArray) { errors.add("doses", "INVALID_FORMAT", "Deve ser uma lista."); return null }
        val result = ArrayList<DoseRow>()
        val numbers = HashSet<Int>()
        node.forEachIndexed { i, item ->
            val p = "doses[$i]"
            if (!item.isObject) { errors.add(p, "INVALID_FORMAT", "Deve ser um objeto."); return@forEachIndexed }
            item.propertyNames().filter { it !in setOf("id", "code", "doseNumber", "label", "ageWeeks", "intervalDaysFromPrevious") }.forEach { errors.add("$p.$it", "UNKNOWN_FIELD", "Campo desconhecido.") }
            val number = item.get("doseNumber")?.takeIf { it.isIntegralNumber && it.asInt() >= 1 }?.asInt()
            if (number == null) errors.add("$p.doseNumber", "REQUIRED", "Informe o número da dose (inteiro ≥ 1).") else if (!numbers.add(number)) errors.add("$p.doseNumber", "UNIQUE", "Número de dose repetido.")
            val label = item.get("label")?.takeIf { it.isString }?.stringValue()?.trim()
            if (label.isNullOrEmpty() || label.length > 80) errors.add("$p.label", "REQUIRED", "Informe o rótulo (até 80 caracteres).")
            fun optInt(name: String): Int? {
                val n = item.get(name) ?: return null
                if (n.isNull) return null
                if (!n.isIntegralNumber || n.asInt() < 0) { errors.add("$p.$name", "INVALID_FORMAT", "Deve ser um inteiro ≥ 0."); return null }
                return n.asInt()
            }
            val age = optInt("ageWeeks"); val interval = optInt("intervalDaysFromPrevious")
            val code = item.get("code")?.takeIf { it.isString }?.stringValue()?.trim().orEmpty()
            val id = item.get("id")?.takeIf { it.isString }?.let { runCatching { UUID.fromString(it.stringValue()) }.getOrNull() } ?: Uuid7.generate()
            if (number != null && label != null && label.isNotEmpty()) result += DoseRow(id, code, number, label, age, interval)
        }
        return result
    }

    /** Completa `code` das doses ausentes (`<vacina>-D<n>`) e recusa código já usado por outra vacina. */
    private fun withDoseCodes(doses: List<DoseRow>, vaccineCode: String, vaccineId: UUID?): List<DoseRow> =
        doses.map {
            val code = it.code.ifEmpty { "$vaccineCode-D${it.doseNumber}" }
            if (repo.doseCodeTaken(code, vaccineId)) throw codeUsed()
            it.copy(code = code)
        }

    // ---------------------------------------------------------------- regras

    private fun crossValidate(d: CatalogDescriptor, v: Map<String, Any?>, errors: FieldErrors, creating: Boolean) {
        (v["speciesId"] as UUID?)?.let { if (!repo.exists("species", it)) errors.add("speciesId", "NOT_FOUND", "Espécie não encontrada.") }
        when (d.slug) {
            "reference-ranges", "hard-limits" -> {
                val min = v["minValue"] as BigDecimal?
                val max = v["maxValue"] as BigDecimal?
                CatalogRules.validateMinMax(min, max)?.let { errors.add(it) }
                CatalogRules.validateUnit(v["quantity"] as String?, v["unit"] as String?)?.let { errors.add(it) }
                if (d.slug == "reference-ranges" && min == null && max == null) errors.add("minValue", "REQUIRED", "Informe o mínimo, o máximo ou os dois.")
            }
            "breeds" -> {
                val min = v["adultWeightMinKg"] as BigDecimal?
                val max = v["adultWeightMaxKg"] as BigDecimal?
                if (min != null && max != null && min > max) errors.add("adultWeightMinKg", "OUT_OF_RANGE", "O peso mínimo não pode ser maior que o máximo.")
            }
            "alert-rules" -> (v["params"] as JsonNode?)?.let { errors.addAll(CatalogRules.unknownParamKeys(it.propertyNames().toList())) }
        }
    }

    private fun same(a: Any?, b: Any?): Boolean = when {
        a == null || b == null -> a == b
        a is BigDecimal && b is BigDecimal -> a.compareTo(b) == 0
        a is BigDecimal && b is Number -> a.compareTo(BigDecimal(b.toString())) == 0
        else -> a == b
    }

    private fun diff(before: Map<String, Any?>, changes: Map<String, Any?>): Map<String, Any?> =
        changes.mapValues { (k, v) -> mapOf("old" to jsonSafe(before[k]), "new" to jsonSafe(v)) }

    private fun jsonSafe(v: Any?): Any? = v

    private fun codeUsed() = ProblemException(
        ProblemType.CODE_ALREADY_USED, "Já existe um registro com este código (ou chave ativa equivalente).",
        listOf(FieldError("code", "UNIQUE", "Código já utilizado.")),
    )
}
