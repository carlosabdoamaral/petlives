package com.carlosamaral.petfriend.services

import com.carlosamaral.petfriend.dto.BuyItemDTO
import com.carlosamaral.petfriend.dto.UpdateTransactionDTO
import com.carlosamaral.petfriend.enums.StatusEnums
import com.carlosamaral.petfriend.models.AccountModel
import com.carlosamaral.petfriend.models.StoreItemModel
import com.carlosamaral.petfriend.models.StoreTransactionModel
import com.carlosamaral.petfriend.repository.AccountModelRepository
import com.carlosamaral.petfriend.repository.StoreItemModelRepository
import com.carlosamaral.petfriend.repository.StoreTransactionModelRepository
import org.springframework.stereotype.Service
import java.util.*
import javax.swing.text.html.Option

@Service
class StoreTransactionService (
    val storeItemModelRepository: StoreItemModelRepository,
    val storeTransactionModelRepository: StoreTransactionModelRepository,
    val accountModelRepository: AccountModelRepository
){
    val validStatus = StatusEnums.values()

    fun buy(body: BuyItemDTO): String {
        val accountExists: Boolean = accountModelRepository.existsById(body.accountId)
        if (!accountExists) return "Account not found"

        val item: Optional<StoreItemModel> = storeItemModelRepository.findById(body.itemId)
        if (item.isEmpty) return "Item not found"
        if (item.get().quantity < body.quantity) return "Invalid quantity"

        storeTransactionModelRepository.customSave(body.accountId, body.itemId)

        return "Your purchase is being processed"
    }

    fun findAllPurchases(): List<StoreTransactionModel> {
        return storeTransactionModelRepository.findAll()
    }

    fun savePurchase(body: StoreTransactionModel): Optional<StoreTransactionModel> {
        var statusIsValid = false
        validStatus.forEach {
            if (body.status == it.name) {
                statusIsValid = true
            }
        }

        if (!statusIsValid) return Optional.empty()
        val res = storeTransactionModelRepository.save(body)
        return Optional.of(res)
    }

    fun updatePurchase(body: UpdateTransactionDTO): Optional<StoreTransactionModel> {
        var statusIsValid = false
        validStatus.forEach {
            if (body.status == it.name) {
                statusIsValid = true
            }
        }
        if (!statusIsValid) return Optional.empty()

        val transaction : Optional<StoreTransactionModel> = storeTransactionModelRepository.findById(body.idTransaction)
        if (transaction.isEmpty) return Optional.empty()

        val objToSave = StoreTransactionModel()
        objToSave.id = body.idTransaction
        objToSave.status = body.status
        objToSave.account = transaction.get().account
        objToSave.item = transaction.get().item

        val res = storeTransactionModelRepository.save(objToSave)
        return Optional.of(res)
    }

    fun findPurchaseById(id : UUID) : Optional<StoreTransactionModel> {
        return storeTransactionModelRepository.findById(id)
    }

    fun deletePurchaseById(id: UUID): String {
        return try {
            storeTransactionModelRepository.deleteById(id)
            "Success"
        } catch (e: Error) {
            e.localizedMessage
        }
    }
}