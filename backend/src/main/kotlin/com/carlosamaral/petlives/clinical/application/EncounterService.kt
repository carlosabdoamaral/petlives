package com.carlosamaral.petlives.clinical.application

import com.carlosamaral.petlives.shared.clinicalcommon.ClinicalGuard
import com.carlosamaral.petlives.clinical.adapter.persistence.ClinicalRepository
import com.carlosamaral.petlives.clinical.adapter.persistence.EncounterRow
import com.carlosamaral.petlives.clinical.domain.EventTimes
import com.carlosamaral.petlives.organization.application.readClientId
import com.carlosamaral.petlives.shared.audit.AuditAction
import com.carlosamaral.petlives.shared.audit.AuditWriter
import com.carlosamaral.petlives.shared.config.PetlivesProperties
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
import com.carlosamaral.petlives.shared.persistence.KeysetPaginator
import com.carlosamaral.petlives.shared.persistence.SortSpec
import com.carlosamaral.petlives.shared.persistence.sql
import com.carlosamaral.petlives.shared.security.ScopeService
import com.carlosamaral.petlives.shared.web.SourceDeviceResolver
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.UUID
import org.springframework.beans.factory.ObjectProvider
import org.springframework.dao.DuplicateKeyException
import org.springframework.jdbc.core.RowMapper
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import tools.jackson.databind.JsonNode

/** `recordedAt`/`recordedOffline` vêm do sync (no portal: agora e `false`). */
data class WriteOpts(val recordedAt: Instant? = null, val offline: Boolean = false)

data class EncounterFilter(
    val addressId: UUID?, val speciesId: UUID?, val animalId: UUID?, val vetId: UUID?, val status: String?, val hasAlerts: Boolean?,
    val from: String?, val to: String?,
)

/** Datas de filtro: `AAAA-MM-DD` (dia no fuso do sistema) ou instante ISO-8601; `to` por data vale até o fim do dia. */
object TimeBounds {
    fun parse(raw: String?, field: String, errors: FieldErrors, endOfDay: Boolean, zone: ZoneId): Instant? {
        if (raw.isNullOrBlank()) return null
        return try {
            if (raw.length == 10) (LocalDate.parse(raw).let { if (endOfDay) it.plusDays(1) else it }).atStartOfDay(zone).toInstant() else Instant.parse(raw)
        } catch (e: java.time.format.DateTimeParseException) {
            errors.add(field, "INVALID_FORMAT", "Use data (AAAA-MM-DD) ou data e hora ISO-8601 em UTC.", raw)
            null
        }
    }
}

