package com.carlosamaral.petlives.registry.application

import com.carlosamaral.petlives.shared.persistence.FieldSpec
import com.carlosamaral.petlives.shared.persistence.FieldType
import java.math.BigDecimal

private fun n(v: Int) = BigDecimal(v)

object TutorSpecs {
    val fields = listOf(
        FieldSpec("companyId", "company_id", FieldType.UUID, required = true, nullable = false, patchable = false),
        FieldSpec("name", "name", FieldType.STRING, required = true, nullable = false, min = n(2), max = n(150)),
        FieldSpec("phone", "phone", FieldType.STRING, pattern = Regex("^\\+?[0-9 ()-]{8,20}$"), patternMessage = "Telefone inválido."),
        FieldSpec("email", "email", FieldType.STRING, max = n(254), pattern = Regex("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$"), patternMessage = "E-mail inválido.",
            transform = { (it as String).lowercase() }),
    )
    /** Dado pessoal: sai mascarado da auditoria. */
    val masked = setOf("name", "phone", "email")
}

object AnimalSpecs {
    val SEXES = setOf("MALE", "FEMALE", "UNKNOWN")
    val STATUSES = setOf("ACTIVE", "INACTIVE", "DECEASED")

    /** Campos graváveis na criação (sem `status`, que começa ACTIVE). */
    val create = listOf(
        FieldSpec("name", "name", FieldType.STRING, required = true, nullable = false, min = n(1), max = n(100)),
        FieldSpec("speciesId", "species_id", FieldType.UUID, required = true, nullable = false, patchable = false),
        FieldSpec("breedKind", "breed_kind", FieldType.ENUM, required = true, nullable = false, allowed = setOf("DEFINED", "UNDEFINED", "CROSSBREED")),
        FieldSpec("breedId", "breed_id", FieldType.UUID),
        FieldSpec("sex", "sex", FieldType.ENUM, required = true, nullable = false, allowed = SEXES),
        FieldSpec("birthDate", "birth_date", FieldType.DATE),
        FieldSpec("birthDateEstimated", "birth_date_estimated", FieldType.BOOLEAN, nullable = false, default = false),
        FieldSpec("coatColorId", "coat_color_id", FieldType.UUID),
        FieldSpec("coatPattern", "coat_pattern", FieldType.STRING, max = n(100)),
        FieldSpec("hairType", "hair_type", FieldType.STRING, max = n(50)),
        FieldSpec("markingsDescription", "markings_description", FieldType.STRING, max = n(2000)),
        FieldSpec("tutorId", "tutor_id", FieldType.UUID),
        FieldSpec("addressId", "address_id", FieldType.UUID, required = true, nullable = false),
        FieldSpec("motherId", "mother_id", FieldType.UUID),
        FieldSpec("fatherId", "father_id", FieldType.UUID),
        FieldSpec("motherExternalName", "mother_external_name", FieldType.STRING, max = n(100)),
        FieldSpec("motherExternalRegistry", "mother_external_registry", FieldType.STRING, max = n(60)),
        FieldSpec("fatherExternalName", "father_external_name", FieldType.STRING, max = n(100)),
        FieldSpec("fatherExternalRegistry", "father_external_registry", FieldType.STRING, max = n(60)),
    )

    /** Todos os campos LWW (criação + `status`), usados em PATCH e na leitura da linha. */
    val all = create + FieldSpec("status", "status", FieldType.ENUM, nullable = false, allowed = STATUSES)

    /** Campos de pelagem (N9 atualiza os quatro). */
    val coat = listOf("coatColorId", "coatPattern", "hairType", "markingsDescription")
}
