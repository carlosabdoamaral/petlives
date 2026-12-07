package com.carlosamaral.petlives.environment.application

import com.carlosamaral.petlives.shared.domain.AddressRef
import com.carlosamaral.petlives.shared.domain.Authorship
import java.math.BigDecimal
import java.util.UUID

data class ChecklistItemRefDto(val id: UUID, val code: String, val groupLabel: String, val label: String, val critical: Boolean)

data class EnvironmentItemDto(val checklistItem: ChecklistItemRefDto, val rating: String, val note: String?)

data class EnvironmentSummaryDto(val adequate: Int, val partial: Int, val inadequate: Int, val notApplicable: Int)

data class EnvironmentIndexDto(val score: BigDecimal, val band: String)

/** `EnvironmentAssessmentDto` (contratos §7.7). `alerts` = `AlertDto` do módulo alerts (vazio sem o módulo). */
data class EnvironmentAssessmentDto(
    val id: UUID,
    val address: AddressRef,
    val overallNote: String?,
    val items: List<EnvironmentItemDto>,
    val summary: EnvironmentSummaryDto,
    val index: EnvironmentIndexDto?,
    val alerts: List<Any>,
    val authorship: Authorship,
    val previousVersionId: UUID?,
    val correctionReason: String?,
    val corrected: Boolean,
)