/** E1, E2, E3, E6: atendimentos. */
@Service
class EncounterService(
    private val repo: ClinicalRepository,
    private val mapper: ClinicalMapper,
    private val scope: ScopeService,
    private val guard: ClinicalGuard,
    private val audit: AuditWriter,
    private val devices: SourceDeviceResolver,
    private val paginator: KeysetPaginator,
    private val alerts: ObjectProvider<AlertEvaluationPort>,
    private val json: tools.jackson.databind.ObjectMapper,
    private val clock: Clock,
    private val props: PetlivesProperties,
) {
    private val sorts = listOf(
        SortSpec("-startedAt", "e.started_at", desc = true, sqlType = "timestamptz"),
        SortSpec("startedAt", "e.started_at", desc = false, sqlType = "timestamptz"),
    )

    // ------------------------------------------------------------------ E1, E3

    fun list(filter: EncounterFilter, request: PageRequest): Page<EncounterDto> {
        val errors = FieldErrors()
        val zone = ZoneId.of(props.timezone)
        val from = TimeBounds.parse(filter.from, "from", errors, false, zone)
        val to = TimeBounds.parse(filter.to, "to", errors, true, zone)
        if (filter.status != null && filter.status !in setOf("OPEN", "FINISHED")) errors.add("status", "INVALID_VALUE", "Use OPEN ou FINISHED.", filter.status)
        errors.throwIfAny()

        val scoped = scope.animalFilter("a")
        val params = LinkedHashMap<String, Any?>(scoped.params)
        val where = StringBuilder("WHERE a.deleted_at IS NULL AND ${scoped.sql}")
        filter.addressId?.let { where.append(" AND a.address_id = :addressId"); params["addressId"] = it }
        filter.speciesId?.let { where.append(" AND a.species_id = :speciesId"); params["speciesId"] = it }
        filter.animalId?.let { where.append(" AND e.animal_id = :animalId"); params["animalId"] = it }
        filter.vetId?.let { where.append(" AND e.vet_id = :vetId"); params["vetId"] = it }
        filter.status?.let { where.append(" AND e.status = :status"); params["status"] = it }
        filter.hasAlerts?.let {
            where.append(" AND ${if (it) "" else "NOT "}EXISTS (SELECT 1 FROM alert al WHERE al.encounter_id = e.id AND al.state IN ('OPEN', 'ACKNOWLEDGED'))")
        }
        from?.let { where.append(" AND e.started_at >= :from"); params["from"] = it.sql() }
        to?.let { where.append(" AND e.started_at < :to"); params["to"] = it.sql() }

        val rowMapper = RowMapper<EncounterRow> { rs, _ -> repo.mapEncounter(rs) }
        val page = paginator.page(repo.encounterSelect, "FROM encounter e JOIN animal a ON a.id = e.animal_id $where", params, sorts, request, idExpr = "e.id", mapper = rowMapper)
        return Page(mapper.encountersLight(page.items), page.nextCursor, page.totalCount)
    }

    fun get(id: UUID): EncounterDto = mapper.encounterFull(repo.scopedEncounter(id) ?: throw Problems.notFound("Atendimento não encontrado."))

    // ------------------------------------------------------------------ E2

    @Transactional
    fun create(body: JsonNode, opts: WriteOpts = WriteOpts()): Pair<EncounterDto, Boolean> {
        val user = guard.creator()
        val r = BodyReader.of(body)
        val id = readClientId(body, r.errors)
        val animalId = r.uuid("animalId", required = true)
        val reason = r.string("reason", 300)
        val startedAt = r.instant("startedAt", required = true)
        r.errors.throwIfAny()
        val now = clock.instant()
        if (EventTimes.isInFuture(startedAt!!, now)) throw eventInFuture("startedAt")

        if (id != null) {
            repo.encounterById(id)?.let { existing ->
                if (existing.vetId == user.id && existing.animalId == animalId && existing.startedAt == startedAt) {
                    return mapper.encounterFull(repo.scopedEncounter(id) ?: throw Problems.notFound("Atendimento não encontrado.")) to false
                }
                throw ProblemException(ProblemType.ID_ALREADY_USED, "Este identificador já foi usado por outro registro.")
            }
        }
        val animal = scope.requireAnimal(animalId!!)
        repo.openEncounterId(animalId, user.id)?.let { throw alreadyOpen(it) }
        val newId = id ?: Uuid7.generate()
        try {
            repo.insertEncounter(newId, animalId, animal.addressId, user.id, reason, startedAt, opts.recordedAt ?: now, opts.offline, devices.resolve(user.profile).name)
        } catch (e: DuplicateKeyException) {
            throw repo.openEncounterId(animalId, user.id)?.let { alreadyOpen(it) } ?: e
        }
        audit.record(
            AuditAction.CREATE, "encounter", newId, animal.addressId,
            AuditWriter.created(mapOf("animalId" to animalId, "reason" to reason, "startedAt" to startedAt, "status" to "OPEN")),
        )
        return mapper.encounterFull(repo.scopedEncounter(newId)!!) to true
    }

    private fun alreadyOpen(existingId: UUID) =
        ProblemException(ProblemType.ENCOUNTER_ALREADY_OPEN, "Este animal já tem um atendimento aberto seu (id $existingId). Finalize-o antes de abrir outro.", extras = mapOf("existingEncounterId" to existingId))

    // ------------------------------------------------------------------ E6

    @Transactional
    fun finish(id: UUID, body: JsonNode?, opts: WriteOpts = WriteOpts()): EncounterDto {
        val user = guard.creator()
        val r = BodyReader.of(body ?: json.createObjectNode())
        val finishedAtRaw = r.instant("finishedAt")
        val notesRaw = r.string("notes", 20000)
        r.errors.throwIfAny()
        val e = repo.scopedEncounter(id, forUpdate = true) ?: throw Problems.notFound("Atendimento não encontrado.")
        if (e.vetId != user.id) throw Problems.forbidden("Somente o veterinário do atendimento pode finalizá-lo.")
        if (e.status != "OPEN") throw ProblemException(ProblemType.ENCOUNTER_NOT_OPEN, "O atendimento já foi finalizado.")
        val now = clock.instant()
        val finishedAt = finishedAtRaw ?: now
        if (EventTimes.isInFuture(finishedAt, now)) throw eventInFuture("finishedAt")
        if (finishedAt.isBefore(e.startedAt)) throw Problems.validation("finishedAt", "INVALID_VALUE", "A finalização não pode ser anterior ao início do atendimento.")
        val notes = notesRaw ?: e.notes
        if (!repo.hasVigenteMeasurement(id) && !repo.hasVigenteAnamnesis(id) && notes.isNullOrBlank()) {
            throw ProblemException(ProblemType.ENCOUNTER_EMPTY, "Registre ao menos uma aferição, a anamnese ou uma observação antes de finalizar.")
        }
        repo.finishEncounter(id, finishedAt, notes, user.id, devices.resolve(user.profile).name)
        audit.record(AuditAction.STATE_CHANGE, "encounter", id, e.addressId, mapOf("status" to mapOf("old" to "OPEN", "new" to "FINISHED")))
        alerts.getIfAvailable()?.onRecordSaved(ClinicalRecordSaved.EncounterFinished(id))
        return mapper.encounterFull(repo.scopedEncounter(id)!!)
    }

    companion object {
        fun eventInFuture(field: String) = ProblemException(
            ProblemType.EVENT_IN_FUTURE, "A data e hora não pode estar no futuro (tolerância de 5 minutos).",
            listOf(FieldError(field, "EVENT_IN_FUTURE", "Informe uma data e hora que não esteja no futuro.")),
        )
    }
}
