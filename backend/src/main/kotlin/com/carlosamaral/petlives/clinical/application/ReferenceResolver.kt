package com.carlosamaral.petlives.clinical.application

import com.carlosamaral.petlives.clinical.adapter.persistence.AnimalCtx
import com.carlosamaral.petlives.clinical.adapter.persistence.ClinicalCatalogReader
import com.carlosamaral.petlives.clinical.domain.AgeBand
import com.carlosamaral.petlives.clinical.domain.AgeBands
import com.carlosamaral.petlives.clinical.domain.AgeGroup
import com.carlosamaral.petlives.clinical.domain.MeasurementRules
import com.carlosamaral.petlives.clinical.domain.RangePicker
import com.carlosamaral.petlives.clinical.domain.RangeRow
import com.carlosamaral.petlives.clinical.domain.ReferenceRules
import com.carlosamaral.petlives.clinical.domain.SizeClasses
import java.math.BigDecimal
import java.time.Instant
import java.util.UUID
import org.springframework.stereotype.Component

/** Resultado da comparação de uma aferição com a referência (modelo-dados §3.5: `reference_status`, `reference_range_id`). */
data class ResolvedReference(val status: String, val rangeId: UUID?)

/**
 * Resolve a referência de uma aferição: grupo etário, porte, via de temperatura, peso adulto da raça e escala de ECC
 * (regras de ouro 5 e 6: tudo lido do catálogo; a referência nunca bloqueia a gravação).
 */
@Component
class ReferenceResolver(private val catalog: ClinicalCatalogReader) {

    /** Quantidade da tabela `reference_range` alimentada por um tipo de aferição (ou `null` se o tipo não usa faixa). */
    private fun rangeQuantity(type: String): String? = when (type) {
        "TEMPERATURE", "HEART_RATE", "RESPIRATORY_RATE", "CRT" -> type
        "BLOOD_PRESSURE" -> "SYSTOLIC_BP"
        else -> null
    }

    private fun sizeClass(animal: AnimalCtx, at: Instant): String? {
        val rule = animal.sizeClassRule ?: return null
        if (!animal.usesSizeClass) return null
        val breedWeight = SizeClasses.breedAdultWeight(animal.breedWeightMin, animal.breedWeightMax)
        val weight = if (animal.sizeClassBasis == "CURRENT_WEIGHT") catalog.latestWeight(animal.id, at) else breedWeight ?: catalog.latestWeight(animal.id, at)
        return SizeClasses.classify(weight, rule)
    }

    /** Faixa aplicável: tenta o grupo etário do animal e, para filhotes, o de adulto (VET-02); porte padrão se não houver faixa do porte. */
    private fun pickRange(animal: AnimalCtx, quantity: String, ageGroup: AgeGroup, route: String?, at: Instant): RangeRow? {
        val size = lazy { sizeClass(animal, at) }
        for (group in RangePicker.ageGroupsToTry(ageGroup)) {
            val rows = catalog.ranges(animal.speciesId, quantity, group.name)
            if (rows.isEmpty()) continue
            val byRoute = if (quantity == "TEMPERATURE") rows.filter { it.temperatureRoute == route }.ifEmpty { rows.filter { it.temperatureRoute == null } } else rows
            RangePicker.pick(byRoute, if (byRoute.any { it.sizeClass != null }) size.value else null)?.let { return it }
        }
        return null
    }

    fun resolve(animal: AnimalCtx, type: String, method: String?, value: BigDecimal?, ageGroup: AgeGroup, at: Instant): ResolvedReference {
        if (value == null) return ResolvedReference("NO_REFERENCE", null)
        if (type == "TEMPERATURE" && method !in MeasurementRules.COMPARABLE_ROUTES) return ResolvedReference("NOT_COMPARABLE", null)
        when (type) {
            "WEIGHT" -> {
                if (ageGroup != AgeGroup.ADULT || (animal.breedWeightMin == null && animal.breedWeightMax == null)) return ResolvedReference("NO_REFERENCE", null)
                return ResolvedReference(ReferenceRules.status(value, animal.breedWeightMin, animal.breedWeightMax), null)
            }
            "BCS" -> {
                val scale = animal.bcsScaleCode?.let { catalog.bcsScale(it, animal.speciesId) } ?: return ResolvedReference("NO_REFERENCE", null)
                return ResolvedReference(ReferenceRules.status(value, scale.idealMin, scale.idealMax), null)
            }
        }
        val quantity = rangeQuantity(type) ?: return ResolvedReference("NO_REFERENCE", null)
        val range = pickRange(animal, quantity, ageGroup, method, at) ?: return ResolvedReference("NO_REFERENCE", null)
        return ResolvedReference(ReferenceRules.status(value, range.min, range.max), range.id)
    }

    /** `EncounterDto.references`: faixas já resolvidas (grupo etário, porte e via) para mostrar "ref. 60 a 140 bpm" antes de gravar. */
    fun forEncounter(animal: AnimalCtx, ageGroup: AgeGroup, at: Instant): List<EncounterReferenceDto> {
        val out = ArrayList<EncounterReferenceDto>()
        for (quantity in listOf("TEMPERATURE", "HEART_RATE", "RESPIRATORY_RATE", "CRT", "SYSTOLIC_BP")) {
            if (quantity == "TEMPERATURE") {
                val routes = MeasurementRules.COMPARABLE_ROUTES.sorted()
                for (route in routes) pickRange(animal, quantity, ageGroup, route, at)?.takeIf { it.temperatureRoute == route }?.let { out += toRef(quantity, it) }
                // Sem faixa específica da via, a faixa sem via vale para todas e entra uma vez.
                if (out.none { it.quantity == "TEMPERATURE" }) pickRange(animal, quantity, ageGroup, null, at)?.let { out += toRef(quantity, it) }
            } else {
                pickRange(animal, quantity, ageGroup, null, at)?.let { out += toRef(quantity, it) }
            }
        }
        if (ageGroup == AgeGroup.ADULT && (animal.breedWeightMin != null || animal.breedWeightMax != null)) {
            out += EncounterReferenceDto("WEIGHT", animal.breedWeightMin, animal.breedWeightMax, "kg", "BREED_WEIGHT", null, animal.breedValidated, null)
        }
        animal.bcsScaleCode?.let { catalog.bcsScale(it, animal.speciesId) }?.let {
            out += EncounterReferenceDto("BCS", it.idealMin, it.idealMax, "score", "BCS_SCALE", it.code, it.validated, null)
        }
        return out
    }

    /** Faixa de temperatura retal (via comparável de referência) de cada grupo etário do animal: bandas da série H2. */
    fun temperatureBands(animal: AnimalCtx, at: Instant): List<Pair<AgeBand, RangeRow>> =
        AgeBands.of(animal.neonateMaxDays, animal.youngMaxDays).mapNotNull { band ->
            pickRange(animal, "TEMPERATURE", band.group, "RECTAL", at)?.let { band to it }
        }

    private fun toRef(quantity: String, r: RangeRow) =
        EncounterReferenceDto(quantity, r.min, r.max, r.unit, "REFERENCE_RANGE", r.code, r.validated, r.temperatureRoute)
}
