package com.carlosamaral.petfriend.repository;

import com.carlosamaral.petfriend.models.AccountModel
import org.springframework.data.jpa.repository.JpaRepository
import java.util.*

interface AccountModelRepository : JpaRepository<AccountModel, UUID> {
}