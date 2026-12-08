package com.carlosamaral.petlives.health.application

import com.carlosamaral.petlives.health.adapter.persistence.VaccRow
import com.carlosamaral.petlives.health.adapter.persistence.VaccinationInsert
import com.carlosamaral.petlives.health.adapter.persistence.VaccinationRepository
import com.carlosamaral.petlives.health.domain.VaccinationRules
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
import com.carlosamaral.petlives.shared.domain.FieldError
import com.carlosamaral.petlives.shared.domain.FieldErrors
import com.carlosamaral.petlives.shared.domain.Page
import com.carlosamaral.petlives.shared.domain.PageRequest
import com.carlosamaral.petlives.shared.domain.ProblemException
import com.carlosamaral.petlives.shared.domain.ProblemType
import com.carlosamaral.petlives.shared.domain.Problems
import com.carlosamaral.petlives.shared.domain.Uuid7
import com.carlosamaral.petlives.shared.integration.AlertEvaluationPort
import com.carlosamaral.petlives.shared.integration.ClinicalRecordSaved
import com.carlosamaral.petlives.shared.integration.ScheduleEvent
import com.carlosamaral.petlives.shared.security.CurrentUser
import com.carlosamaral.petlives.shared.security.ScopeService
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import java.util.UUID
import org.springframework.beans.factory.ObjectProvider
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import tools.jackson.databind.JsonNode

private const val TABLE = "vaccination"
private val ROUTES = setOf("SC", "IM", "INTRANASAL", "ORAL", "OTHER")
private val AGENDA_STATUSES = setOf("OVERDUE", "DUE_SOON", "SCHEDULED")

