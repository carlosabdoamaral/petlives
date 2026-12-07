package com.carlosamaral.petlives.alerts.application

import com.carlosamaral.petlives.shared.domain.AddressRef
import com.carlosamaral.petlives.shared.domain.AuthorRef
import com.carlosamaral.petlives.shared.domain.CodeLabel
import java.math.BigDecimal
import java.time.Instant
import java.util.UUID
import tools.jackson.databind.JsonNode

data class AlertAnimalRef(val id: UUID, val name: String, val speciesCode: String, val speciesName: String)

data class AlertAckDto(val by: AuthorRef, val at: Instant)
data class AlertResolvedDto(val by: AuthorRef?, val at: Instant, val note: String?)
data class AlertDismissedDto(val by: AuthorRef, val at: Instant, val reason: CodeLabel, val note: String?)

/** `AlertDto` do contrato §3. */
data class AlertDto(
    val id: UUID, val ruleCode: String, val ruleVersion: Int, val ruleDescription: String, val ruleValidated: Boolean,
    val type: String, val severity: String, val state: String,
    val animal: AlertAnimalRef?, val address: AddressRef, val environmentAssessmentId: UUID?, val encounterId: UUID?,
    val downgraded: Boolean, val summary: String,
    val measurementId: UUID?, val measurementType: String?, val observedValue: BigDecimal?, val unit: String?, val context: JsonNode,
    val triggeredAt: Instant,
    val acknowledged: AlertAckDto?, val resolved: AlertResolvedDto?, val dismissed: AlertDismissedDto?,
    val version: Long,
)
