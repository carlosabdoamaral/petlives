package com.carlosamaral.petlives.registry.application

import com.carlosamaral.petlives.organization.application.readClientId
import com.carlosamaral.petlives.registry.adapter.persistence.TutorReader
import com.carlosamaral.petlives.shared.audit.AuditAction
import com.carlosamaral.petlives.shared.audit.AuditWriter
import com.carlosamaral.petlives.shared.domain.FieldErrors
import com.carlosamaral.petlives.shared.domain.Page
import com.carlosamaral.petlives.shared.domain.PageRequest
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
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import tools.jackson.databind.JsonNode

/** T1–T5 (ADMIN e VET). Visibilidade S-TUTORREC aplicada no SQL em [TutorReader]. */
@Service
class TutorService(
    private val reader: TutorReader,
    private val lww: LwwPatcher,
    private val audit: AuditWriter,
    private val scope: ScopeService,
    private val devices: SourceDeviceResolver,
) {
    fun list(q: String?, companyId: UUID?, request: PageRequest): Page<TutorDto> = reader.page(q, companyId, request)

    fun get(id: UUID): TutorDto = reader.find(id) ?: throw Problems.notFound("Tutor não encontrado.")

    @Transactional
    fun create(body: JsonNode): Pair<TutorDto, Boolean> {
        val parsed = SpecParser.parse(TutorSpecs.fields, body, ParseMode.CREATE, ignore = setOf("id"))
        val errors = FieldErrors().also { it.addAll(parsed.errors) }
        val clientId = readClientId(body, errors)
        errors.throwIfAny()
        val values = parsed.values
        scope.requireCompany(values["companyId"] as UUID)

        val id = clientId ?: Uuid7.generate()
        if (clientId != null && lww.existingForCreate("tutor", id, TutorSpecs.fields, values) { reader.find(id) != null }) return get(id) to false
        val actor = scope.current()
        lww.insert("tutor", id, TutorSpecs.fields, values, actor.id, devices.resolve(actor.profile))
        audit.record(AuditAction.CREATE, "tutor", id, changes = AuditWriter.created(values, TutorSpecs.masked))
        return get(id) to true
    }

    @Transactional
    fun patch(id: UUID, body: JsonNode): TutorDto {
        val parsed = SpecParser.parse(TutorSpecs.fields, body, ParseMode.PATCH, ignore = setOf("baseVersion"))
        val errors = FieldErrors().also { it.addAll(parsed.errors) }
        val baseVersion = BaseVersion.read(body, errors)
        errors.throwIfAny()
        get(id)
        if (reader.isAnonymized(id)) throw ProblemException(ProblemType.TUTOR_ANONYMIZED, "Tutor anonimizado não pode ser editado.")
        val row = lww.load("tutor", id, TutorSpecs.fields, forUpdate = true) ?: throw Problems.notFound("Tutor não encontrado.")
        val actor = scope.current()
        val outcome = lww.applyPatch("tutor", row, TutorSpecs.fields, parsed.values, baseVersion, actor.id, devices.resolve(actor.profile))
        if (outcome.wrote) audit.record(AuditAction.UPDATE, "tutor", id, changes = AuditWriter.diff(outcome.before, outcome.applied, TutorSpecs.masked))
        return get(id)
    }

    @Transactional
    fun delete(id: UUID) {
        get(id)
        if (reader.hasAnimals(id)) throw ProblemException(ProblemType.TUTOR_HAS_ANIMALS, "Transfira ou exclua os animais do tutor antes de excluí-lo.")
        val actor = scope.current()
        lww.softDelete("tutor", id, actor.id, devices.resolve(actor.profile))
        audit.record(AuditAction.DELETE, "tutor", id)
    }
}
