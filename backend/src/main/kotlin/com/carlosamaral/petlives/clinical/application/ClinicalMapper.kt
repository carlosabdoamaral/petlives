package com.carlosamaral.petlives.clinical.application

import com.carlosamaral.petlives.clinical.adapter.persistence.AnamnesisRow
import com.carlosamaral.petlives.clinical.adapter.persistence.ClinicalCatalogReader
import com.carlosamaral.petlives.clinical.adapter.persistence.ClinicalRepository
import com.carlosamaral.petlives.clinical.adapter.persistence.EncounterRow
import com.carlosamaral.petlives.clinical.adapter.persistence.MeasurementRow
import com.carlosamaral.petlives.clinical.adapter.persistence.RowMeta
import com.carlosamaral.petlives.clinical.domain.AgeGroups
import com.carlosamaral.petlives.shared.audit.AuthorRefs
import com.carlosamaral.petlives.shared.config.PetlivesProperties
import com.carlosamaral.petlives.shared.domain.AddressRef
import com.carlosamaral.petlives.shared.domain.AuthorRef
import com.carlosamaral.petlives.shared.domain.Authorship
import com.carlosamaral.petlives.shared.domain.SourceDevice
import com.carlosamaral.petlives.shared.integration.AlertEvaluationPort
import com.carlosamaral.petlives.shared.persistence.uuid
import com.carlosamaral.petlives.shared.security.ScopeService
import java.time.Clock
import java.time.LocalDate
import java.time.ZoneId
import java.util.UUID
import org.springframework.beans.factory.ObjectProvider
import org.springframework.jdbc.core.simple.JdbcClient
import org.springframework.stereotype.Component

