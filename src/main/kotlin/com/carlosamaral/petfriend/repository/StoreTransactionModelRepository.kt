package com.carlosamaral.petfriend.repository

import com.carlosamaral.petfriend.models.StoreTransactionModel
import jakarta.transaction.Transactional
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Modifying
import org.springframework.data.jpa.repository.Query
import org.springframework.data.repository.query.Param
import java.util.*

interface StoreTransactionModelRepository : JpaRepository<StoreTransactionModel, UUID> {
    @Modifying
    @Transactional
    @Query("INSERT INTO store_transaction_tb(id_account, id_item) VALUES (?1, ?2)", nativeQuery = true)
    fun customSave(@Param("idAccount") idAccount: UUID, @Param("idItem") idItem: UUID)
}