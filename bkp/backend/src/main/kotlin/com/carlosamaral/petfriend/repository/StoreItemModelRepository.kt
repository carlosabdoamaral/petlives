package com.carlosamaral.petfriend.repository

import com.carlosamaral.petfriend.models.StoreItemModel
import org.springframework.data.jpa.repository.JpaRepository
import java.util.*

interface StoreItemModelRepository : JpaRepository<StoreItemModel, UUID> {
    fun findByNameContainingIgnoreCase(name : String): List<StoreItemModel>
    fun findByPriceGreaterThanAndPriceLessThanEqual(min: Double, max: Double): List<StoreItemModel>
    fun findByPriceLessThan(price: Double): List<StoreItemModel>
    fun findByPriceGreaterThan(price: Double): List<StoreItemModel>
    fun findByDiscountGreaterThan(discount: Double): List<StoreItemModel>
    fun findAllByQuantityGreaterThan(quantity: Int): List<StoreItemModel>
}