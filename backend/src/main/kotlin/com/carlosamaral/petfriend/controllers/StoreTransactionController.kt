package com.carlosamaral.petfriend.controllers

import com.carlosamaral.petfriend.dto.BuyItemDTO
import com.carlosamaral.petfriend.dto.UpdateTransactionDTO
import com.carlosamaral.petfriend.models.StoreTransactionModel
import com.carlosamaral.petfriend.services.StoreService
import com.carlosamaral.petfriend.services.StoreTransactionService
import jakarta.validation.Valid
import org.apache.coyote.Response
import org.springframework.http.HttpStatus
import org.springframework.http.ResponseEntity
import org.springframework.stereotype.Controller
import org.springframework.web.bind.annotation.*
import java.util.*

@Controller
@RestController
@RequestMapping("/store/purchase")
class StoreTransactionController (
    val storeTransactionService: StoreTransactionService
){
    @PostMapping("/buy")
    fun buyItem(@Valid @RequestBody body : BuyItemDTO) : ResponseEntity<String> {
        return ResponseEntity(storeTransactionService.buy(body), HttpStatus.OK)
    }

    @GetMapping("/all")
    fun findAllPurchases(): ResponseEntity<List<StoreTransactionModel>> {
        return ResponseEntity(storeTransactionService.findAllPurchases(), HttpStatus.OK)
    }

    @GetMapping("/id")
    fun findPurchaseById(@RequestHeader("id") id : Optional<UUID>): ResponseEntity<Optional<StoreTransactionModel>> {
        if (id.isEmpty) return ResponseEntity(Optional.empty(), HttpStatus.BAD_REQUEST);
        return ResponseEntity(storeTransactionService.findPurchaseById(id.get()), HttpStatus.OK)
    }

    @PutMapping("/update")
    fun updatePurchase(@Valid @RequestBody body: UpdateTransactionDTO): ResponseEntity<Optional<StoreTransactionModel>> {
        return ResponseEntity(storeTransactionService.updatePurchase(body), HttpStatus.OK)
    }

    @DeleteMapping("/delete")
    fun deletePurchase(@RequestHeader("id") id : Optional<UUID>): ResponseEntity<String> {
        if (id.isEmpty) return ResponseEntity("ID mustn't be empty", HttpStatus.BAD_REQUEST);
        return ResponseEntity(storeTransactionService.deletePurchaseById(id.get()), HttpStatus.OK)
    }

}