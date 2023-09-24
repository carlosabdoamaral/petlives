package com.carlosamaral.petfriend.models

import jakarta.persistence.*
import java.time.Instant
import java.util.*

@Entity
@Table(name = "account_settings_tb")
open class AccountSettingsModel {
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "id", nullable = false)
    open var id: UUID? = null

    @Column(name = "id_account")
    open var idAccount: UUID? = null

    @Column(name = "send_email_notifications")
    open var sendEmailNotifications: Boolean? = null

    @Column(name = "theme")
    open var theme: String? = null
}