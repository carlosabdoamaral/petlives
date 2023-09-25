package com.carlosamaral.petfriend.dto

import jakarta.validation.constraints.Min
import jakarta.validation.constraints.NotBlank
import jakarta.validation.constraints.NotEmpty
import org.jetbrains.annotations.NotNull
import java.util.UUID

class BuyItemDTO(
    @NotNull @NotEmpty @NotBlank
    var itemId: UUID,

    @NotNull @NotEmpty @NotBlank
    var accountId: UUID,

    @NotNull @Min(1)
    var quantity: Int
)