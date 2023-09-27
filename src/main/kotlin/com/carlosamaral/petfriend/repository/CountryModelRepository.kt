package com.carlosamaral.petfriend.repository;

import com.carlosamaral.petfriend.models.AccountModel
import com.carlosamaral.petfriend.models.CountryModel
import org.springframework.data.jpa.repository.JpaRepository
import java.util.*

interface CountryModelRepository : JpaRepository<CountryModel, UUID> {
    fun findByNameContainingIgnoreCase(name : String): List<CountryModel>
}