package com.carlosamaral.petfriend.controllers

import com.carlosamaral.petfriend.dto.BuyItemDTO
import com.carlosamaral.petfriend.models.StoreItemModel
import com.carlosamaral.petfriend.models.StoreTransactionModel
import com.carlosamaral.petfriend.services.StoreService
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
import java.util.*

@Controller
@RestController
@RequestMapping("/store")
class StoreController(
    val storeService: StoreService
) {
    @GetMapping("/all")
    fun findAllStoreItems(): ResponseEntity<List<StoreItemModel>> {
        return ResponseEntity(storeService.findAll(), HttpStatus.OK)
    }

    @GetMapping("/id")
    fun findById(@RequestHeader("id") id: Optional<UUID>): ResponseEntity<Optional<StoreItemModel>> {
        return when {
            id.isPresent -> ResponseEntity(storeService.findById(id.get()), HttpStatus.OK)
            else -> ResponseEntity(Optional.empty(), HttpStatus.BAD_REQUEST)
        }
    }

    @GetMapping("/name")
    fun findByName(@RequestHeader("name") name: Optional<String>): ResponseEntity<List<StoreItemModel>> {
        return when {
            name.isPresent -> ResponseEntity(storeService.findByName(name.get()), HttpStatus.OK)
            else -> ResponseEntity(listOf(), HttpStatus.BAD_REQUEST)
        }
    }

    @GetMapping("/price")
    fun findByPrice(
        @RequestHeader("min") min: Optional<Double>,
        @RequestHeader("max") max: Optional<Double>,
    ): ResponseEntity<List<StoreItemModel>> {
        return ResponseEntity(storeService.findByPrice(min, max), HttpStatus.OK)
    }

    @GetMapping("/discount")
    fun findAllWithDiscount(): ResponseEntity<List<StoreItemModel>> {
        return ResponseEntity(storeService.findAllWithDiscount(), HttpStatus.OK)
    }

    @GetMapping("/available")
    fun findAllAvailable(): ResponseEntity<List<StoreItemModel>> {
        return ResponseEntity(storeService.findAllAvailable(), HttpStatus.OK)
    }

    @PostMapping("/new")
    fun saveItem(@Valid @RequestBody item: StoreItemModel): ResponseEntity<Any> {
        val resp : Any = storeService.saveItem(item)
        return when {
            resp::class.simpleName == "String" -> ResponseEntity(resp, HttpStatus.BAD_REQUEST)
            else -> ResponseEntity(resp, HttpStatus.OK)
        }
    }

    @PutMapping("/update")
    fun updateItem(@Valid @RequestBody item: StoreItemModel): ResponseEntity<Any> {
        val resp : Any = storeService.saveItem(item)
        return when {
            resp::class.simpleName == "String" -> ResponseEntity(resp, HttpStatus.BAD_REQUEST)
            else -> ResponseEntity(resp, HttpStatus.OK)
        }
    }

    @DeleteMapping("/delete")
    fun deleteItem(@RequestHeader("id") id: UUID): ResponseEntity<String> {
        return try {
            storeService.tryDeleteById(id)
            ResponseEntity("Deleted", HttpStatus.OK)
        } catch (e: Error) {
            ResponseEntity(e.message.orEmpty(), HttpStatus.INTERNAL_SERVER_ERROR)
        }
    }

    @PostMapping("/buy")
    fun buyItem(@Valid @RequestBody body : BuyItemDTO) : ResponseEntity<String> {
        return ResponseEntity(storeService.buyItem(body), HttpStatus.OK)
    }

    @GetMapping("/purchase/all")
    fun findAllPurchases(): ResponseEntity<List<StoreTransactionModel>> {
        return ResponseEntity(storeService.findAllPurchases(), HttpStatus.OK)
    }

    @PutMapping("/purchase/update")
    fun updatePurchase(@Valid @RequestBody body: StoreTransactionModel): ResponseEntity<Optional<StoreTransactionModel>> {
        return ResponseEntity(storeService.savePurchase(body), HttpStatus.OK)
    }


}