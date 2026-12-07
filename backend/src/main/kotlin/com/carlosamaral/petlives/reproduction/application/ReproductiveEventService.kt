package com.carlosamaral.petlives.reproduction.application

import com.carlosamaral.petlives.reproduction.adapter.persistence.OffspringInsert
import com.carlosamaral.petlives.reproduction.adapter.persistence.RepInsert
import com.carlosamaral.petlives.reproduction.adapter.persistence.RepRow
import com.carlosamaral.petlives.reproduction.adapter.persistence.ReproductionRepository
import com.carlosamaral.petlives.reproduction.adapter.persistence.StateRow
import com.carlosamaral.petlives.reproduction.domain.DerivedStatus
import com.carlosamaral.petlives.reproduction.domain.ReproductionRules
import com.carlosamaral.petlives.reproduction.domain.StateEvent
import com.carlosamaral.petlives.shared.audit.AuditAction
import com.carlosamaral.petlives.shared.audit.AuditWriter
import com.carlosamaral.petlives.shared.clinicalcommon.AuthorshipFactory
import com.carlosamaral.petlives.shared.clinicalcommon.ClinicalAnimalRef
import com.carlosamaral.petlives.shared.clinicalcommon.ClinicalGuard
import com.carlosamaral.petlives.shared.clinicalcommon.ClinicalLookups
import com.carlosamaral.petlives.shared.clinicalcommon.ContentCompare
import com.carlosamaral.petlives.shared.clinicalcommon.CorrectionSupport
import com.carlosamaral.petlives.shared.clinicalcommon.JsonIn
import com.carlosamaral.petlives.shared.clinicalcommon.WriteCtx
import com.carlosamaral.petlives.shared.clinicalcommon.WriteOutcome
import com.carlosamaral.petlives.shared.clinicalcommon.Written
import com.carlosamaral.petlives.shared.clinicalcommon.correctionReason
import com.carlosamaral.petlives.shared.domain.AddressRef
import com.carlosamaral.petlives.shared.domain.AuthorRef
import com.carlosamaral.petlives.shared.domain.FieldErrors
import com.carlosamaral.petlives.shared.domain.Page
import com.carlosamaral.petlives.shared.domain.PageRequest
import com.carlosamaral.petlives.shared.domain.ProblemException
import com.carlosamaral.petlives.shared.domain.ProblemType
import com.carlosamaral.petlives.shared.domain.Problems
import com.carlosamaral.petlives.shared.domain.Uuid7
import com.carlosamaral.petlives.shared.integration.AlertEvaluationPort
import com.carlosamaral.petlives.shared.integration.ClinicalRecordSaved
import com.carlosamaral.petlives.shared.integration.ReproductiveStatusPort
import com.carlosamaral.petlives.shared.integration.ScheduleEvent
import com.carlosamaral.petlives.shared.security.CurrentUser
import com.carlosamaral.petlives.shared.security.ScopeService
import java.time.LocalDate
import java.util.UUID
import org.springframework.beans.factory.ObjectProvider
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import tools.jackson.databind.JsonNode

private const val TABLE = "reproductive_event"
private val TYPES = setOf("HEAT", "NATURAL_MATING", "ARTIFICIAL_INSEMINATION", "PREGNANCY_DIAGNOSIS", "BIRTH", "ABORTION", "WEANING")
private val SEXES = setOf("MALE", "FEMALE", "UNKNOWN")

/** Cobertura, IA ou diagnóstico positivo: origem do parto previsto (EXPECTED_PARTURITION). */
private fun isPregnancySource(type: String, diagnosisResult: String?) =
    type == "NATURAL_MATING" || type == "ARTIFICIAL_INSEMINATION" || (type == "PREGNANCY_DIAGNOSIS" && diagnosisResult == "POSITIVE")

