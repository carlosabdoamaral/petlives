package com.carlosamaral.petlives.registry.timeline.application

import com.carlosamaral.petlives.clinical.adapter.persistence.ClinicalRepository
import com.carlosamaral.petlives.clinical.application.AnamnesisDto
import com.carlosamaral.petlives.clinical.application.ClinicalMapper
import com.carlosamaral.petlives.clinical.application.MeasurementDto
import com.carlosamaral.petlives.health.adapter.persistence.VaccinationRepository
import com.carlosamaral.petlives.health.application.VaccinationService
import com.carlosamaral.petlives.nutrition.adapter.persistence.NutritionRepository
import com.carlosamaral.petlives.nutrition.application.FeedingExecutionService
import com.carlosamaral.petlives.nutrition.application.FeedingPlanService
import com.carlosamaral.petlives.registry.adapter.persistence.AnimalReader
import com.carlosamaral.petlives.registry.application.AnimalExtrasService
import com.carlosamaral.petlives.registry.timeline.adapter.persistence.TimelineRepository
import com.carlosamaral.petlives.registry.timeline.adapter.persistence.TimelineRow
import com.carlosamaral.petlives.registry.timeline.domain.VersionAccess
import com.carlosamaral.petlives.registry.timeline.domain.VersionChains
import com.carlosamaral.petlives.registry.timeline.domain.VersionSnapshot
import com.carlosamaral.petlives.reproduction.adapter.persistence.ReproductionRepository
import com.carlosamaral.petlives.reproduction.application.ReproductiveEventService
import com.carlosamaral.petlives.shared.clinicalcommon.AuthorshipFactory
import com.carlosamaral.petlives.shared.clinicalcommon.ClinicalGuard
import com.carlosamaral.petlives.shared.clinicalcommon.parseDateParam
import com.carlosamaral.petlives.shared.domain.AuthorRef
import com.carlosamaral.petlives.shared.domain.Authorship
import com.carlosamaral.petlives.shared.domain.FieldError
import com.carlosamaral.petlives.shared.domain.Page
import com.carlosamaral.petlives.shared.domain.PageRequest
import com.carlosamaral.petlives.shared.domain.Problems
import com.carlosamaral.petlives.shared.domain.SourceDevice
import com.carlosamaral.petlives.shared.security.ScopeService
import java.util.UUID
import org.springframework.stereotype.Service
import tools.jackson.databind.JsonNode
import tools.jackson.databind.ObjectMapper
import tools.jackson.databind.node.ObjectNode

private const val DEFAULT_LIMIT = 4
private const val MAX_LIMIT = 50

/** Campos de vínculo e autoria que ficam fora de `VersionSnapshot.data` (só os campos de valor da versão ficam). */
private val ENVELOPE = setOf(
    "id", "animal", "animalId", "encounterId", "planItemId", "authorship", "previousVersionId", "correctionReason", "divergentCorrection", "corrected",
    "previousVersions", "reference",
)

/**
 * H1: linha do tempo do animal (ADR-010). A visão `animal_timeline_v` entrega a página por `(event_at DESC, record_id DESC)`;
 * os detalhes de cada tipo e as cadeias de versões anteriores são carregados em lote pelos módulos donos dos dados, que
 * também montam os DTOs (variante do perfil incluída: observador sem tutor e sem identidade de autor TUTOR).
 */
