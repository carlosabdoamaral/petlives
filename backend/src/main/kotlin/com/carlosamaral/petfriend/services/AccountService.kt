package com.carlosamaral.petfriend.services

import com.carlosamaral.petfriend.dto.SaveAccountDTO
import com.carlosamaral.petfriend.dto.UpdateAccountDTO
import com.carlosamaral.petfriend.models.AccountModel
import com.carlosamaral.petfriend.models.AccountSettingsModel
import com.carlosamaral.petfriend.models.CountryModel
import com.carlosamaral.petfriend.repository.AccountModelRepository
import com.carlosamaral.petfriend.repository.AccountSettingsModelRepository
import com.carlosamaral.petfriend.repository.CountryModelRepository
import org.springframework.stereotype.Service
import java.util.Optional
import java.util.UUID

@Service
class AccountService(
    private val repository: AccountModelRepository,
    private val accountSettingsRepository: AccountSettingsModelRepository,
    private val countryRepository: CountryModelRepository
) {
    fun findAll(): List<AccountModel> {
        return repository.findAll();
    }

    fun findById(id: UUID): Optional<AccountModel> {
        return repository.findById(id)
    }

    fun findByName(name: String): List<AccountModel> {
        return repository.findByNameContainingIgnoreCase(name)
    }

    fun findByCountry(countryId: UUID): List<AccountModel> {
        return repository.findByCountry_Id(countryId)
    }

    fun save(body: SaveAccountDTO): Optional<AccountModel> {
        if (body.email.trim() == "") return Optional.empty()

        val accountToSave = AccountModel()
        accountToSave.name = body.name
        accountToSave.email = body.email
        accountToSave.phone = body.phone
        accountToSave.password = body.password
        accountToSave.birthdate = body.birthdate

        val country: Optional<CountryModel> = countryRepository.findById(body.idCountry)
        if (country.isEmpty) return Optional.empty()
        else accountToSave.country = country.get()

        val account: AccountModel = repository.save(accountToSave)

        return Optional.of(account)
    }

    fun update(body: UpdateAccountDTO): Optional<AccountModel> {
        val accountExists = repository.existsById(body.id)
        if (!accountExists) return Optional.empty()

        val country: Optional<CountryModel> = countryRepository.findById(body.countryId)
        if (country.isEmpty) return Optional.empty()

        val accountToSave = AccountModel()
        accountToSave.id = body.id
        accountToSave.name = body.name
        accountToSave.email = body.email
        accountToSave.phone = body.phone
        accountToSave.password = body.password
        accountToSave.birthdate = body.birthdate
        accountToSave.country = country.get()

        val account: AccountModel = repository.save(accountToSave)
        return Optional.of(account)
    }

    fun deleteById(id: UUID): String {
        return try {
            repository.deleteById(id)
            "Success"
        } catch (e: Error) {
            e.localizedMessage
        }
    }
}