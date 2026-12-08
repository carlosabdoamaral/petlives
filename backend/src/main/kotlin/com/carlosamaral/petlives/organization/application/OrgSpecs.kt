package com.carlosamaral.petlives.organization.application

import com.carlosamaral.petlives.shared.persistence.FieldSpec
import com.carlosamaral.petlives.shared.persistence.FieldType
import java.math.BigDecimal

private fun n(v: Int) = BigDecimal(v)

/** Campos de `company` (nomes JSON camelCase ↔ colunas). */
object CompanySpecs {
    private val email = Regex("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$")
    val fields = listOf(
        FieldSpec("legalName", "legal_name", FieldType.STRING, required = true, nullable = false, min = n(2), max = n(200)),
        FieldSpec("tradeName", "trade_name", FieldType.STRING, max = n(200)),
        FieldSpec("documentType", "document_type", FieldType.ENUM, allowed = setOf("CNPJ", "CPF", "OTHER")),
        FieldSpec("documentNumber", "document_number", FieldType.STRING, max = n(30)),
        FieldSpec("contactEmail", "contact_email", FieldType.STRING, max = n(254), pattern = email, patternMessage = "E-mail inválido.",
            transform = { (it as String).lowercase() }),
        FieldSpec("contactPhone", "contact_phone", FieldType.STRING, max = n(30)),
        FieldSpec("status", "status", FieldType.ENUM, nullable = false, allowed = setOf("ACTIVE", "INACTIVE"), default = "ACTIVE"),
    )
    /** Campos que identificam pessoa (CPF/contato): saem mascarados da auditoria. */
    val masked = setOf("documentNumber", "contactEmail", "contactPhone")
}

/** Campos de `address`. `companyId` só na criação. */
object AddressSpecs {
    val fields = listOf(
        FieldSpec("companyId", "company_id", FieldType.UUID, required = true, nullable = false, patchable = false),
        FieldSpec("name", "name", FieldType.STRING, required = true, nullable = false, min = n(2), max = n(150)),
        FieldSpec("type", "type", FieldType.ENUM, required = true, nullable = false,
            allowed = setOf("FARM", "PRODUCTION_UNIT", "LABORATORY", "CLINIC", "STUD_FARM", "OTHER")),
        FieldSpec("street", "street", FieldType.STRING, max = n(200)),
        FieldSpec("number", "number", FieldType.STRING, max = n(20)),
        FieldSpec("complement", "complement", FieldType.STRING, max = n(100)),
        FieldSpec("district", "district", FieldType.STRING, max = n(100)),
        FieldSpec("city", "city", FieldType.STRING, required = true, nullable = false, max = n(100)),
        FieldSpec("state", "state", FieldType.STRING, required = true, nullable = false, max = n(3), transform = { (it as String).uppercase() }),
        FieldSpec("country", "country", FieldType.STRING, nullable = false, pattern = Regex("^[A-Za-z]{2}$"), patternMessage = "Use o código de país com 2 letras.",
            default = "BR", transform = { (it as String).uppercase() }),
        FieldSpec("postalCode", "postal_code", FieldType.STRING, max = n(10)),
        FieldSpec("latitude", "latitude", FieldType.DECIMAL, min = BigDecimal("-90"), max = BigDecimal("90")),
        FieldSpec("longitude", "longitude", FieldType.DECIMAL, min = BigDecimal("-180"), max = BigDecimal("180")),
        FieldSpec("status", "status", FieldType.ENUM, nullable = false, allowed = setOf("ACTIVE", "INACTIVE"), default = "ACTIVE"),
    )
}
