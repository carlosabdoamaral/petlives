package com.carlosamaral.petfriend.services

import com.carlosamaral.petfriend.dto.BuyItemDTO
import com.carlosamaral.petfriend.enums.StatusEnums
import com.carlosamaral.petfriend.models.StoreItemModel
import com.carlosamaral.petfriend.models.StoreTransactionModel
import com.carlosamaral.petfriend.repository.AccountModelRepository
import com.carlosamaral.petfriend.repository.StoreItemModelRepository
import com.carlosamaral.petfriend.repository.StoreTransactionModelRepository
import org.springframework.stereotype.Service
import java.lang.Error
import java.util.*

@Service
class StoreService(
    val storeItemModelRepository: StoreItemModelRepository
) {
    fun findAll(): List<StoreItemModel> {
        return storeItemModelRepository.findAll()
    }

    fun findById(id: UUID): Optional<StoreItemModel> {
        return storeItemModelRepository.findById(id)
    }

    fun findByName(name: String): List<StoreItemModel> {
        return storeItemModelRepository.findByNameContainingIgnoreCase(name)
    }

    fun findByPrice(min: Optional<Double>, max: Optional<Double>): List<StoreItemModel> {
        val mustGetRange = min.isPresent && max.isPresent
        val mustGetGreaterThan = min.isPresent && max.isEmpty
        val mustGetLessThan = min.isEmpty && max.isPresent

        return when {
            mustGetRange -> storeItemModelRepository.findByPriceGreaterThanAndPriceLessThanEqual(min.get(), max.get())
            mustGetGreaterThan -> storeItemModelRepository.findByPriceGreaterThan(min.get())
            mustGetLessThan -> storeItemModelRepository.findByPriceLessThan(max.get())
            else -> listOf()
        }
    }

    fun findAllWithDiscount(): List<StoreItemModel> {
        return storeItemModelRepository.findByDiscountGreaterThan(0.0)
    }

    fun findAllAvailable(): List<StoreItemModel> {
        return storeItemModelRepository.findAllByQuantityGreaterThan(0)
    }

    fun saveItem(item: StoreItemModel): Any {
        return when {
            item.discount > item.price -> "Discount can't be greater than price"
            else -> storeItemModelRepository.save(item)
        }
    }

    fun tryDeleteById(uuid: UUID): Error? {
        return try {
            storeItemModelRepository.deleteById(uuid)
            null
        } catch (e: Error) {
            e
        }
    }
}