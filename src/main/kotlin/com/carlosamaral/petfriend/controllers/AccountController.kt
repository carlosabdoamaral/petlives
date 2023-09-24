package com.carlosamaral.petfriend.controllers

import com.carlosamaral.petfriend.models.AccountModel
import com.carlosamaral.petfriend.models.AccountSettingsModel
import com.carlosamaral.petfriend.repository.AccountModelRepository
import com.carlosamaral.petfriend.repository.AccountSettingsModelRepository
import com.carlosamaral.petfriend.repository.CountryModelRepository
import org.springframework.stereotype.Controller
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController

@RestController
@Controller
@RequestMapping("/account")
class AccountController(
    val accountModelRepository: AccountModelRepository,
    val accountSettingsModelRepository: AccountSettingsModelRepository,
    val countryModelRepository: CountryModelRepository
) {
    @GetMapping
    fun findAll(): Any {
        return countryModelRepository.findAll() ;
    }
}