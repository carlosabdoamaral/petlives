package com.carlosamaral.petfriend.models

import jakarta.persistence.*
import jakarta.validation.constraints.NotNull
import jakarta.validation.constraints.Size
import java.time.Instant
import java.time.LocalDate
import java.util.*

@Entity
@Table(name = "account_tb")
 class AccountModel {
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "id", nullable = false)
     var id: UUID? = null

    @ManyToOne(fetch = FetchType.EAGER)
    @JoinColumn(name = "id_country")
     var country: CountryModel? = null

    @ManyToOne(fetch = FetchType.EAGER)
    @JoinColumn(name = "id_settings")
    var settings: AccountSettingsModel? = null

    @Size(max = 255)
    @NotNull
    @Column(name = "name", nullable = false)
     var name: String? = null

    @Size(max = 50)
    @Column(name = "phone", length = 50)
     var phone: String? = null

    @Size(max = 255)
    @NotNull
    @Column(name = "email", nullable = false)
     var email: String? = null

    @Size(max = 255)
    @NotNull
    @Column(name = "password", nullable = false)
     var password: String? = null

    @NotNull
    @Column(name = "birthdate", nullable = false)
     var birthdate: LocalDate? = null

    @Size(max = 255)
    @Column(name = "prev_password")
     var prevPassword: String? = null

    @Size(max = 6)
    @Column(name = "two_factor_code", length = 6)
     var twoFactorCode: String? = null

    @Column(name = "created_at")
     var createdAt: Instant? = null
}