/** V1–V4 e R3: vacinação, próxima dose, carência e agenda sanitária (RF-M14, RF-W09). */
@Service
class VaccinationService(
    private val repo: VaccinationRepository,
    private val guard: ClinicalGuard,
    private val scope: ScopeService,
    private val audit: AuditWriter,
    private val corrections: CorrectionSupport,
    private val content: ContentCompare,
    private val authorship: AuthorshipFactory,
    private val lookups: ClinicalLookups,
    private val alertPort: ObjectProvider<AlertEvaluationPort>,
) {

    // ------------------------------------------------------------------ leitura

    /** V2. */
    fun listForAnimal(animalId: UUID, request: PageRequest): Page<VaccinationDto> {
        scope.requireAnimal(animalId)
        val page = repo.page(animalId, null, null, null, null, null, request)
        return Page(dtos(page.items), page.nextCursor, page.totalCount)
    }

    /** V3. */
    fun list(vaccineId: UUID?, lot: String?, addressId: UUID?, from: LocalDate?, to: LocalDate?, request: PageRequest): Page<VaccinationDto> {
        val page = repo.page(
            null, vaccineId, lot?.trim()?.takeIf { it.isNotEmpty() }, addressId,
            from?.atStartOfDay(guard.zone)?.toInstant(), to?.plusDays(1)?.atStartOfDay(guard.zone)?.toInstant(), request,
        )
        return Page(dtos(page.items), page.nextCursor, page.totalCount)
    }

    /** V4: agenda sanitária (`OVERDUE`, `DUE_SOON`, `SCHEDULED`) com a antecedência `species.vaccine_alert_lead_days`. */
    fun agenda(addressId: UUID?, speciesId: UUID?, status: String?, horizonDays: Int?, request: PageRequest): Page<VaccineAgendaItem> {
        if (status != null && status !in AGENDA_STATUSES) throw Problems.validation("status", "INVALID_VALUE", "Aceitos: ${AGENDA_STATUSES.joinToString(", ")}.")
        val horizon = horizonDays ?: 30
        if (horizon < 0 || horizon > 3650) throw Problems.validation("horizonDays", "OUT_OF_RANGE", "Use de 0 a 3650 dias.")
        val today = guard.today()
        val page = repo.agenda(addressId, speciesId, status, today, horizon, request)
        val animals = lookups.animalRefs(page.items.map { it.animalId })
        val items = page.items.map { r ->
            val st = VaccinationRules.agendaStatus(r.dueDate, today, r.leadDays)
            val delta = ChronoUnit.DAYS.between(today, r.dueDate)
            VaccineAgendaItem(
                animals.getValue(r.animalId), AddressRef(r.addressId, r.addressName, r.companyId), AgendaVaccineDto(r.vaccineId, r.vaccineName),
                r.doseLabel, r.dueDate, st.name, if (delta < 0) -delta else null, if (delta >= 0) delta else null, r.lastVaccinationId,
            )
        }
        return Page(items, page.nextCursor, page.totalCount)
    }

    fun dtos(rows: List<VaccRow>): List<VaccinationDto> {
        if (rows.isEmpty()) return emptyList()
        val animals = lookups.animalRefs(rows.map { it.animalId })
        val authors = authorship.authors(rows.map { it.meta.createdBy } + rows.map { it.responsibleVetId })
        return rows.map { toDto(it, animals.getValue(it.animalId), authors) }
    }

    private fun toDto(r: VaccRow, animal: ClinicalAnimalRef, authors: Map<UUID, AuthorRef>) = VaccinationDto(
        r.id, animal, VaccineRefDto(r.vaccineId, r.vaccineCode, r.vaccineName), r.doseKind, r.doseLabel ?: "Reforço", r.doseNumber,
        r.milkDays, r.meatDays, VaccinationRules.withdrawalEnd(guard.localDate(r.meta.eventAt), r.milkDays, r.meatDays),
        VaccinationRules.withdrawalEnd(guard.localDate(r.meta.eventAt), r.milkDays, null),
        VaccinationRules.withdrawalEnd(guard.localDate(r.meta.eventAt), null, r.meatDays),
        r.manufacturer, r.lotNumber, r.lotExpiryDate, r.route, r.bodySite, authorship.author(r.responsibleVetId, authors),
        r.nextDoseDueDate, r.nextDoseAdjusted, authorship.authorship(r.meta, authors), r.previousVersionId, r.correctionReason, r.divergent, r.corrected,
    )

    // ------------------------------------------------------------------ escrita

    /** V1: só VET (ADMIN → 403 `admin-cannot-record-clinical`). */
    @Transactional
    fun create(body: JsonNode, ctx: WriteCtx = WriteCtx.WEB): Written<VaccinationDto> = write(guard.creator(), body, ctx, null)

    /** R3: VET e ADMIN; 422 `version-rejected` para versão preterida; correção de versão já corrigida vira divergente. */
    @Transactional
    fun correct(baseId: UUID, body: JsonNode, ctx: WriteCtx = WriteCtx.WEB): Written<VaccinationDto> {
        val user = guard.corrector()
        val base = repo.find(baseId) ?: throw Problems.notFound("Vacinação não encontrada.")
        corrections.requireNotRejected(base.rejectedByConflictId)
        return write(user, body, ctx, base)
    }

    private fun write(user: CurrentUser, body: JsonNode, ctx: WriteCtx, base: VaccRow?): Written<VaccinationDto> {
        val errors = FieldErrors()
        val input = JsonIn(body, errors)
        val id = input.clientId()
        val bodyAnimal = input.uuid("animalId", required = base == null)
        val encounterId = input.uuid("encounterId")
        val vaccineId = input.uuid("vaccineId", required = true)
        val protocolId = input.uuid("doseProtocolId")
        val doseKind = input.enum("doseKind", setOf("SERIES_DOSE", "BOOSTER"), required = true)
        val manufacturer = input.str("manufacturer", max = 120)
        val lotNumber = input.str("lotNumber", required = true, max = 40)
        val lotExpiry = input.date("lotExpiryDate")
        val route = input.enum("route", ROUTES)
        val bodySite = input.str("bodySite", max = 80)
        val eventAt = input.instant("eventAt", required = true)
        val recordedAt = input.instant("recordedAt")
        val requestedNext = input.date("nextDoseDueDate")
        val milk = input.int("milkWithdrawalDays", min = 0, max = 3650)
        val meat = input.int("meatWithdrawalDays", min = 0, max = 3650)
        val reason = if (base != null) input.correctionReason() else null
        if (doseKind == "SERIES_DOSE" && protocolId == null) errors.add("doseProtocolId", "REQUIRED", "Dose de série exige o protocolo da dose.")
        if (doseKind == "BOOSTER" && protocolId != null) errors.add("doseProtocolId", "INVALID_VALUE", "Reforço não usa protocolo de dose.")
        if (base != null && bodyAnimal != null && bodyAnimal != base.animalId) errors.add("animalId", "INVALID_VALUE", "O animal de uma vacinação não pode ser trocado em uma correção.")
        errors.throwIfAny()

        val animal = scope.requireAnimal(base?.animalId ?: bodyAnimal!!)
        guard.checkEventAt(eventAt!!)

        val vaccine = repo.vaccine(vaccineId!!)
        // R-13/REV-09: vacina inativa (descontinuada) ainda pode ser registrada, pois o histórico precisa refletir o que foi aplicado; só não gera agenda.
        if (vaccine == null) throw Problems.validation("vaccineId", "NOT_FOUND", "Vacina não encontrada.")
        if (vaccine.speciesId != animal.speciesId) throw ProblemException(ProblemType.INVALID_LINKS, "A vacina não pertence à espécie do animal.")
        val protocol = protocolId?.let { repo.protocol(it) }
        if (protocolId != null && (protocol == null || (!protocol.active && vaccine.active) || protocol.vaccineId != vaccine.id)) {
            throw ProblemException(ProblemType.INVALID_LINKS, "O protocolo de dose não pertence à vacina informada.")
        }
        if (encounterId != null && !lookups.encounterBelongsToAnimal(encounterId, animal.id)) {
            throw ProblemException(ProblemType.INVALID_LINKS, "O atendimento informado não existe ou não é deste animal.")
        }
        val appliedOn = guard.localDate(eventAt)
        if (lotExpiry != null && lotExpiry.isBefore(appliedOn)) {
            throw ProblemException(
                ProblemType.LOT_EXPIRED, "O lote venceu antes da aplicação.",
                listOf(FieldError("lotExpiryDate", "LOT_EXPIRED", "Lote vencido em $lotExpiry; a aplicação é de $appliedOn.", lotExpiry.toString())),
            )
        }

        val nextStep = if (doseKind == "SERIES_DOSE" && protocol != null) repo.nextProtocolStep(vaccine.id, protocol.step.doseNumber) else null
        val computed = VaccinationRules.nextDoseDate(
            vaccine.generatesSchedule && vaccine.active, doseKind!!, appliedOn, animal.birthDate, nextStep, vaccine.boosterIntervalDays, protocol?.step,
        )
        // REV-09: vacina inativa não gera agenda, nem com data informada à mão.
        val nextDue = if (vaccine.active) requestedNext ?: computed else null
        val adjusted = vaccine.active && requestedNext != null && requestedNext != computed

        val values = mapOf(
            "animal_id" to animal.id, "encounter_id" to encounterId, "vaccine_id" to vaccine.id, "dose_protocol_id" to protocolId, "dose_kind" to doseKind,
            "milk_withdrawal_days" to milk, "meat_withdrawal_days" to meat, "manufacturer" to manufacturer, "lot_number" to lotNumber,
            "lot_expiry_date" to lotExpiry, "route" to route, "body_site" to bodySite, "event_at" to eventAt, "next_dose_due_date" to nextDue,
            "next_dose_adjusted" to adjusted, "previous_version_id" to base?.id, "correction_reason" to reason,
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
        val previousSubject = repo.latestCurrentId(animal.id, vaccine.id)
        // ADMIN não é veterinário responsável: mantém o da versão original (ADR-016).
        val responsible = if (user.isVet) user.id else base!!.responsibleVetId
        repo.insert(
            VaccinationInsert(
                newId, user.id, guard.sourceDevice(user).name, eventAt, guard.recordedAt(recordedAt), ctx.recordedOffline, base?.id, reason, competing.isNotEmpty(),
                animal.id, base?.addressId ?: animal.addressId, encounterId, vaccine.id, protocolId, doseKind, milk, meat, manufacturer, lotNumber!!,
                lotExpiry, route, bodySite, responsible, nextDue, adjusted,
            ),
        )
        if (base != null) corrections.flagDivergence("vaccination", TABLE, base.id, competing, newId, base.addressId, user.id, ctx.syncOperationId)
        audit.record(
            if (base == null) AuditAction.CREATE else AuditAction.CORRECT, "vaccination", newId, base?.addressId ?: animal.addressId,
            changes = AuditWriter.created(mapOf("animalId" to animal.id, "vaccineId" to vaccine.id, "doseKind" to doseKind, "lotNumber" to lotNumber, "nextDoseDueDate" to nextDue, "previousVersionId" to base?.id, "correctionReason" to reason)),
        )
        notifyAgenda(newId, base?.id, previousSubject)
        return Written(dtos(listOf(repo.findUnscoped(newId)!!)).single(), WriteOutcome.CREATED)
    }

    /** O novo registro vira o sujeito da agenda; a última dose anterior (se outra) fica atendida. */
    private fun notifyAgenda(newId: UUID, previousVersionId: UUID?, previousSubject: UUID?) {
        val port = alertPort.ifAvailable ?: return
        port.onRecordSaved(ClinicalRecordSaved.ScheduleSubjectChanged(newId, previousVersionId, ScheduleEvent.VACCINE_NEXT_DOSE_DUE, newId))
        if (previousSubject != null && previousSubject != previousVersionId) {
            port.onRecordSaved(ClinicalRecordSaved.ScheduleSubjectChanged(newId, null, ScheduleEvent.VACCINE_NEXT_DOSE_DUE, previousSubject))
        }
    }
}