/** Q1–Q3 e R4: eventos reprodutivos, estado derivado e partos previstos (RF-M15, RF-W10). */
@Service
class ReproductiveEventService(
    private val repo: ReproductionRepository,
    private val guard: ClinicalGuard,
    private val scope: ScopeService,
    private val audit: AuditWriter,
    private val corrections: CorrectionSupport,
    private val content: ContentCompare,
    private val authorship: AuthorshipFactory,
    private val lookups: ClinicalLookups,
    private val alertPort: ObjectProvider<AlertEvaluationPort>,
) : ReproductiveStatusPort {

    // ------------------------------------------------------------------ leitura

    /** Q2: estado derivado e eventos vigentes do animal (S-TUTOR). */
    fun forAnimal(animalId: UUID): AnimalReproductionResponse {
        val animal = scope.requireAnimal(animalId)
        return AnimalReproductionResponse(status(animal.id, animal.sex), dtos(repo.eventsOf(animal.id)))
    }

    /** Porta usada pela ficha do animal (registry). */
    override fun statusOf(animalId: UUID, sex: String): Any = status(animalId, sex)

    fun status(animalId: UUID, sex: String): ReproductiveStatusDto {
        val derived = if (sex == "FEMALE") {
            val latest = repo.latestState(animalId)
            // Janelas da referência ativa (REV-07); sem referência, a gravada no evento.
            val lactation = if (latest?.type == "BIRTH") repo.lactationConfig(animalId) else null
            ReproductionRules.deriveStatus(sex, latest?.let(::toStateEvent), guard.today(), lactation?.postpartumDays ?: latest?.postpartumDays, lactation)
        } else {
            ReproductionRules.deriveStatus(sex, null, guard.today(), null)
        }
        return toStatus(derived)
    }

    private fun toStatus(d: DerivedStatus) =
        ReproductiveStatusDto(d.status.name, d.sinceEvent?.id, d.sinceEvent?.eventDate, d.expectedBirthDate, d.gestationDay, d.gestationLengthDays)

    private fun toStateEvent(r: StateRow) = StateEvent(r.id, r.type, r.diagnosisResult, guard.localDate(r.eventAt), r.expectedBirthDate, r.meanDays, r.offspringAlive)

    /** Q3. */
    fun expectedBirths(addressId: UUID?, speciesId: UUID?, horizonDays: Int?, request: PageRequest): Page<ExpectedBirthItem> {
        val horizon = horizonDays ?: 60
        if (horizon < 0 || horizon > 3650) throw Problems.validation("horizonDays", "OUT_OF_RANGE", "Use de 0 a 3650 dias.")
        val today = guard.today()
        val page = repo.expectedBirths(addressId, speciesId, today, horizon, request)
        val animals = lookups.animalRefs(page.items.map { it.animalId })
        val items = page.items.map { r ->
            ExpectedBirthItem(
                animals.getValue(r.animalId), AddressRef(r.addressId, r.addressName, r.companyId), r.expectedBirthDate,
                ReproductionRules.gestationDay(r.expectedBirthDate, r.meanDays, today), r.meanDays,
                if (r.type == "PREGNANCY_DIAGNOSIS") "PREGNANT" else "BRED", r.eventId,
            )
        }
        return Page(items, page.nextCursor, page.totalCount)
    }

    fun dtos(rows: List<RepRow>): List<ReproductiveEventDto> {
        if (rows.isEmpty()) return emptyList()
        val animals = lookups.animalRefs(rows.map { it.animalId } + rows.mapNotNull { it.sireAnimalId })
        val authors = authorship.authors(rows.map { it.meta.createdBy })
        val offspring = repo.offspringOf(rows.filter { it.type == "BIRTH" }.map { it.id })
        return rows.map { r ->
            ReproductiveEventDto(
                r.id, animals.getValue(r.animalId), r.type, r.sireAnimalId?.let { animals[it] },
                r.sireExternalName?.let { SireExternalDto(it, r.sireExternalRegistry) }, r.semenCode, r.technicianName, r.diagnosisMethod, r.diagnosisResult,
                r.gestationalAgeDays, r.expectedBirthDate, r.birthType, r.offspringTotal, r.offspringAlive, r.offspringStillborn,
                offspring[r.id].orEmpty(), r.note, authorship.authorship(r.meta, authors), r.previousVersionId, r.correctionReason, r.divergent, r.corrected,
            )
        }
    }

    // ------------------------------------------------------------------ escrita

    /** Q1: só VET (ADMIN → 403 `admin-cannot-record-clinical`). */
    @Transactional
    fun create(body: JsonNode, ctx: WriteCtx = WriteCtx.WEB): Written<ReproductiveEventDto> = write(guard.creator(), body, ctx, null)

    /** R4: VET e ADMIN; 422 `version-rejected`; correção de versão já corrigida vira divergente. Sem `offspring`. */
    @Transactional
    fun correct(baseId: UUID, body: JsonNode, ctx: WriteCtx = WriteCtx.WEB): Written<ReproductiveEventDto> {
        val user = guard.corrector()
        val base = repo.find(baseId) ?: throw Problems.notFound("Evento reprodutivo não encontrado.")
        corrections.requireNotRejected(base.rejectedByConflictId)
        return write(user, body, ctx, base)
    }

    private class OffspringInput(val id: UUID?, val name: String, val sex: String, val coatColorId: UUID?, val markings: String?)

    private fun write(user: CurrentUser, body: JsonNode, ctx: WriteCtx, base: RepRow?): Written<ReproductiveEventDto> {
        val errors = FieldErrors()
        val input = JsonIn(body, errors)
        val id = input.clientId()
        val bodyAnimal = input.uuid("animalId", required = base == null)
        val encounterId = input.uuid("encounterId")
        val type = input.enum("type", TYPES, required = true)
        val eventAt = input.instant("eventAt", required = true)
        val recordedAt = input.instant("recordedAt")
        val sireAnimalId = input.uuid("sireAnimalId")
        val external = input.obj("sireExternal")
        val sireExternalName = external?.str("name", required = true, max = 100)
        val sireExternalRegistry = external?.str("registry", max = 60)
        val semenCode = input.str("semenCode", max = 60)
        val technician = input.str("technicianName", max = 150)
        val method = input.enum("diagnosisMethod", setOf("PALPATION", "ULTRASOUND", "OTHER"))
        val result = input.enum("diagnosisResult", setOf("POSITIVE", "NEGATIVE"))
        val gestationalAge = input.int("gestationalAgeDays", min = 0, max = 400)
        val birthType = input.enum("birthType", setOf("EUTOCIC", "DYSTOCIC", "CESAREAN"))
        val total = input.int("offspringTotal", min = 0, max = 100)
        val alive = input.int("offspringAlive", min = 0, max = 100)
        val stillborn = input.int("offspringStillborn", min = 0, max = 100)
        val note = input.str("note", max = 1000)
        val offspringInputs = input.objects("offspring").map { o ->
            OffspringInput(
                o.clientId(), o.str("name", required = true, min = 1, max = 100) ?: "", o.enum("sex", SEXES, required = true) ?: "UNKNOWN",
                o.uuid("coatColorId"), o.str("markingsDescription", max = 500),
            )
        }
        val reason = if (base != null) input.correctionReason() else null

        if (sireAnimalId != null && external != null) errors.add("sireExternal", "MUTUALLY_EXCLUSIVE", "Informe o reprodutor cadastrado ou o externo, não os dois.")
        if (type == "PREGNANCY_DIAGNOSIS") {
            if (result == null) errors.add("diagnosisResult", "REQUIRED", "Informe o resultado do diagnóstico.")
        } else {
            if (method != null || result != null) errors.add("diagnosisResult", "NOT_APPLICABLE", "Diagnóstico só se aplica ao tipo PREGNANCY_DIAGNOSIS.")
            if (gestationalAge != null) errors.add("gestationalAgeDays", "NOT_APPLICABLE", "Idade gestacional só se aplica ao diagnóstico de gestação.")
        }
        if (type != "BIRTH" && (birthType != null || total != null || alive != null || stillborn != null)) {
            errors.add("offspringTotal", "NOT_APPLICABLE", "Dados de parto só se aplicam ao tipo BIRTH.")
        }
        if (total != null && alive != null && stillborn != null && alive + stillborn != total) {
            errors.add("offspringTotal", "INCONSISTENT", "Nascidos vivos + natimortos deve ser igual ao total de crias.")
        } else if (total != null && (alive == null) != (stillborn == null)) {
            errors.add("offspringTotal", "INCONSISTENT", "Informe nascidos vivos e natimortos juntos com o total.")
        }
        if (base != null && body.has("offspring")) errors.add("offspring", "NOT_EDITABLE", "Crias não são alteradas por correção; cadastre-as pelo animal.")
        if (offspringInputs.isNotEmpty()) {
            if (type != "BIRTH") errors.add("offspring", "NOT_APPLICABLE", "Crias só se aplicam ao tipo BIRTH.")
            else if (alive == null) errors.add("offspringAlive", "REQUIRED", "Informe os nascidos vivos ao cadastrar crias.")
            else if (offspringInputs.size > alive) errors.add("offspring", "OUT_OF_RANGE", "Há mais crias cadastradas do que nascidos vivos.")
        }
        if (base != null && bodyAnimal != null && bodyAnimal != base.animalId) errors.add("animalId", "INVALID_VALUE", "O animal de um evento não pode ser trocado em uma correção.")
        errors.throwIfAny()

        val animal = scope.requireAnimal(base?.animalId ?: bodyAnimal!!)
        type!!
        guard.checkEventAt(eventAt!!)
        if ((type in ReproductionRules.FEMALE_ONLY || type == "HEAT") && animal.sex != "FEMALE") {
            throw ProblemException(ProblemType.INVALID_SEX_FOR_EVENT, "O tipo $type só se aplica a fêmeas.")
        }
        if (sireAnimalId != null) {
            val sire = repo.sire(sireAnimalId)
            if (sire == null || !scope.canSeeAddress(sire.addressId) || sire.id == animal.id) {
                throw ProblemException(ProblemType.INVALID_LINKS, "Reprodutor não encontrado.")
            }
            if (sire.sex != "MALE" || sire.speciesId != animal.speciesId) {
                throw ProblemException(ProblemType.INVALID_LINKS, "O reprodutor deve ser um macho da mesma espécie da fêmea.")
            }
        }
        if (encounterId != null && !lookups.encounterBelongsToAnimal(encounterId, animal.id)) {
            throw ProblemException(ProblemType.INVALID_LINKS, "O atendimento informado não existe ou não é deste animal.")
        }
        offspringInputs.forEach { o ->
            if (o.coatColorId != null && !repo.coatColorBelongsToSpecies(o.coatColorId, animal.speciesId)) {
                throw ProblemException(ProblemType.INVALID_LINKS, "A cor da pelagem não pertence à espécie da mãe.")
            }
        }

        val eventDate = guard.localDate(eventAt)
        val reference = if (type == "NATURAL_MATING" || type == "ARTIFICIAL_INSEMINATION" || type == "PREGNANCY_DIAGNOSIS" || type == "BIRTH") {
            repo.gestationReference(animal.speciesId, repo.breedIdOf(animal.id))
        } else null
        val prior = repo.latestState(animal.id, before = eventAt, exclude = base?.id)
        val inherited = prior?.takeIf { it.type == "NATURAL_MATING" || it.type == "ARTIFICIAL_INSEMINATION" }?.expectedBirthDate
        val expected = ReproductionRules.expectedBirthDate(type, eventDate, result, gestationalAge, reference?.meanDays, inherited)

        val values = mapOf(
            "animal_id" to animal.id, "encounter_id" to encounterId, "type" to type, "sire_animal_id" to sireAnimalId, "sire_external_name" to sireExternalName,
            "sire_external_registry" to sireExternalRegistry, "semen_code" to semenCode, "technician_name" to technician, "diagnosis_method" to method,
            "diagnosis_result" to result, "gestational_age_days" to gestationalAge, "birth_type" to birthType, "offspring_total" to total,
            "offspring_alive" to alive, "offspring_stillborn" to stillborn, "note" to note, "event_at" to eventAt, "previous_version_id" to base?.id,
            "correction_reason" to reason,
        )
        if (id != null) {
            val same = content.existingMatches(TABLE, id, values)
            if (same != null) {
                val existing = repo.findUnscoped(id)!!
                if (!same || existing.animalId != animal.id) throw ProblemException(ctx.idConflict, "O identificador já foi usado por outro registro.")
                return Written(dtos(listOf(existing)).single(), WriteOutcome.EXISTING_SAME)
            }
        }

        val newId = id ?: Uuid7.generate()
        val competing = base?.let { corrections.liveChildren(TABLE, it.id) }.orEmpty()
        val addressId = base?.addressId ?: animal.addressId
        repo.insert(
            RepInsert(
                newId, user.id, guard.sourceDevice(user).name, eventAt, guard.recordedAt(recordedAt), ctx.recordedOffline, base?.id, reason, competing.isNotEmpty(),
                animal.id, addressId, encounterId, type, sireAnimalId, sireExternalName, sireExternalRegistry, semenCode, technician, method, result, gestationalAge,
                expected, reference?.id, birthType, total, alive, stillborn, note,
            ),
        )
        if (base != null) corrections.flagDivergence("reproductive_event", TABLE, base.id, competing, newId, base.addressId, user.id, ctx.syncOperationId)
        audit.record(
            if (base == null) AuditAction.CREATE else AuditAction.CORRECT, "reproductive_event", newId, addressId,
            changes = AuditWriter.created(mapOf("animalId" to animal.id, "type" to type, "expectedBirthDate" to expected, "previousVersionId" to base?.id, "correctionReason" to reason)),
        )
        // Crias nascem na mesma transação do parto: herdam espécie, endereço, mãe, pai (ou externo) e tutor da mãe.
        offspringInputs.forEach { o ->
            val childId = o.id ?: Uuid7.generate()
            if (o.id != null && repo.animalExists(childId)) throw ProblemException(ctx.idConflict, "O identificador da cria já foi usado por outro animal.")
            repo.insertOffspring(
                OffspringInsert(
                    childId, user.id, guard.sourceDevice(user).name, o.name, animal.speciesId, o.sex, eventDate, o.coatColorId, o.markings, animal.tutorId,
                    animal.addressId, animal.id, sireAnimalId, sireExternalName, sireExternalRegistry, newId,
                ),
            )
            audit.record(
                AuditAction.CREATE, "animal", childId, animal.addressId,
                changes = AuditWriter.created(mapOf("name" to o.name, "sex" to o.sex, "speciesId" to animal.speciesId, "motherId" to animal.id, "birthEventId" to newId)),
            )
        }
        notifySchedule(newId, base, type, result, prior)
        return Written(dtos(listOf(repo.findUnscoped(newId)!!)).single(), WriteOutcome.CREATED)
    }

    /** O novo evento vira origem do parto previsto (se for cobertura/IA/diagnóstico positivo); a origem anterior (se outra) fica atendida. */
    private fun notifySchedule(newId: UUID, base: RepRow?, type: String, result: String?, prior: StateRow?) {
        if (type !in ReproductionRules.STATE_TYPES) return
        val port = alertPort.ifAvailable ?: return
        val event = ScheduleEvent.EXPECTED_PARTURITION
        if (isPregnancySource(type, result)) {
            port.onRecordSaved(ClinicalRecordSaved.ScheduleSubjectChanged(newId, base?.id, event, newId))
        } else if (base != null && isPregnancySource(base.type, base.diagnosisResult)) {
            port.onRecordSaved(ClinicalRecordSaved.ScheduleSubjectChanged(newId, base.id, event, base.id))
        }
        if (prior != null && isPregnancySource(prior.type, prior.diagnosisResult) && prior.id != base?.id) {
            port.onRecordSaved(ClinicalRecordSaved.ScheduleSubjectChanged(newId, null, event, prior.id))
        }
    }
}
