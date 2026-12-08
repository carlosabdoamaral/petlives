package com.carlosamaral.petlives.clinical.application

import com.carlosamaral.petlives.shared.clinicalcommon.ClinicalGuard
import com.carlosamaral.petlives.shared.clinicalcommon.JsonIn
import com.carlosamaral.petlives.clinical.adapter.persistence.AnimalCtx
import com.carlosamaral.petlives.clinical.adapter.persistence.ClinicalCatalogReader
import com.carlosamaral.petlives.clinical.adapter.persistence.ClinicalRepository
import com.carlosamaral.petlives.clinical.adapter.persistence.EncounterRow
import com.carlosamaral.petlives.clinical.adapter.persistence.MeasurementRow
import com.carlosamaral.petlives.clinical.adapter.persistence.RowMeta
import com.carlosamaral.petlives.clinical.domain.AgeGroups
import com.carlosamaral.petlives.clinical.domain.BcsRules
import com.carlosamaral.petlives.clinical.domain.HardLimitRules
import com.carlosamaral.petlives.clinical.domain.HydrationRules
import com.carlosamaral.petlives.clinical.domain.HydrationSigns
import com.carlosamaral.petlives.clinical.domain.MeasurementRules
import com.carlosamaral.petlives.clinical.domain.Pt
import com.carlosamaral.petlives.shared.audit.AuditAction
import com.carlosamaral.petlives.shared.audit.AuditWriter
import com.carlosamaral.petlives.shared.config.PetlivesProperties
import com.carlosamaral.petlives.shared.domain.FieldError
import com.carlosamaral.petlives.shared.domain.ProblemException
import com.carlosamaral.petlives.shared.domain.ProblemType
import com.carlosamaral.petlives.shared.domain.Problems
import com.carlosamaral.petlives.shared.domain.Uuid7
import com.carlosamaral.petlives.shared.integration.AlertEvaluationPort
import com.carlosamaral.petlives.shared.integration.ClinicalRecordSaved
import com.carlosamaral.petlives.shared.integration.SyncConflictRecorder
import com.carlosamaral.petlives.shared.security.CurrentUser
import com.carlosamaral.petlives.shared.security.ScopeService
import com.carlosamaral.petlives.shared.web.SourceDeviceResolver
import java.math.BigDecimal
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.UUID
import org.springframework.beans.factory.ObjectProvider
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import tools.jackson.databind.JsonNode
import tools.jackson.databind.ObjectMapper
import tools.jackson.databind.node.ObjectNode

data class MeasurementWrite(val response: MeasurementCreatedResponse, val created: Boolean, val divergent: Boolean = false)

