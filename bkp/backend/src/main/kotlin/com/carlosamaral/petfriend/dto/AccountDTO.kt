package com.carlosamaral.petfriend.dto

import jakarta.validation.constraints.NotBlank
import jakarta.validation.constraints.NotEmpty
import jakarta.validation.constraints.NotNull
import org.springframework.cglib.core.Local
import java.time.LocalDate
import java.util.UUID

data class SaveAccountSettingsDTO (
    var sendEmailNotifications: Boolean? = null,
    var theme: String? = null
)
data class SaveAccountDTO (
    @NotEmpty @NotBlank @NotNull
    var idCountry: UUID,

    var name : String,

    var phone: String? = null,

    @NotEmpty @NotBlank @NotNull
    var email: String,

    @NotEmpty @NotBlank @NotNull
    var password: String,

    @NotEmpty @NotBlank @NotNull
    var birthdate: LocalDate? = null,
)

data class UpdateAccountDTO (
    var id: UUID,
    var countryId: UUID,
    var name: String,
    var phone: String?,
    var email: String,
    var password: String,
    var birthdate: LocalDate
)