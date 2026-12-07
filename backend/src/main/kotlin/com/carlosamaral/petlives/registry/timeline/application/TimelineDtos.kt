package com.carlosamaral.petlives.registry.timeline.application

import com.carlosamaral.petlives.nutrition.application.FeedingPlanVersionDto
import com.carlosamaral.petlives.registry.application.CoatHistoryDto
import com.carlosamaral.petlives.shared.domain.AuthorRef
import com.carlosamaral.petlives.shared.domain.SourceDevice
import com.fasterxml.jackson.annotation.JsonInclude
import java.math.BigDecimal
import java.time.Instant
import java.util.UUID
import tools.jackson.databind.JsonNode

/** `TimelineKind` (contratos §3). */
val TIMELINE_KINDS = listOf("ENCOUNTER", "VACCINATION", "REPRODUCTIVE_EVENT", "FEEDING_EXECUTION", "FEEDING_PLAN_VERSION", "COAT_CHANGE")

/**
 * `TimelineItem` (contratos §7.3). Os blocos por tipo de registro são o DTO do módulo dono (já na variante do perfil, §2) mais
 * `previousVersions`; por isso são árvores JSON montadas a partir desses DTOs e só o bloco do tipo do item vem preenchido.
 */
data class TimelineItem(
    val id: UUID,
    val kind: String,
    val eventAt: Instant,
    val recordedAt: Instant,
    val receivedAt: Instant,
    val author: AuthorRef,
    val sourceDevice: SourceDevice,
    val recordedOffline: Boolean,
    val corrected: Boolean,
    val divergentCorrection: Boolean,
    @get:JsonInclude(JsonInclude.Include.NON_NULL) val encounter: TimelineEncounter? = null,
    @get:JsonInclude(JsonInclude.Include.NON_NULL) val vaccination: JsonNode? = null,
    @get:JsonInclude(JsonInclude.Include.NON_NULL) val reproductiveEvent: JsonNode? = null,
    @get:JsonInclude(JsonInclude.Include.NON_NULL) val feedingExecution: JsonNode? = null,
    @get:JsonInclude(JsonInclude.Include.NON_NULL) val feedingPlanVersion: FeedingPlanVersionDto? = null,
    @get:JsonInclude(JsonInclude.Include.NON_NULL) val coatChange: CoatHistoryDto? = null,
)

/** `measurements` são `MeasurementDto` e `anamnesis` é `AnamnesisDto`, cada um com `previousVersions: VersionSnapshot[]`. */
data class TimelineEncounter(
    val id: UUID,
    val reason: String?,
    val status: String,
    val vet: AuthorRef,
    val measurements: List<JsonNode>,
    val anamnesis: JsonNode?,
)

data class SeriesCurrent(val value: BigDecimal, val eventAt: Instant, val referenceStatus: String)

data class SeriesPoint(
    val measurementId: UUID,
    val eventAt: Instant,
    val ageDays: Long?,
    val value: BigDecimal,
    val method: String?,
    val corrected: Boolean,
)

/** `basis`: `BREED` (peso adulto da raça), `SPECIES` (faixa de referência da espécie) ou `BCS_SCALE`. */
data class SeriesBand(
    val fromAgeDays: Int?,
    val toAgeDays: Int?,
    val min: BigDecimal?,
    val max: BigDecimal?,
    val basis: String,
    val validated: Boolean,
)

data class SeriesResponse(
    val type: String,
    val unit: String,
    val current: SeriesCurrent?,
    val points: List<SeriesPoint>,
    val referenceBand: List<SeriesBand>,
)
