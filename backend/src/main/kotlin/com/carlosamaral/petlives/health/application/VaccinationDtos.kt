package com.carlosamaral.petlives.health.application

import com.carlosamaral.petlives.shared.clinicalcommon.ClinicalAnimalRef
import com.carlosamaral.petlives.shared.domain.AddressRef
import com.carlosamaral.petlives.shared.domain.AuthorRef
import com.carlosamaral.petlives.shared.domain.Authorship
import java.time.LocalDate
import java.util.UUID

data class VaccineRefDto(val id: UUID, val code: String, val name: String)

/** `VaccinationDto` (contratos §7.4). */
data class VaccinationDto(
    val id: UUID,
    val animal: ClinicalAnimalRef,
    val vaccine: VaccineRefDto,
    val doseKind: String,
    val doseLabel: String,
    val doseNumber: Int?,
    val milkWithdrawalDays: Int?,
    val meatWithdrawalDays: Int?,
    val withdrawalEndsAt: LocalDate?,
    val milkWithdrawalEndsAt: LocalDate?,
    val meatWithdrawalEndsAt: LocalDate?,
    val manufacturer: String?,
    val lotNumber: String,
    val lotExpiryDate: LocalDate?,
    val route: String?,
    val bodySite: String?,
    val responsibleVet: AuthorRef,
    val nextDoseDueDate: LocalDate?,
    val nextDoseAdjusted: Boolean,
    val authorship: Authorship,
    val previousVersionId: UUID?,
    val correctionReason: String?,
    val divergentCorrection: Boolean,
    val corrected: Boolean,
)

data class AgendaVaccineDto(val id: UUID, val name: String)

/** `VaccineAgendaItem` (contratos §7.4). `doseLabel` = rótulo da dose que vence (próxima do protocolo, ou "Reforço"). */
data class VaccineAgendaItem(
    val animal: ClinicalAnimalRef,
    val address: AddressRef,
    val vaccine: AgendaVaccineDto,
    val doseLabel: String,
    val dueDate: LocalDate,
    val status: String,
    val daysOverdue: Long?,
    val daysUntil: Long?,
    val lastVaccinationId: UUID,
)
