package com.carlosamaral.petfriend.controllers

import com.carlosamaral.petfriend.dto.SaveAccountDTO
import com.carlosamaral.petfriend.dto.UpdateAccountDTO
import com.carlosamaral.petfriend.models.AccountModel
import com.carlosamaral.petfriend.services.AccountService
import jakarta.validation.Valid
import org.springframework.http.HttpStatus
import org.springframework.http.ResponseEntity
import org.springframework.stereotype.Controller
import org.springframework.web.bind.annotation.DeleteMapping
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.PutMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestHeader
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController
import java.util.Optional
import java.util.UUID

@RestController
@Controller
@RequestMapping("/account")
class AccountController(
    private val accountService: AccountService
) {
    @GetMapping("/all")
    fun findAll(): List<AccountModel> {
        return accountService.findAll()
    }

    @GetMapping("/id")
    fun findById(@RequestHeader("id") id: Optional<UUID>): ResponseEntity<Optional<AccountModel>> {
        return if (id.isEmpty) ResponseEntity(Optional.empty(), HttpStatus.BAD_REQUEST)
        else ResponseEntity(accountService.findById(id.get()), HttpStatus.OK)
    }

    @GetMapping("/name")
    fun findByName(@RequestHeader("name") name: Optional<String>): ResponseEntity<List<AccountModel>> {
        return if (name.isEmpty) ResponseEntity(listOf(), HttpStatus.BAD_REQUEST)
        else ResponseEntity(accountService.findByName(name.get()), HttpStatus.OK)
    }

    @GetMapping("/country")
    fun findByCountryId(@RequestHeader("country_id") id: Optional<UUID>): ResponseEntity<List<AccountModel>> {
        return if (id.isEmpty) ResponseEntity(listOf(), HttpStatus.BAD_REQUEST)
        else ResponseEntity(accountService.findByCountry(id.get()), HttpStatus.OK)
    }

    @PostMapping("/save")
    fun save(@Valid @RequestBody body: SaveAccountDTO): ResponseEntity<Optional<AccountModel>> {
        val res: Optional<AccountModel> = accountService.save(body)
        return if (res.isEmpty) ResponseEntity(res, HttpStatus.INTERNAL_SERVER_ERROR)
        else ResponseEntity(res, HttpStatus.OK)
    }

    @PutMapping("/update")
    fun save(@Valid @RequestBody body: UpdateAccountDTO): ResponseEntity<Optional<AccountModel>> {
        val res: Optional<AccountModel> = accountService.update(body)
        return if (res.isEmpty) ResponseEntity(res, HttpStatus.INTERNAL_SERVER_ERROR)
        else ResponseEntity(res, HttpStatus.OK)
    }

    @DeleteMapping("/delete")
    fun deleteById(@RequestHeader("id") id: Optional<UUID>): ResponseEntity<String> {
        return if (id.isEmpty) ResponseEntity("ID can't be empty", HttpStatus.BAD_REQUEST)
        else ResponseEntity(accountService.deleteById(id.get()), HttpStatus.OK)
    }
}