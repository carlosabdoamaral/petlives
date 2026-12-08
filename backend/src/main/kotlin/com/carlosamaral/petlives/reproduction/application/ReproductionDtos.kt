package com.carlosamaral.petlives.reproduction.application

import com.carlosamaral.petlives.shared.clinicalcommon.ClinicalAnimalRef
import com.carlosamaral.petlives.shared.domain.AddressRef
import com.carlosamaral.petlives.shared.domain.Authorship
import java.time.LocalDate
import java.util.UUID

data class SireExternalDto(val name: String, val registry: String?)

/** `ReproductiveEventDto` (contratos §7.5). */
data class ReproductiveEventDto(
    val id: UUID,
    val animal: ClinicalAnimalRef,
    val type: String,
    val sire: ClinicalAnimalRef?,
    val sireExternal: SireExternalDto?,
    val semenCode: String?,
    val technicianName: String?,
    val diagnosisMethod: String?,
    val diagnosisResult: String?,
    val gestationalAgeDays: Int?,
    val expectedBirthDate: LocalDate?,
    val birthType: String?,
    val offspringTotal: Int?,
    val offspringAlive: Int?,
    val offspringStillborn: Int?,
    val offspring: List<ClinicalAnimalRef>,
    val note: String?,
    val authorship: Authorship,
    val previousVersionId: UUID?,
    val correctionReason: String?,
    val divergentCorrection: Boolean,
    val corrected: Boolean,
)

/** `ReproductiveStatus` (contratos §7.5): estado derivado, nunca armazenado. */
data class ReproductiveStatusDto(
    val status: String,
    val sinceEventId: UUID?,
    val since: LocalDate?,
    val expectedBirthDate: LocalDate?,
    val gestationDay: Int?,
    val gestationLengthDays: Int?,
)

data class AnimalReproductionResponse(val status: ReproductiveStatusDto, val events: List<ReproductiveEventDto>)

data class ExpectedBirthItem(
    val animal: ClinicalAnimalRef,
    val address: AddressRef,
    val expectedBirthDate: LocalDate,
    val gestationDay: Int,
    val gestationLengthDays: Int,
    val status: String,
    val sourceEventId: UUID,
)
