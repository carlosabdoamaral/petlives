package com.carlosamaral.petfriend.models

import jakarta.persistence.*
import jakarta.validation.constraints.Size
import java.util.*

@Entity
@Table(name = "country_tb")
open class CountryModel {
    @Id
    @Column(name = "id", nullable = false)
    open var id: UUID? = null

    @Size(max = 50)
    @Column(name = "name", length = 50)
    open var name: String? = null

    @Size(max = 6)
    @Column(name = "code", length = 6)
    open var code: String? = null
}