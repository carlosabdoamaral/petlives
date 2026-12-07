package com.carlosamaral.petlives.clinical.application

import com.carlosamaral.petlives.shared.domain.AddressRef
import com.carlosamaral.petlives.shared.domain.AuthorRef
import com.carlosamaral.petlives.shared.domain.Authorship
import com.fasterxml.jackson.annotation.JsonInclude
import java.math.BigDecimal
import java.time.Instant
import java.util.UUID
import tools.jackson.databind.JsonNode

data class ClinicalAnimalRef(val id: UUID, val name: String, val speciesCode: String, val speciesName: String)

/** Faixa usada na comparação (`MeasurementDto.reference`). */
data class ReferenceDto(
    val min: BigDecimal?, val max: BigDecimal?, val unit: String, val validated: Boolean, val rangeCode: String?, val basis: String,
)

data class MeasurementDto(
    val id: UUID, val encounterId: UUID, val animalId: UUID,
    val type: String, val numericValue: BigDecimal?, val unit: String, val method: String?,
    val details: JsonNode, val note: String?, val context: String, val ageGroup: String,
    val referenceStatus: String, val reference: ReferenceDto?,
    val authorship: Authorship,
    val previousVersionId: UUID?, val correctionReason: String?, val divergentCorrection: Boolean, val corrected: Boolean,
    /** Só nas aferições vigentes de `EncounterDto` (§7.1): versões anteriores, da mais recente para a mais antiga. */
    @get:JsonInclude(JsonInclude.Include.NON_NULL) val previousVersions: List<MeasurementDto>? = null,
)

/** `alerts` são `AlertDto` do módulo alerts (a porta devolve `Any`, serializado como está). */
data class MeasurementCreatedResponse(val measurement: MeasurementDto, val alerts: List<Any>)

data class TemplateRefDto(val id: UUID, val code: String, val ruleVersion: Int)

data class AnamnesisDto(
    val id: UUID, val encounterId: UUID, val template: TemplateRefDto, val answers: JsonNode, val freeText: String?,
    val authorship: Authorship,
    val previousVersionId: UUID?, val correctionReason: String?, val divergentCorrection: Boolean, val corrected: Boolean,
)

data class EncounterReferenceDto(
    val quantity: String, val min: BigDecimal?, val max: BigDecimal?, val unit: String, val basis: String,
    val rangeCode: String?, val validated: Boolean, val temperatureRoute: String?,
)

data class EncounterDto(
    val id: UUID, val animal: ClinicalAnimalRef, val address: AddressRef, val vet: AuthorRef, val reason: String?, val notes: String?,
    val status: String, val startedAt: Instant, val finishedAt: Instant?, val authorship: Authorship,
    val measurements: List<MeasurementDto>, val anamnesis: AnamnesisDto?, val alerts: List<Any>, val version: Long,
    val references: List<EncounterReferenceDto>,
)