/** Monta os DTOs de leitura (web e pull) a partir das linhas, com autores e referências resolvidos em lote. */
@Component
class ClinicalMapper(
    private val repo: ClinicalRepository,
    private val catalog: ClinicalCatalogReader,
    private val references: ReferenceResolver,
    private val authors: AuthorRefs,
    private val scope: ScopeService,
    private val alerts: ObjectProvider<AlertEvaluationPort>,
    private val jdbc: JdbcClient,
    private val clock: Clock,
    private val props: PetlivesProperties,
) {
    /** Observador não vê nome de usuário TUTOR em autoria (§2.2). */
    private val redact: Boolean get() = scope.currentOrNull()?.isObserver == true

    private fun authorship(meta: RowMeta, people: Map<UUID, AuthorRef>) = Authorship(
        meta.createdBy?.let { people[it] } ?: AuthorRef(null, null, null), meta.eventAt, meta.recordedAt, meta.createdAt,
        SourceDevice.valueOf(meta.sourceDevice), meta.recordedOffline,
    )

    // ------------------------------------------------------------------ aferições

    /**
     * @param history linhas anteriores conhecidas (para `previousVersions` e `corrected`); `null` = consulta `corrected` no banco e não monta histórico
     */
    fun measurements(rows: List<MeasurementRow>, history: List<MeasurementRow>? = null): List<MeasurementDto> {
        if (rows.isEmpty()) return emptyList()
        val all = (rows + (history ?: emptyList())).distinctBy { it.id }
        val people = authors.byIds(all.mapNotNull { it.meta.createdBy }, redact)
        val ranges = catalog.rangesByIds(all.mapNotNull { it.referenceRangeId })
        val breeds = catalog.breedWeights(all.filter { it.type == "WEIGHT" }.map { it.animalId })
        val scales = catalog.bcsScalesByCodes(all.filter { it.type == "BCS" }.mapNotNull { it.details.get("bcsScaleCode")?.takeIf { n -> n.isString }?.stringValue() })
        val corrected = if (history != null) all.mapNotNull { it.meta.previousVersionId }.toSet() else repo.correctedIds("measurement", rows.map { it.id })
        val byId = all.associateBy { it.id }

        fun reference(m: MeasurementRow): ReferenceDto? {
            if (m.referenceStatus !in setOf("BELOW", "WITHIN", "ABOVE")) return null
            m.referenceRangeId?.let { id -> ranges[id]?.let { return ReferenceDto(it.min, it.max, it.unit, it.validated, it.code, "REFERENCE_RANGE") } }
            if (m.type == "WEIGHT") breeds[m.animalId]?.let { return ReferenceDto(it.first, it.second, "kg", it.third, null, "BREED_WEIGHT") }
            if (m.type == "BCS") m.details.get("bcsScaleCode")?.stringValue()?.let { code -> scales[code]?.let { return ReferenceDto(it.idealMin, it.idealMax, "score", it.validated, it.code, "BCS_SCALE") } }
            return null
        }

        fun dto(m: MeasurementRow, versions: List<MeasurementDto>?) = MeasurementDto(
            m.id, m.encounterId, m.animalId, m.type, m.numericValue, m.unit, m.method, m.details, m.note, m.context, m.ageGroup, m.referenceStatus, reference(m),
            authorship(m.meta, people), m.meta.previousVersionId, m.meta.correctionReason, m.meta.divergent, m.id in corrected, versions,
        )

        return rows.map { m ->
            val versions = if (history == null) null else generateSequence(m.meta.previousVersionId?.let { byId[it] }) { it.meta.previousVersionId?.let { id -> byId[id] } }.map { dto(it, null) }.toList()
            dto(m, versions)
        }
    }

    // ------------------------------------------------------------------ anamnese

    fun anamneses(rows: List<AnamnesisRow>, history: List<AnamnesisRow>? = null): List<AnamnesisDto> {
        if (rows.isEmpty()) return emptyList()
        val people = authors.byIds(rows.mapNotNull { it.meta.createdBy }, redact)
        val templates = catalog.templates(rows.map { it.templateId })
        val corrected = if (history != null) history.mapNotNull { it.meta.previousVersionId }.toSet() else repo.correctedIds("anamnesis", rows.map { it.id })
        return rows.map { a ->
            val t = templates.getValue(a.templateId)
            AnamnesisDto(
                a.id, a.encounterId, TemplateRefDto(t.id, t.code, a.templateVersion), a.answers, a.freeText, authorship(a.meta, people),
                a.meta.previousVersionId, a.meta.correctionReason, a.meta.divergent, a.id in corrected,
            )
        }
    }

    // ------------------------------------------------------------------ atendimento

    private data class Refs(val animal: ClinicalAnimalRef, val address: AddressRef)

    private fun refs(rows: List<EncounterRow>): Map<UUID, Refs> {
        if (rows.isEmpty()) return emptyMap()
        return jdbc.sql(
            "SELECT a.id, a.name, sp.code, sp.name AS sp_name, ad.id AS address_id, ad.name AS address_name, ad.company_id FROM animal a " +
                "JOIN species sp ON sp.id = a.species_id JOIN address ad ON ad.id = a.address_id WHERE a.id IN (:ids)",
        ).param("ids", rows.map { it.animalId }.toSet()).query { rs, _ ->
            rs.uuid("id") to Refs(ClinicalAnimalRef(rs.uuid("id"), rs.getString("name"), rs.getString("code"), rs.getString("sp_name")),
                AddressRef(rs.uuid("address_id"), rs.getString("address_name"), rs.uuid("company_id")))
        }.list().toMap()
    }

    /** Versão enxuta (lista E1, pull): sem aferições, anamnese, alertas e referências. */
    fun encountersLight(rows: List<EncounterRow>): List<EncounterDto> {
        if (rows.isEmpty()) return emptyList()
        val refs = refs(rows)
        val people = authors.byIds(rows.flatMap { listOfNotNull(it.createdBy, it.vetId) }, redact)
        return rows.map { e -> build(e, refs.getValue(e.animalId), people, emptyList(), null, emptyList(), emptyList()) }
    }

    /** E3, respostas de E2/E6: aferições vigentes (com `previousVersions`), anamnese vigente, alertas ativos e referências. */
    fun encounterFull(e: EncounterRow): EncounterDto {
        val refs = refs(listOf(e)).getValue(e.animalId)
        val people = authors.byIds(listOfNotNull(e.createdBy, e.vetId), redact)
        val allM = repo.measurementsOfEncounter(e.id)
        val corrected = allM.mapNotNull { it.meta.previousVersionId }.toSet()
        val vigenteM = allM.filter { it.id !in corrected && it.meta.rejectedByConflictId == null }
        val measurements = measurements(vigenteM, allM)
        val allA = repo.anamnesesOfEncounter(e.id)
        val correctedA = allA.mapNotNull { it.meta.previousVersionId }.toSet()
        val anamnesis = anamneses(allA.filter { it.id !in correctedA && it.meta.rejectedByConflictId == null }, allA).lastOrNull()
        val activeAlerts = alerts.getIfAvailable()?.activeAlertsForRecord("encounter", e.id) ?: emptyList()
        val animal = catalog.animal(e.animalId)
        val refsList = if (animal == null || scope.currentOrNull()?.isTutor == true) emptyList()
        else {
            val today = LocalDate.now(clock.withZone(ZoneId.of(props.timezone)))
            references.forEncounter(animal, AgeGroups.of(animal.birthDate, today, animal.neonateMaxDays, animal.youngMaxDays), clock.instant())
        }
        return build(e, refs, people, measurements, anamnesis, activeAlerts, refsList)
    }

    private fun build(
        e: EncounterRow, refs: Refs, people: Map<UUID, AuthorRef>, measurements: List<MeasurementDto>, anamnesis: AnamnesisDto?, alerts: List<Any>,
        references: List<EncounterReferenceDto>,
    ) = EncounterDto(
        e.id, refs.animal, refs.address, people[e.vetId] ?: AuthorRef(e.vetId, null, null), e.reason, e.notes, e.status, e.startedAt, e.finishedAt,
        Authorship(e.createdBy?.let { people[it] } ?: AuthorRef(null, null, null), e.startedAt, e.recordedAt, e.createdAt, SourceDevice.valueOf(e.sourceDevice), e.recordedOffline),
        measurements, anamnesis, alerts, e.version, references,
    )
}
