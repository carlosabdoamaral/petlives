package com.carlosamaral.petfriend.models

import jakarta.persistence.*
import jakarta.validation.constraints.*
import org.hibernate.annotations.UpdateTimestamp
import java.time.Instant
import java.util.*

@Entity
@Table(name = "store_item_tb")
open class StoreItemModel {
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "id", nullable = false)
    open var id: UUID? = null

    @Size(max = 255)
    @NotBlank(message = "Name can't be blank")
    @NotEmpty(message = "Name can't be empty")
    @NotNull(message = "Name can't be null")
    @Column(name = "name", nullable = false)
    open var name: String = ""

    @Min(0)
    @Column(name = "price", nullable = false)
    open var price: Double = 0.0

    @Min(0)
    @Column(name = "discount")
    open var discount: Double = 0.0

    @NotNull
    @Min(1)
    @Column(name = "quantity", nullable = false)
    open var quantity: Int = 0

    @Column(name = "updated_at")
    @UpdateTimestamp
    open val updatedAt: Instant? = Instant.now()
}