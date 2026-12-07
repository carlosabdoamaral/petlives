package com.carlosamaral.petlives.registry.timeline.application

import com.carlosamaral.petlives.clinical.adapter.persistence.AnimalCtx
import com.carlosamaral.petlives.clinical.adapter.persistence.ClinicalCatalogReader
import com.carlosamaral.petlives.clinical.application.ReferenceResolver
import com.carlosamaral.petlives.clinical.domain.MeasurementRules
import com.carlosamaral.petlives.registry.timeline.adapter.persistence.TimelineRepository
import com.carlosamaral.petlives.shared.clinicalcommon.ClinicalGuard
import com.carlosamaral.petlives.shared.clinicalcommon.parseDateParam
import com.carlosamaral.petlives.shared.domain.FieldError
import com.carlosamaral.petlives.shared.domain.Problems
import com.carlosamaral.petlives.shared.security.ScopeService
import java.math.BigDecimal
import java.time.Clock
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import java.util.UUID
import org.springframework.stereotype.Service

private val SERIES_TYPES = listOf("WEIGHT", "TEMPERATURE", "BCS")

/**
 * H2: série de uma grandeza do animal (peso, temperatura ou ECC) com a faixa de referência por idade. As faixas vêm do banco
 * (raça, `reference_range`, escala de ECC); nada é fixo no código. Peso: sem faixa antes da idade adulta (curvas de crescimento
 * são pós-MVP, contratos §7.3).
 */
@Service
class SeriesService(
    private val repo: TimelineRepository,
    private val scope: ScopeService,
    private val guard: ClinicalGuard,
    private val catalog: ClinicalCatalogReader,
    private val references: ReferenceResolver,
    private val clock: Clock,
) {
    fun series(animalId: UUID, type: String?, from: String?, to: String?): SeriesResponse =
        seriesBetween(animalId, type, parseDateParam("from", from), parseDateParam("to", to))

    /** Mesma série de H2 com o período já interpretado (relatório G1). */
    fun seriesBetween(animalId: UUID, type: String?, fromDay: LocalDate?, toDay: LocalDate?): SeriesResponse {
        scope.requireAnimal(animalId)
        if (type == null || type !in SERIES_TYPES) {
            throw Problems.validation(listOf(FieldError("type", if (type == null) "REQUIRED" else "INVALID_VALUE", "Informe o tipo: ${SERIES_TYPES.joinToString(", ")}.", type)))
        }
        if (fromDay != null && toDay != null && toDay.isBefore(fromDay)) throw Problems.validation("to", "OUT_OF_RANGE", "O fim não pode ser anterior ao início.")
        val animal = catalog.animal(animalId) ?: throw Problems.notFound("Animal não encontrado.")

        val rows = repo.series(animalId, type, fromDay?.atStartOfDay(guard.zone)?.toInstant(), toDay?.plusDays(1)?.atStartOfDay(guard.zone)?.toInstant())
        val points = rows.map { r ->
            val age = animal.birthDate?.let { ChronoUnit.DAYS.between(it, r.eventAt.atZone(guard.zone).toLocalDate()) }?.takeIf { it >= 0 }
            SeriesPoint(r.id, r.eventAt, age, r.value, r.method, r.corrected)
        }
        val last = rows.lastOrNull()
        return SeriesResponse(
            type, MeasurementRules.SI_UNIT.getValue(type), last?.let { SeriesCurrent(it.value, it.eventAt, it.referenceStatus) }, points, bands(animal, type),
        )
    }

    private fun bands(animal: AnimalCtx, type: String): List<SeriesBand> = when (type) {
        "WEIGHT" ->
            if (animal.breedWeightMin == null && animal.breedWeightMax == null) emptyList()
            else listOf(SeriesBand(animal.youngMaxDays?.plus(1), null, animal.breedWeightMin, animal.breedWeightMax, "BREED", animal.breedValidated))
        "TEMPERATURE" -> references.temperatureBands(animal, clock.instant()).map { (band, range) ->
            SeriesBand(band.fromDays, band.toDays, range.min, range.max, "SPECIES", range.validated)
        }
        else -> animal.bcsScaleCode?.let { catalog.bcsScale(it, animal.speciesId) }
            ?.let { listOf(SeriesBand(null, null, it.idealMin, it.idealMax, "BCS_SCALE", it.validated)) }.orEmpty()
    }
}
