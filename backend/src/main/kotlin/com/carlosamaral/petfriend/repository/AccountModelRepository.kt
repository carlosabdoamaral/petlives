package com.carlosamaral.petfriend.repository;

import com.carlosamaral.petfriend.models.AccountModel
import com.carlosamaral.petfriend.models.StoreItemModel
import org.springframework.data.jpa.repository.JpaRepository
import java.util.*

interface AccountModelRepository : JpaRepository<AccountModel, UUID> {
    fun findByNameContainingIgnoreCase(name : String): List<AccountModel>
    fun findByCountry_Id(id: UUID): List<AccountModel>
}