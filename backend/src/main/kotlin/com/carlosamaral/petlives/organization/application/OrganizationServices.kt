package com.carlosamaral.petlives.organization.application

import com.carlosamaral.petlives.organization.adapter.persistence.OrganizationReader
import com.carlosamaral.petlives.organization.domain.OrgRules
import com.carlosamaral.petlives.shared.audit.AuditAction
import com.carlosamaral.petlives.shared.audit.AuditWriter
import com.carlosamaral.petlives.shared.domain.ClientIds
import com.carlosamaral.petlives.shared.domain.FieldError
import com.carlosamaral.petlives.shared.domain.FieldErrors
import com.carlosamaral.petlives.shared.domain.ProblemException
import com.carlosamaral.petlives.shared.domain.ProblemType
import com.carlosamaral.petlives.shared.domain.Problems
import com.carlosamaral.petlives.shared.domain.Uuid7
import com.carlosamaral.petlives.shared.persistence.BaseVersion
import com.carlosamaral.petlives.shared.persistence.LwwPatcher
import com.carlosamaral.petlives.shared.persistence.ParseMode
import com.carlosamaral.petlives.shared.persistence.SpecParser
import com.carlosamaral.petlives.shared.security.ScopeService
import com.carlosamaral.petlives.shared.web.SourceDeviceResolver
import java.util.UUID
import org.springframework.dao.DuplicateKeyException
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import tools.jackson.databind.JsonNode

/** C1–C5: administração de empresas (só ADMIN). */
@Service
class CompanyService(
    private val reader: OrganizationReader,
    private val lww: LwwPatcher,
    private val audit: AuditWriter,
    private val scope: ScopeService,
    private val devices: SourceDeviceResolver,
) {
    fun get(id: UUID): CompanyDto = reader.company(id, withAddresses = true) ?: throw Problems.notFound("Empresa não encontrada.")

    /** Devolve `(empresa, criada)`; `criada = false` quando o mesmo `id` com o mesmo conteúdo já existia (idempotência). */
    @Transactional
    fun create(body: JsonNode): Pair<CompanyDto, Boolean> {
        val parsed = SpecParser.parse(CompanySpecs.fields, body, ParseMode.CREATE, ignore = setOf("id"))
        val errors = FieldErrors().also { it.addAll(parsed.errors) }
        val clientId = readClientId(body, errors)
        val values = LinkedHashMap(parsed.values)
        normalizeDocument(values)
        errors.addAll(OrgRules.validateDocument(values["documentType"] as String?, values["documentNumber"] as String?))
        errors.throwIfAny()

        val id = clientId ?: Uuid7.generate()
        if (clientId != null && lww.existingForCreate("company", id, CompanySpecs.fields, values) { true }) return get(id) to false
        checkDocumentFree(values["documentType"] as String?, values["documentNumber"] as String?, null)

        val actor = scope.current()
        try {
            lww.insert("company", id, CompanySpecs.fields, values, actor.id, devices.resolve(actor.profile))
        } catch (e: DuplicateKeyException) {
            throw documentUsed()
        }
        audit.record(AuditAction.CREATE, "company", id, changes = AuditWriter.created(values, CompanySpecs.masked))
        return get(id) to true
    }

    @Transactional
    fun patch(id: UUID, body: JsonNode): CompanyDto {
        val parsed = SpecParser.parse(CompanySpecs.fields, body, ParseMode.PATCH, ignore = setOf("baseVersion"))
        val errors = FieldErrors().also { it.addAll(parsed.errors) }
        val baseVersion = BaseVersion.read(body, errors)
        errors.throwIfAny()
        val row = lww.load("company", id, CompanySpecs.fields, forUpdate = true) ?: throw Problems.notFound("Empresa não encontrada.")
        val changes = LinkedHashMap(parsed.values)
        val typeAfter = if (changes.containsKey("documentType")) changes["documentType"] as String? else row.values["documentType"] as String?
        if (changes["documentNumber"] is String) changes["documentNumber"] = OrgRules.normalizeDocument(changes["documentNumber"] as String, typeAfter)
        val actor = scope.current()
        val outcome = try {
            lww.applyPatch("company", row, CompanySpecs.fields, changes, baseVersion, actor.id, devices.resolve(actor.profile), validate = { merged ->
                val problems = OrgRules.validateDocument(merged["documentType"] as String?, merged["documentNumber"] as String?)
                if (problems.isNotEmpty()) throw Problems.validation(problems)
                checkDocumentFree(merged["documentType"] as String?, merged["documentNumber"] as String?, id)
            })
        } catch (e: DuplicateKeyException) {
            throw documentUsed()
        }
        if (outcome.wrote) audit.record(AuditAction.UPDATE, "company", id, changes = AuditWriter.diff(outcome.before, outcome.applied, CompanySpecs.masked))
        return get(id)
    }

    @Transactional
    fun delete(id: UUID) {
        lww.load("company", id, CompanySpecs.fields, forUpdate = true) ?: throw Problems.notFound("Empresa não encontrada.")
        if (reader.hasActiveAddresses(id)) {
            throw ProblemException(ProblemType.COMPANY_HAS_ACTIVE_ADDRESSES, "Inative ou exclua os endereços ativos da empresa antes de excluí-la.")
        }
        val actor = scope.current()
        lww.softDelete("company", id, actor.id, devices.resolve(actor.profile))
        audit.record(AuditAction.DELETE, "company", id)
    }

    private fun normalizeDocument(values: MutableMap<String, Any?>) {
        val number = values["documentNumber"] as String? ?: return
        values["documentNumber"] = OrgRules.normalizeDocument(number, values["documentType"] as String?)
    }

    private fun checkDocumentFree(type: String?, number: String?, exceptId: UUID?) {
        if (type != null && number != null && reader.documentTaken(type, number, exceptId)) throw documentUsed()
    }

    private fun documentUsed() = ProblemException(
        ProblemType.DOCUMENT_ALREADY_USED, "Já existe uma empresa com este documento.",
        listOf(FieldError("documentNumber", "UNIQUE", "Documento já utilizado.")),
    )
}

