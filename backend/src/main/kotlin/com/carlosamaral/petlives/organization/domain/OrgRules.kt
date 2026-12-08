package com.carlosamaral.petlives.organization.domain

import com.carlosamaral.petlives.shared.domain.FieldError

/** Regras puras de empresa e endereço (sem Spring). */
object OrgRules {
    val UFS: Set<String> = setOf(
        "AC", "AL", "AP", "AM", "BA", "CE", "DF", "ES", "GO", "MA", "MT", "MS", "MG", "PA", "PB", "PR", "PE", "PI",
        "RJ", "RN", "RS", "RO", "RR", "SC", "SP", "SE", "TO",
    )
    private val cep = Regex("^\\d{5}-?\\d{3}$")

    /** Só dígitos: CNPJ = 14, CPF = 11; OTHER livre. */
    fun validateDocument(type: String?, number: String?): List<FieldError> {
        val errors = ArrayList<FieldError>()
        if (number != null && type == null) errors += FieldError("documentType", "REQUIRED", "Informe o tipo do documento.")
        if (type != null && number == null) errors += FieldError("documentNumber", "REQUIRED", "Informe o número do documento.")
        if (number != null) {
            when (type) {
                "CNPJ" -> if (!Regex("^\\d{14}$").matches(number)) errors += FieldError("documentNumber", "INVALID_FORMAT", "CNPJ deve ter 14 dígitos.")
                "CPF" -> if (!Regex("^\\d{11}$").matches(number)) errors += FieldError("documentNumber", "INVALID_FORMAT", "CPF deve ter 11 dígitos.")
            }
        }
        return errors
    }

    fun normalizeDocument(raw: String, type: String?): String =
        if (type == "CNPJ" || type == "CPF") raw.filter { it.isDigit() } else raw.trim()

    /** UF válida e CEP no formato quando o país é BR. */
    fun validateAddress(country: String?, state: String?, postalCode: String?): List<FieldError> {
        val errors = ArrayList<FieldError>()
        if (country == "BR") {
            if (state != null && state !in UFS) errors += FieldError("state", "INVALID_VALUE", "UF inválida.")
            if (postalCode != null && !cep.matches(postalCode)) errors += FieldError("postalCode", "INVALID_FORMAT", "CEP deve ter o formato 00000-000.")
        }
        return errors
    }
}
