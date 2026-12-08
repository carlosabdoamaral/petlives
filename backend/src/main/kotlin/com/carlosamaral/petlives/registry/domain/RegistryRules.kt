package com.carlosamaral.petlives.registry.domain

import com.carlosamaral.petlives.shared.domain.FieldError
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import java.util.UUID

/** Dados mínimos de um ascendente para validar a genealogia. */
data class ParentInfo(val id: UUID, val sex: String, val speciesId: UUID, val birthDate: LocalDate?)

/**
 * Regras de genealogia (contrato N3/N4, 422 `genealogy-invalid`). Puro: quem chama carrega os ascendentes
 * (CTE recursiva até profundidade 10) e passa os conjuntos de ids.
 */
object GenealogyRules {
    const val SELF_ANCESTOR = "SELF_ANCESTOR"
    const val MOTHER_NOT_FEMALE = "MOTHER_NOT_FEMALE"
    const val FATHER_NOT_MALE = "FATHER_NOT_MALE"
    const val SPECIES_MISMATCH = "SPECIES_MISMATCH"
    const val BIRTH_BEFORE_PARENT = "BIRTH_BEFORE_PARENT"

    /**
     * @param motherAncestors ids do pai/mãe e de todos os seus ascendentes (inclui a própria mãe)
     * @param fatherAncestors idem para o pai
     */
    fun validate(
        animalId: UUID,
        speciesId: UUID,
        birthDate: LocalDate?,
        mother: ParentInfo?,
        father: ParentInfo?,
        motherAncestors: Set<UUID> = emptySet(),
        fatherAncestors: Set<UUID> = emptySet(),
    ): List<FieldError> {
        val errors = ArrayList<FieldError>()
        fun common(field: String, parent: ParentInfo, ancestors: Set<UUID>) {
            if (parent.id == animalId || animalId in ancestors) errors += FieldError(field, SELF_ANCESTOR, "O animal não pode ser ascendente de si mesmo.")
            if (parent.speciesId != speciesId) errors += FieldError(field, SPECIES_MISMATCH, "O ascendente deve ser da mesma espécie.")
            if (birthDate != null && parent.birthDate != null && birthDate.isBefore(parent.birthDate)) {
                errors += FieldError(field, BIRTH_BEFORE_PARENT, "O animal não pode ter nascido antes do ascendente.")
            }
        }
        if (mother != null) {
            common("motherId", mother, motherAncestors)
            if (mother.sex != "FEMALE") errors += FieldError("motherId", MOTHER_NOT_FEMALE, "A mãe deve ser uma fêmea.")
        }
        if (father != null) {
            common("fatherId", father, fatherAncestors)
            if (father.sex != "MALE") errors += FieldError("fatherId", FATHER_NOT_MALE, "O pai deve ser um macho.")
        }
        return errors
    }
}

/** Identificações do animal: microchip e SISBOV têm 15 dígitos e nunca se repetem. */
object IdentifierRules {
    val UNIQUE_TYPES = setOf("MICROCHIP", "SISBOV")
    val TYPES = setOf("MICROCHIP", "EAR_TAG", "TATTOO", "PEDIGREE_REGISTRY", "SISBOV", "NAME", "OTHER")
    private val fifteen = Regex("^\\d{15}$")

    /** Remove espaços; para tipos únicos exige 15 dígitos. Devolve o valor normalizado ou o erro. */
    fun normalize(type: String, raw: String, field: String): Pair<String?, FieldError?> {
        val value = raw.trim()
        if (value.isEmpty()) return null to FieldError(field, "REQUIRED", "Informe o valor da identificação.")
        if (type in UNIQUE_TYPES) {
            val digits = value.replace(" ", "")
            return if (fifteen.matches(digits)) digits to null
            else null to FieldError(field, "INVALID_FORMAT", "Deve ter exatamente 15 dígitos.")
        }
        if (value.length > 60) return null to FieldError(field, "INVALID_FORMAT", "Máximo de 60 caracteres.")
        return value to null
    }
}

object AgeRules {
    /** Idade em meses completos; `null` sem data de nascimento ou com data futura. */
    fun ageMonths(birthDate: LocalDate?, today: LocalDate): Int? =
        if (birthDate == null || birthDate.isAfter(today)) null else ChronoUnit.MONTHS.between(birthDate, today).toInt()
}
