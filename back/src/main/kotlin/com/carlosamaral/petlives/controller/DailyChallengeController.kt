package com.carlosamaral.petlives.controller

import com.carlosamaral.petlives.model.DailyChallengeModel
import com.carlosamaral.petlives.service.DailyChallengeService
import jakarta.validation.Valid
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.http.HttpStatus
import org.springframework.http.ResponseEntity
import org.springframework.stereotype.Controller
import org.springframework.web.bind.annotation.CrossOrigin
import org.springframework.web.bind.annotation.DeleteMapping
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController
import java.sql.Date
import java.text.DateFormat
import java.util.Optional
import java.util.UUID

@Controller
@CrossOrigin
@RestController
@RequestMapping("/daily")
class DailyChallengeController (
    @Autowired val dailyChallengeService: DailyChallengeService
) {
    @GetMapping("/find")
    fun findAll() : ResponseEntity<Any> {
        val res : List<DailyChallengeModel> = this.dailyChallengeService.findAll()
        return ResponseEntity(res, HttpStatus.OK)
    }

    @GetMapping("/find/{id}")
    fun findById(@Valid @PathVariable id : UUID) : ResponseEntity<Any> {
        return try {
            val res : Optional<DailyChallengeModel> = this.dailyChallengeService.findById(id)
            ResponseEntity(res, HttpStatus.OK)
        } catch (e: Exception) {
            ResponseEntity(e.message, HttpStatus.BAD_REQUEST)
        }
    }

    @GetMapping("/find/today")
    fun findTodaysChallenge() : ResponseEntity<Any> {
        val res : List<DailyChallengeModel> = this.dailyChallengeService.findCurrentChallenge()
        return ResponseEntity(res.firstOrNull(), HttpStatus.OK)
    }

    @PostMapping("/save")
    fun save(@Valid @RequestBody body: DailyChallengeModel): ResponseEntity<Any> {
        return try {
            ResponseEntity(this.dailyChallengeService.save(body), HttpStatus.OK)
        } catch (e: Exception) {
            ResponseEntity(e.message, HttpStatus.BAD_REQUEST)
        }
    }

    @DeleteMapping("/delete/{id}")
    fun deleteById(@Valid @PathVariable id : UUID) : ResponseEntity<Any> {
        return try {
            val deleted: Boolean = this.dailyChallengeService.deleteById(id)
            if (deleted) ResponseEntity("Daily challenge deleted", HttpStatus.OK)
            else ResponseEntity("Daily challenge couldn't be deleted", HttpStatus.BAD_REQUEST)
        } catch (e: Exception) {
            ResponseEntity(e.message, HttpStatus.BAD_REQUEST)
        }
    }
}