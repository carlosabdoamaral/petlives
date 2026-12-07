package com.carlosamaral.petlives.registry.application

import com.carlosamaral.petlives.shared.domain.AddressRef
import com.carlosamaral.petlives.shared.domain.AuthorRef
import com.carlosamaral.petlives.shared.domain.Authorship
import com.carlosamaral.petlives.shared.domain.CodeLabel
import com.fasterxml.jackson.annotation.JsonInclude
import com.fasterxml.jackson.annotation.JsonUnwrapped
import java.time.Instant
import java.time.LocalDate
import java.util.UUID

data class TutorDto(
    val id: UUID, val companyId: UUID, val name: String, val phone: String?, val email: String?,
    val animalCount: Long, val anonymized: Boolean, val version: Long,
)

data class TutorRefDto(val id: UUID, val name: String, val phone: String?, val email: String?)
data class SpeciesRefDto(val id: UUID, val code: String, val name: String)
data class BreedRefDto(val id: UUID, val name: String)
data class AlertCountsDto(val critical: Int = 0, val warning: Int = 0, val info: Int = 0)
data class AnimalRefDto(val id: UUID, val name: String, val speciesCode: String, val speciesName: String)
data class ExternalParentDto(val name: String, val registry: String?)

data class AnimalSummaryDto(
    val id: UUID, val name: String, val species: SpeciesRefDto, val breed: BreedRefDto?, val breedKind: String, val sex: String,
    val birthDate: LocalDate?, val birthDateEstimated: Boolean, val ageMonths: Int?, val address: AddressRef,
    val tutor: TutorRefDto?, val tutorRedacted: Boolean, val status: String, val activeAlerts: AlertCountsDto, val validated: Boolean,
)

data class CoatDto(val color: CodeLabel?, val pattern: String?, val hairType: String?, val markingsDescription: String?)
data class CompletenessDto(val percent: Int, val missing: List<CodeLabel>)
data class OpenConflictDto(val field: String, val conflictId: UUID)

data class AnimalIdentifierDto(val id: UUID, val type: String, val value: String, val appliedAt: LocalDate?, val status: String)

data class AnimalDetailDto(
    @get:JsonUnwrapped val summary: AnimalSummaryDto,
    val version: Long,
    val coat: CoatDto,
    val identifiers: List<AnimalIdentifierDto>,
    val breedOrigins: List<BreedRefDto>,
    val mother: AnimalRefDto?, val father: AnimalRefDto?,
    val motherExternal: ExternalParentDto?, val fatherExternal: ExternalParentDto?,
    val reproductiveStatus: Any?,
    val completeness: CompletenessDto,
    val validatedBy: AuthorRef?, val validatedAt: Instant?,
    val openConflicts: List<OpenConflictDto>,
    val createdAt: Instant, val updatedAt: Instant,
)

data class CoatHistoryDto(
    val id: UUID, val coatColor: CodeLabel?, val coatPattern: String?, val hairType: String?, val markingsDescription: String?,
    val changedAt: LocalDate, val note: String?, val authorship: Authorship,
)

@JsonInclude(JsonInclude.Include.ALWAYS)
data class GenealogyAnimalDto(
    val id: UUID, val name: String, val speciesCode: String, val speciesName: String,
    val sex: String?, val birthDate: LocalDate?, val breedName: String?,
)

@JsonInclude(JsonInclude.Include.ALWAYS)
data class GenealogyNodeDto(
    val animal: GenealogyAnimalDto?, val external: ExternalParentDto?, val inScope: Boolean,
    val mother: GenealogyNodeDto?, val father: GenealogyNodeDto?,
)

data class GenealogyResponse(val root: GenealogyNodeDto, val depth: Int, val offspring: List<AnimalRefDto>)
