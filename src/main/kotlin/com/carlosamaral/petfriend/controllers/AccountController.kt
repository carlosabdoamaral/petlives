package com.carlosamaral.petfriend.controllers

import com.carlosamaral.petfriend.repository.*
import org.springframework.stereotype.Controller
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController

@RestController
@Controller
@RequestMapping("/account")
class AccountController(
    val storeTransactionModelRepository: StoreTransactionModelRepository
) {
    @GetMapping
    fun findAll(): Any {
        return storeTransactionModelRepository.findAll()
    }
}