package com.carlosamaral.petfriend.repository;

import com.carlosamaral.petfriend.models.AccountSettingsModel
import org.springframework.data.jpa.repository.JpaRepository
import java.util.*

interface AccountSettingsModelRepository : JpaRepository<AccountSettingsModel, UUID> {
}