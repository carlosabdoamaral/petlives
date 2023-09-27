package com.carlosamaral.petfriend.controllers

import com.carlosamaral.petfriend.models.CountryModel
import com.carlosamaral.petfriend.services.CountryService
import jakarta.validation.Valid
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

@Controller
@RestController
@RequestMapping("/country")
class CountryController(
    private val service: CountryService
) {
    @GetMapping("/all")
    fun findAll(): List<CountryModel> {
        return service.findAll()
    }

    @GetMapping("/id")
    fun findById(@RequestHeader("id") id: Optional<UUID>): Optional<CountryModel> {
        return if (id.isEmpty) Optional.empty()
        else service.findById(id.get())
    }

    @GetMapping("/name")
    fun findByName(@RequestHeader("name") name : String): List<CountryModel> {
        return service.findByName(name)
    }

    @PostMapping("/new")
    fun save(@Valid @RequestBody body : CountryModel) : CountryModel {
        return service.save(body)
    }

    @PutMapping("/update")
    fun update(@Valid @RequestBody body : CountryModel) : CountryModel {
        return service.update(body)
    }

    @DeleteMapping("/delete")
    fun deleteById(@RequestHeader("id") id: Optional<UUID>): String {
        return if (id.isEmpty) "ID must not be null"
        else service.deleteById(id.get())
    }
}