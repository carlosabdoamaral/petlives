package com.carlosamaral.petlives.repository

import com.carlosamaral.petlives.model.DailyChallengeModel
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Query
import org.springframework.data.repository.query.Param
import org.springframework.stereotype.Repository
import java.util.*

@Repository
interface DailyChallengeRepository : JpaRepository<DailyChallengeModel, UUID> {
    fun findByDayIs(@Param("day") day : Date) : List<DailyChallengeModel>
}