@Service
class TimelineService(
    private val repo: TimelineRepository,
    private val scope: ScopeService,
    private val guard: ClinicalGuard,
    private val authorship: AuthorshipFactory,
    private val clinical: ClinicalRepository,
    private val clinicalMapper: ClinicalMapper,
    private val vaccinationRepo: VaccinationRepository,
    private val vaccinations: VaccinationService,
    private val reproductionRepo: ReproductionRepository,
    private val reproduction: ReproductiveEventService,
    private val nutritionRepo: NutritionRepository,
    private val executions: FeedingExecutionService,
    private val plans: FeedingPlanService,
    private val animalExtras: AnimalExtrasService,
    private val mapper: ObjectMapper,
) {
    /** Blocos de detalhe de um item, mais os indicadores de correção do registro. */
    private class Detail(
        val corrected: Boolean, val divergent: Boolean,
        val encounter: TimelineEncounter? = null, val vaccination: JsonNode? = null, val reproductiveEvent: JsonNode? = null,
        val feedingExecution: JsonNode? = null, val feedingPlanVersion: com.carlosamaral.petlives.nutrition.application.FeedingPlanVersionDto? = null,
        val coatChange: com.carlosamaral.petlives.registry.application.CoatHistoryDto? = null,
    )

    fun timeline(animalId: UUID, kinds: List<String>?, from: String?, to: String?, cursor: String?, limit: Int?): Page<TimelineItem> {
        scope.requireAnimal(animalId)
        val wanted = kinds.orEmpty().map { it.trim().uppercase() }.filter { it.isNotEmpty() }
        val unknown = wanted.filter { it !in TIMELINE_KINDS }
        if (unknown.isNotEmpty()) {
            throw Problems.validation(listOf(FieldError("kinds", "INVALID_VALUE", "Tipo inválido. Aceitos: ${TIMELINE_KINDS.joinToString(", ")}.", unknown.first())))
        }
        val fromDay = parseDateParam("from", from)
        val toDay = parseDateParam("to", to)
        if (fromDay != null && toDay != null && toDay.isBefore(fromDay)) throw Problems.validation("to", "OUT_OF_RANGE", "O fim não pode ser anterior ao início.")
        val request = PageRequest(cursor?.takeIf { it.isNotBlank() }, (limit ?: DEFAULT_LIMIT).coerceIn(1, MAX_LIMIT), null)
        val page = repo.page(
            animalId, wanted, fromDay?.atStartOfDay(guard.zone)?.toInstant(), toDay?.plusDays(1)?.atStartOfDay(guard.zone)?.toInstant(), request,
        )

        val byKind = page.items.groupBy({ it.kind }, { it.recordId })
        val details = HashMap<UUID, Detail>()
        byKind["ENCOUNTER"]?.let { details += encounters(it) }
        byKind["VACCINATION"]?.let { details += vaccinationDetails(it) }
        byKind["REPRODUCTIVE_EVENT"]?.let { details += reproductiveDetails(it) }
        byKind["FEEDING_EXECUTION"]?.let { details += executionDetails(it) }
        byKind["FEEDING_PLAN_VERSION"]?.let { details += planVersionDetails(it) }
        byKind["COAT_CHANGE"]?.let { details += coatDetails(it) }

        val authors = authorship.authors(page.items.map { it.authorId })
        val items = page.items.mapNotNull { row -> details[row.recordId]?.let { item(row, it, authors) } }
        return Page(items, page.nextCursor, page.totalCount)
    }

    private fun item(row: TimelineRow, d: Detail, authors: Map<UUID, AuthorRef>) = TimelineItem(
        row.recordId, row.kind, row.eventAt, row.recordedAt, row.receivedAt, authorship.author(row.authorId, authors), SourceDevice.valueOf(row.sourceDevice),
        row.recordedOffline, d.corrected, d.divergent, d.encounter, d.vaccination, d.reproductiveEvent, d.feedingExecution, d.feedingPlanVersion, d.coatChange,
    )

    // ------------------------------------------------------------------ nós JSON

    private fun dataOf(dto: Any): JsonNode {
        val node = mapper.valueToTree<ObjectNode>(dto)
        ENVELOPE.forEach { node.remove(it) }
        return node
    }

    private fun withVersions(dto: Any, versions: List<VersionSnapshot>): JsonNode {
        val node = mapper.valueToTree<ObjectNode>(dto)
        node.set("previousVersions", mapper.valueToTree<JsonNode>(versions))
        return node
    }

    private fun <D : Any> access(id: (D) -> UUID, prev: (D) -> UUID?, reason: (D) -> String?, authorship: (D) -> Authorship) =
        VersionAccess(id, prev, reason, authorship) { dataOf(it) }

    // ------------------------------------------------------------------ atendimento

    private fun encounters(ids: List<UUID>): Map<UUID, Detail> {
        val rows = clinical.encountersByIds(ids)
        val allM = clinical.measurementsOfEncounters(ids)
        val allA = clinical.anamnesesOfEncounters(ids)
        val supersededM = allM.filter { it.meta.rejectedByConflictId == null }.mapNotNull { it.meta.previousVersionId }.toSet()
        val currentM = allM.filter { it.meta.rejectedByConflictId == null && it.id !in supersededM }
        val supersededA = allA.filter { it.meta.rejectedByConflictId == null }.mapNotNull { it.meta.previousVersionId }.toSet()
        val currentA = allA.filter { it.meta.rejectedByConflictId == null && it.id !in supersededA }

        val measurements = clinicalMapper.measurements(currentM, allM).groupBy { it.encounterId }
        val anamneses = clinicalMapper.anamneses(allA, allA)
        val anamnesisById = anamneses.associateBy { it.id }
        val currentAnamnesis = currentA.map { it.id }.toSet()
        val anamnesisAccess = access<AnamnesisDto>({ it.id }, { it.previousVersionId }, { it.correctionReason }, { it.authorship })
        val vets = authorship.authors(rows.map { it.vetId })

        return rows.associate { e ->
            val ms = measurements[e.id].orEmpty().map { measurementNode(it) }
            val dtoMs = measurements[e.id].orEmpty()
            val an = anamneses.filter { it.encounterId == e.id && it.id in currentAnamnesis }.lastOrNull()
            val anNode = an?.let { withVersions(it, VersionChains.previousVersions(it, anamnesisById, anamnesisAccess)) }
            val corrected = dtoMs.any { it.previousVersionId != null } || an?.previousVersionId != null
            val divergent = dtoMs.any { it.divergentCorrection } || an?.divergentCorrection == true
            e.id to Detail(corrected, divergent, encounter = TimelineEncounter(e.id, e.reason, e.status, authorship.author(e.vetId, vets), ms, anNode))
        }
    }

    /** `MeasurementDto` já traz a cadeia (`previousVersions`, da mais recente à original); aqui vira `VersionSnapshot[]`. */
    private fun measurementNode(m: MeasurementDto): JsonNode {
        val previous = m.previousVersions.orEmpty()
        val byId = (previous + m.copy(previousVersions = null)).associateBy { it.id }
        val acc = access<MeasurementDto>({ it.id }, { it.previousVersionId }, { it.correctionReason }, { it.authorship })
        return withVersions(m.copy(previousVersions = null), VersionChains.previousVersions(m, byId, acc))
    }

    // ------------------------------------------------------------------ registros com cadeia própria

    /** Carrega as linhas vigentes e as ancestrais de uma tabela com `previous_version_id`. */
    private fun <R> chainRows(table: String, ids: List<UUID>, load: (Collection<UUID>) -> List<R>): Pair<List<R>, List<R>> =
        load(ids) to load(repo.ancestorIds(table, ids))

    private fun vaccinationDetails(ids: List<UUID>): Map<UUID, Detail> {
        val (current, ancestors) = chainRows("vaccination", ids, vaccinationRepo::findAllUnscoped)
        val dtos = vaccinations.dtos(current + ancestors)
        val byId = dtos.associateBy { it.id }
        val acc = access<com.carlosamaral.petlives.health.application.VaccinationDto>({ it.id }, { it.previousVersionId }, { it.correctionReason }, { it.authorship })
        return dtos.filter { it.id in ids }.associate { d ->
            d.id to Detail(d.previousVersionId != null, d.divergentCorrection, vaccination = withVersions(d, VersionChains.previousVersions(d, byId, acc)))
        }
    }

    private fun reproductiveDetails(ids: List<UUID>): Map<UUID, Detail> {
        val (current, ancestors) = chainRows("reproductive_event", ids, reproductionRepo::findAllUnscoped)
        val dtos = reproduction.dtos(current + ancestors)
        val byId = dtos.associateBy { it.id }
        val acc = access<com.carlosamaral.petlives.reproduction.application.ReproductiveEventDto>({ it.id }, { it.previousVersionId }, { it.correctionReason }, { it.authorship })
        return dtos.filter { it.id in ids }.associate { d ->
            d.id to Detail(d.previousVersionId != null, d.divergentCorrection, reproductiveEvent = withVersions(d, VersionChains.previousVersions(d, byId, acc)))
        }
    }

    private fun executionDetails(ids: List<UUID>): Map<UUID, Detail> {
        val (current, ancestors) = chainRows("feeding_execution", ids, nutritionRepo::executionsByIds)
        val dtos = executions.dtos(current + ancestors)
        val byId = dtos.associateBy { it.id }
        val items = nutritionRepo.itemsByIds(current.map { it.planItemId }).associateBy { it.id }
        val acc = access<com.carlosamaral.petlives.nutrition.application.FeedingExecutionDto>({ it.id }, { it.previousVersionId }, { it.correctionReason }, { it.authorship })
        return dtos.filter { it.id in ids }.associate { d ->
            val node = withVersions(d, VersionChains.previousVersions(d, byId, acc))
            val planned = items[d.planItemId]
            if (planned != null && node is ObjectNode) {
                node.put("foodName", planned.foodName)
                node.put("plannedQuantity", planned.quantity)
                node.put("unit", planned.unit)
            }
            d.id to Detail(d.previousVersionId != null, d.divergentCorrection, feedingExecution = node)
        }
    }

    // ------------------------------------------------------------------ registros imutáveis sem correção

    private fun planVersionDetails(ids: List<UUID>): Map<UUID, Detail> =
        plans.versionDtos(nutritionRepo.versionsByIds(ids)).associate { it.id to Detail(false, false, feedingPlanVersion = it) }

    private fun coatDetails(ids: List<UUID>): Map<UUID, Detail> =
        animalExtras.coatHistories(ids).associate { it.id to Detail(false, false, coatChange = it) }
}