/** D1–D5: administração de endereços (só ADMIN). */
@Service
class AddressService(
    private val reader: OrganizationReader,
    private val lww: LwwPatcher,
    private val audit: AuditWriter,
    private val scope: ScopeService,
    private val devices: SourceDeviceResolver,
) {
    fun get(id: UUID): AddressDto = reader.loadAddress(id)?.let { reader.addressOf(it) } ?: throw Problems.notFound("Endereço não encontrado.")

    @Transactional
    fun create(body: JsonNode): Pair<AddressDto, Boolean> {
        val parsed = SpecParser.parse(AddressSpecs.fields, body, ParseMode.CREATE, ignore = setOf("id"))
        val errors = FieldErrors().also { it.addAll(parsed.errors) }
        val clientId = readClientId(body, errors)
        val values = LinkedHashMap(parsed.values)
        errors.addAll(OrgRules.validateAddress(values["country"] as String?, values["state"] as String?, values["postalCode"] as String?))
        errors.throwIfAny()

        val companyId = values["companyId"] as UUID
        val id = clientId ?: Uuid7.generate()
        if (clientId != null && lww.existingForCreate("address", id, AddressSpecs.fields, values) { true }) return get(id) to false
        if (!reader.companyExists(companyId)) throw Problems.validation("companyId", "NOT_FOUND", "Empresa não encontrada.")

        val actor = scope.current()
        lww.insert("address", id, AddressSpecs.fields, values, actor.id, devices.resolve(actor.profile))
        audit.record(AuditAction.CREATE, "address", id, addressId = id, changes = AuditWriter.created(values))
        return get(id) to true
    }

    @Transactional
    fun patch(id: UUID, body: JsonNode): AddressDto {
        val parsed = SpecParser.parse(AddressSpecs.fields, body, ParseMode.PATCH, ignore = setOf("baseVersion"))
        val errors = FieldErrors().also { it.addAll(parsed.errors) }
        val baseVersion = BaseVersion.read(body, errors)
        errors.throwIfAny()
        val row = lww.load("address", id, AddressSpecs.fields, forUpdate = true) ?: throw Problems.notFound("Endereço não encontrado.")
        val actor = scope.current()
        val outcome = lww.applyPatch("address", row, AddressSpecs.fields, parsed.values, baseVersion, actor.id, devices.resolve(actor.profile), validate = { merged ->
            val problems = OrgRules.validateAddress(merged["country"] as String?, merged["state"] as String?, merged["postalCode"] as String?)
            if (problems.isNotEmpty()) throw Problems.validation(problems)
        })
        if (outcome.wrote) audit.record(AuditAction.UPDATE, "address", id, addressId = id, changes = AuditWriter.diff(outcome.before, outcome.applied))
        return get(id)
    }

    @Transactional
    fun delete(id: UUID) {
        lww.load("address", id, AddressSpecs.fields, forUpdate = true) ?: throw Problems.notFound("Endereço não encontrado.")
        if (reader.hasActiveAnimals(id)) {
            throw ProblemException(ProblemType.ADDRESS_HAS_ACTIVE_ANIMALS, "Transfira ou inative os animais ativos do endereço antes de excluí-lo.")
        }
        val actor = scope.current()
        lww.softDelete("address", id, actor.id, devices.resolve(actor.profile))
        audit.record(AuditAction.DELETE, "address", id, addressId = id)
    }
}

/** `id` opcional do cliente (UUID v7 ou outro v1–v8 válido, §1.1). */
internal fun readClientId(body: JsonNode, errors: FieldErrors): UUID? {
    val node = body.get("id") ?: return null
    if (node.isNull) return null
    val text = if (node.isString) node.stringValue() else ""
    if (!ClientIds.isValid(text)) {
        errors.add("id", "INVALID_FORMAT", "Identificador (UUID) inválido.")
        return null
    }
    return UUID.fromString(text)
}
