package com.carlosamaral.petfriend.models

import jakarta.persistence.*
import jakarta.validation.constraints.NotNull
import java.time.Instant
import java.util.*

@Entity
@Table(name = "store_transaction_tb")
open class StoreTransactionModel {
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "id", nullable = false)
    open var id: UUID? = null

    @NotNull
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "id_account", nullable = false)
    open var idAccount: AccountModel? = null

    @NotNull
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "id_item", nullable = false)
    open var idItem: StoreItemModel? = null

    @Column(name = "created_at")
    open var createdAt: Instant? = null

    @Column(name = "status")
    open var status: String? = null
}