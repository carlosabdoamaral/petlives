package com.carlosamaral.petlives.nutrition.application

import com.carlosamaral.petlives.shared.clinicalcommon.ClinicalAnimalRef
import com.carlosamaral.petlives.shared.domain.AuthorRef
import com.carlosamaral.petlives.shared.domain.Authorship
import java.math.BigDecimal
import java.time.Instant
import java.time.LocalDate
import java.util.UUID

data class FoodRefDto(val id: UUID, val name: String)

data class PlanItemDto(
    val id: UUID, val food: FoodRefDto, val quantity: BigDecimal, val unit: String, val scheduleTimes: List<String>, val notes: String?,
)

/** `FeedingPlanVersionDto` (contratos §7.6). */
data class FeedingPlanVersionDto(
    val id: UUID,
    val versionNumber: Int,
    val validFrom: LocalDate,
    val validTo: LocalDate?,
    val effectiveValidTo: LocalDate?,
    val goal: String,
    val instructions: String?,
    val prescribedBy: AuthorRef,
    val changeReason: String?,
    val authorship: Authorship,
    val items: List<PlanItemDto>,
)

data class VersionSummaryDto(val id: UUID, val versionNumber: Int, val validFrom: LocalDate, val effectiveValidTo: LocalDate?)

data class FeedingPlanDto(
    val id: UUID,
    val animal: ClinicalAnimalRef,
    val status: String,
    val currentVersion: FeedingPlanVersionDto,
    val versions: List<VersionSummaryDto>,
)

data class FeedingExecutionDto(
    val id: UUID,
    val planItemId: UUID,
    val scheduledAt: Instant,
    val status: String,
    val actualQuantity: BigDecimal?,
    val notDoneReason: String?,
    val authorship: Authorship,
    val previousVersionId: UUID?,
    val correctionReason: String?,
    val divergentCorrection: Boolean,
    val corrected: Boolean,
)

data class FeedingOccurrence(
    val planItemId: UUID,
    val planVersionId: UUID,
    val food: FoodRefDto,
    val plannedQuantity: BigDecimal,
    val unit: String,
    val scheduledAt: Instant,
    val state: String,
    val lateMinutes: Long?,
    val execution: FeedingExecutionDto?,
)

data class AnimalAdherence(val animal: ClinicalAnimalRef, val expected: Int, val executed: Int, val adherencePercent: Int)

data class AdherenceResponse(
    val from: LocalDate,
    val to: LocalDate,
    val expected: Int,
    val done: Int,
    val partial: Int,
    val notDone: Int,
    val missing: Int,
    val adherencePercent: Int,
    val byAnimal: List<AnimalAdherence>?,
)

data class PendingExecutionItem(
    val animal: ClinicalAnimalRef,
    val food: FoodRefDto,
    val scheduledAt: Instant,
    val state: String,
    val lateMinutes: Long?,
    val planItemId: UUID,
)

// ---- Linhas do pull (sync): cabeçalho, versão e item como entidades separadas (contratos §9.3).

data class FeedingPlanSyncDto(val id: UUID, val animalId: UUID, val addressId: UUID, val status: String, val currentVersionId: UUID?)

data class FeedingPlanVersionSyncDto(
    val id: UUID, val planId: UUID, val versionNumber: Int, val validFrom: LocalDate, val validTo: LocalDate?, val goal: String, val instructions: String?,
    val prescribedBy: AuthorRef, val prescribedAt: Instant, val changeReason: String?,
)

data class FeedingPlanItemSyncDto(
    val id: UUID, val planVersionId: UUID, val foodId: UUID, val quantity: BigDecimal, val unit: String, val scheduleTimes: List<String>, val notes: String?,
)
