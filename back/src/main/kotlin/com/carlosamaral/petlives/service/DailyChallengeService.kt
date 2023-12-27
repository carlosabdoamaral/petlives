package com.carlosamaral.petlives.service

import com.carlosamaral.petlives.model.DailyChallengeModel
import com.carlosamaral.petlives.repository.DailyChallengeRepository
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.stereotype.Service
import java.time.LocalDate
import java.time.ZoneId
import java.util.*


@Service
class DailyChallengeService (
    @Autowired val dailyChallengeRepository: DailyChallengeRepository
) {
    fun findAll() : List<DailyChallengeModel> {
        return this.dailyChallengeRepository.findAll()
    }

    fun findById(id: UUID) : Optional<DailyChallengeModel> {
        return this.dailyChallengeRepository.findById(id)
    }

    fun findCurrentChallenge(): List<DailyChallengeModel> {
        val localDate = LocalDate.now()
        val date = Date(localDate.atStartOfDay(ZoneId.of("America/Sao_Paulo")).toEpochSecond() * 1000)
        return this.dailyChallengeRepository.findByDayIs(date)
    }

    fun save(body: DailyChallengeModel) : Optional<DailyChallengeModel> {
        return try {
            val localDate = LocalDate.parse(body.day?.time.toString())

            val date = Date(localDate.atStartOfDay(ZoneId.of("America/Sao_Paulo")).toEpochSecond() * 1000)
            body.day = date

            val res = this.dailyChallengeRepository.save(body)
            Optional.of(res)
        } catch (e: Exception) {
            Optional.empty()
        }
    }

    fun deleteById(id: UUID) : Boolean {
        return try {
            this.dailyChallengeRepository.deleteById(id);
            true
        } catch (e: Exception) {
            false
        }
    }
}