/** E4 (aferição) e R1 (correção). O núcleo é o mesmo do sync (contratos §7.1, §9.2). */
@Service
class MeasurementService(
    private val repo: ClinicalRepository,
    private val catalog: ClinicalCatalogReader,
    private val references: ReferenceResolver,
    private val mapper: ClinicalMapper,
    private val scope: ScopeService,
    private val guard: ClinicalGuard,
    private val audit: AuditWriter,
    private val devices: SourceDeviceResolver,
    private val alerts: ObjectProvider<AlertEvaluationPort>,
    private val conflicts: ObjectProvider<SyncConflictRecorder>,
    private val json: ObjectMapper,
    private val clock: Clock,
    private val props: PetlivesProperties,
) {
    private val zone: ZoneId get() = ZoneId.of(props.timezone)

    // ------------------------------------------------------------------ pontos de entrada

    @Transactional
    fun create(encounterId: UUID, body: JsonNode, opts: WriteOpts = WriteOpts()): MeasurementWrite {
        val user = guard.creator()
        val encounter = repo.scopedEncounter(encounterId, forUpdate = true) ?: throw Problems.notFound("Atendimento não encontrado.")
        if (encounter.status != "OPEN") throw ProblemException(ProblemType.ENCOUNTER_NOT_OPEN, "O atendimento já foi finalizado; use uma correção.")
        return write(user, encounter, null, body, opts)
    }

    @Transactional
    fun correct(measurementId: UUID, body: JsonNode, opts: WriteOpts = WriteOpts()): MeasurementWrite {
        val user = guard.corrector()
        val previous = repo.measurement(measurementId) ?: throw Problems.notFound("Aferição não encontrada.")
        val encounter = repo.scopedEncounter(previous.encounterId) ?: throw Problems.notFound("Aferição não encontrada.")
        scope.requireAnimal(previous.animalId)
        if (previous.meta.rejectedByConflictId != null) throw ProblemException(ProblemType.VERSION_REJECTED, "Esta versão foi preterida em um conflito e não pode ser corrigida.")
        return write(user, encounter, previous, body, opts)
    }

    /** O registro `id` já existe e o corpo repete o mesmo conteúdo? (idempotência de reenvio e `DUPLICATE` do sync). */
    fun sameContent(row: MeasurementRow, body: JsonNode): Boolean {
        fun text(f: String) = body.get(f)?.takeIf { it.isString }?.stringValue()?.trim()?.ifEmpty { null }
        val numeric = body.get("numericValue")?.takeIf { it.isNumber }?.decimalValue()
        val eventAt = text("eventAt")?.let { runCatching { Instant.parse(it).truncatedTo(java.time.temporal.ChronoUnit.MICROS) }.getOrNull() }
        return (text("type") == null || text("type") == row.type) &&
            (row.type == "BLOOD_PRESSURE" || numeric?.let { MeasurementRules.normalize(it).compareTo(row.numericValue ?: BigDecimal.valueOf(-1)) == 0 } ?: (row.numericValue == null)) &&
            text("method") == row.method && (text("context") ?: "REST") == row.context && text("note") == row.note && eventAt == row.meta.eventAt
    }

    // ------------------------------------------------------------------ núcleo

    private fun write(user: CurrentUser, encounter: EncounterRow, previous: MeasurementRow?, body: JsonNode, opts: WriteOpts): MeasurementWrite {
        val r = JsonIn.of(body)
        val id = r.clientId()
        id?.let { existing ->
            repo.measurement(existing)?.let { row ->
                if (row.encounterId == encounter.id && sameContent(row, body)) return MeasurementWrite(response(row), created = false)
                throw ProblemException(ProblemType.ID_ALREADY_USED, "Este identificador já foi usado por outro registro.")
            }
        }
        val type = previous?.type ?: r.str("type", required = true, max = 30)
        if (previous != null) r.str("type", max = 30)?.let { if (it != previous.type) r.errors.add("type", "IMMUTABLE", "O tipo da aferição não muda em uma correção.", it) }
        if (type != null && type !in MeasurementRules.TYPES) r.errors.add("type", "INVALID_VALUE", "Tipo de aferição inválido.", type)
        val numericIn = r.decimal("numericValue")
        val unit = r.str("unit", max = 10)
        val method = r.str("method", max = 30)
        val detailsIn = r.objectNode("details")
        val note = r.str("note", max = 1000)
        val context = r.str("context", max = 20) ?: "REST"
        if (context !in MeasurementRules.CONTEXTS) r.errors.add("context", "INVALID_VALUE", "Contexto inválido. Aceitos: ${MeasurementRules.CONTEXTS.joinToString(", ")}.", context)
        val eventAt = r.instant("eventAt", required = true)
        val recordedAtIn = r.instant("recordedAt")
        val bodyTypeId = r.uuid("bodyMeasurementTypeId")
        val reason = if (previous != null) r.str("correctionReason", required = true, min = 5, max = 500) else null
        if (type != null && type in MeasurementRules.TYPES) r.errors.addAll(MeasurementRules.validateFormat(type, numericIn, unit, method, detailsIn))
        r.errors.throwIfAny()
        type!!
        val now = clock.instant()
        guard.checkEventAt(eventAt!!)

        val animal = catalog.animal(encounter.animalId) ?: throw Problems.notFound("Animal não encontrado.")
        val ageGroup = AgeGroups.of(animal.birthDate, LocalDate.ofInstant(eventAt, zone), animal.neonateMaxDays, animal.youngMaxDays)
        val details: ObjectNode = (detailsIn?.deepCopy() as? ObjectNode) ?: json.createObjectNode()

        var numeric: BigDecimal? = numericIn
        val formatErrors = ArrayList<FieldError>()
        when (type) {
            "BLOOD_PRESSURE" -> numeric = MeasurementRules.meanSystolic(
                details.get("readings").mapNotNull { it.get("systolic")?.takeIf { n -> n.isNumber }?.decimalValue() }, discardFirst = true,
            )
            "HYDRATION" -> applyHydration(details, numericIn, animal, eventAt)
            "BCS" -> {
                val scale = animal.bcsScaleCode?.let { catalog.bcsScale(it, animal.speciesId) }
                    ?: throw Problems.validation("type", "NO_SCALE", "Não há escala de ECC cadastrada para ${animal.speciesLabel}.")
                if (BcsRules.offStep(numericIn!!, scale)) formatErrors += FieldError("numericValue", "INVALID_VALUE", "O ECC deve seguir o passo de ${Pt.number(scale.step)} da escala.", numericIn)
                details.put("bcsScaleCode", scale.code)
                details.put("scaleMax", scale.max)
                if (formatErrors.isEmpty() && BcsRules.outOfRange(numericIn, scale)) {
                    val message = "Valor fora da escala de ECC (aceito de ${Pt.number(scale.min)} a ${Pt.number(scale.max)}). Verifique a digitação."
                    throw ProblemException(
                        ProblemType.HARD_LIMIT_VIOLATION, message,
                        listOf(FieldError("numericValue", "HARD_LIMIT", message, numericIn, scale.min, scale.max, "score", null)),
                    )
                }
            }
            "WEIGHT" -> if (method == "FORMULA") {
                val code = details.get("weightFormulaCode").stringValue()
                if (!catalog.weightFormulaExists(code, animal.speciesId)) formatErrors += FieldError("details.weightFormulaCode", "INVALID_OPTION", "Fórmula de peso desconhecida para ${animal.speciesLabel}.", code)
            }
            "BODY_MEASUREMENT" -> {
                if (bodyTypeId == null) formatErrors += FieldError("bodyMeasurementTypeId", "REQUIRED", "Informe o tipo de medida corporal.")
                else if (catalog.bodyMeasurementTypeSpecies(bodyTypeId) != animal.speciesId) formatErrors += FieldError("bodyMeasurementTypeId", "INVALID_OPTION", "Tipo de medida corporal inválido para a espécie.", bodyTypeId)
            }
        }
        if (formatErrors.isNotEmpty()) throw Problems.validation(formatErrors)

        // Limite rígido (regra de ouro 5, ADR-004): qualquer grandeza fora do limite bloqueia, com sugestão de digitação.
        val violations = ArrayList<FieldError>()
        for (v in MeasurementRules.limitedValues(type, numeric, details)) {
            val limit = catalog.hardLimit(animal.speciesId, v.quantity) ?: continue
            // REV-04: a sugestão de peso só existe com pesagem anterior; busca-se só quando há violação.
            val previousWeight = if (v.quantity == "WEIGHT" && HardLimitRules.violates(v.value, limit)) catalog.previousWeight(animal.id, eventAt, previous?.id) else null
            HardLimitRules.check(v.field, v.value, limit, animal.speciesLabel, previousWeight)?.let { violations += it }
        }
        if (violations.isNotEmpty()) throw ProblemException(ProblemType.HARD_LIMIT_VIOLATION, violations.first().message, violations)

        val normalized = numeric?.let { MeasurementRules.normalize(it) }
        val resolved = references.resolve(animal, type, method, normalized, ageGroup, eventAt)

        // Correção de versão que já tem correção: aceita e marca as concorrentes (contratos §7, ADR-015).
        val siblings = previous?.let { p -> repo.measurementsByIds(repo.childrenOf("measurement", p.id)).filter { it.meta.rejectedByConflictId == null } } ?: emptyList()
        val divergent = siblings.isNotEmpty()

        val newId = id ?: Uuid7.generate()
        val row = MeasurementRow(
            newId, encounter.id, animal.id, previous?.addressId ?: encounter.addressId, type, normalized, MeasurementRules.SI_UNIT.getValue(type), method, context, details, note,
            resolved.status, ageGroup.name, resolved.rangeId, if (type == "BODY_MEASUREMENT") bodyTypeId else null,
            RowMeta(eventAt, opts.recordedAt ?: recordedAtIn ?: now, opts.offline, now, user.id, devices.resolve(user.profile).name, previous?.id, reason, divergent, null, 1),
        )
        repo.insertMeasurement(row, user.id, row.meta.sourceDevice)
        if (divergent) {
            repo.markDivergent("measurement", siblings.map { it.id })
            conflicts.getIfAvailable()?.recordDivergentCorrection(
                "measurement", previous!!.id, siblings.map { it.id } + newId, row.addressId, user.id, siblings.first().meta.createdBy, null,
            )
        }

        audit.record(
            if (previous == null) AuditAction.CREATE else AuditAction.CORRECT, "measurement", newId, row.addressId,
            AuditWriter.created(mapOf("type" to type, "numericValue" to normalized, "unit" to row.unit, "method" to method, "context" to context, "eventAt" to eventAt, "referenceStatus" to resolved.status)),
            previous?.let { mapOf("previousVersionId" to it.id, "correctionReason" to reason, "divergent" to divergent) },
        )
        val generated = alerts.getIfAvailable()?.onRecordSaved(ClinicalRecordSaved.Measurement(newId, previous?.id)) ?: emptyList()
        return MeasurementWrite(MeasurementCreatedResponse(mapper.measurements(listOf(repo.measurement(newId)!!)).single(), generated), created = true, divergent = divergent)
    }

    private fun response(row: MeasurementRow): MeasurementCreatedResponse =
        MeasurementCreatedResponse(mapper.measurements(listOf(row)).single(), alerts.getIfAvailable()?.activeAlertsForRecord("measurement", row.id) ?: emptyList())

    /** Recalcula os campos informativos de hidratação (contratos §7.1): faixa sugerida e déficit em mL; a faixa de choque nunca é sugerida. */
    private fun applyHydration(details: ObjectNode, confirmed: BigDecimal?, animal: AnimalCtx, eventAt: Instant) {
        val signs = HydrationSigns(
            details.get("skinTurgor")?.stringValue(), details.get("mucousMembranes")?.stringValue(),
            details.get("enophthalmos")?.takeIf { it.isBoolean }?.booleanValue(), details.get("crtSeconds")?.takeIf { it.isNumber }?.decimalValue(),
        )
        val ref = HydrationRules.suggest(signs, catalog.hydrationRefs())
        details.put("suggestedPercent", ref?.let { HydrationRules.suggestedPercent(it) })
        details.put("hydrationReferenceCode", ref?.code)
        details.put("deficitMl", HydrationRules.deficitMl(catalog.latestWeight(animal.id, eventAt), confirmed))
    }
}
