package com.carlosamaral.petlives.organization.application

import java.math.BigDecimal
import java.util.UUID

data class CompanyDto(
    val id: UUID, val legalName: String, val tradeName: String?, val documentType: String?, val documentNumber: String?,
    val contactEmail: String?, val contactPhone: String?, val status: String, val version: Long,
    @com.fasterxml.jackson.annotation.JsonInclude(com.fasterxml.jackson.annotation.JsonInclude.Include.NON_NULL)
    val addresses: List<AddressDto>? = null,
)

data class AddressDto(
    val id: UUID, val companyId: UUID, val name: String, val type: String, val street: String?, val number: String?,
    val complement: String?, val district: String?, val city: String, val state: String, val country: String, val postalCode: String?,
    val latitude: BigDecimal?, val longitude: BigDecimal?, val status: String, val version: Long,
)

/** W1: empresa do escopo (só identificação). */
data class CompanySummaryDto(val id: UUID, val legalName: String, val tradeName: String?)
