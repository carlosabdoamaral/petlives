package com.carlosamaral.petlives.model

import jakarta.persistence.Entity
import jakarta.persistence.Id
import jakarta.persistence.Table
import org.hibernate.annotations.UuidGenerator
import java.util.*

@Entity
@Table(name = "account_tb")
class AccountModel {
    @Id
    @UuidGenerator(style = UuidGenerator.Style.AUTO)
    val id : UUID? = null


}