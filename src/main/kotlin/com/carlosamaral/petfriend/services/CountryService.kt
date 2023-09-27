package com.carlosamaral.petfriend.services

import com.carlosamaral.petfriend.models.CountryModel
import com.carlosamaral.petfriend.repository.CountryModelRepository
import org.springframework.stereotype.Service
import java.util.*

@Service
class CountryService(
    private val repository: CountryModelRepository
) {
    fun findAll(): List<CountryModel> {
        return repository.findAll()
    }

    fun findById(id: UUID): Optional<CountryModel> {
        return repository.findById(id)
    }

    fun findByName(name: String): List<CountryModel> {
        return repository.findByNameContainingIgnoreCase(name)
    }

    fun update(country: CountryModel) : CountryModel {
        return repository.save(country)
    }

    fun save(country: CountryModel) : CountryModel {
        return repository.save(country)
    }

    fun deleteById(id: UUID) : String {
        return try {
            repository.deleteById(id)
            "Success"
        } catch (e: Error) {
            "Error"
        }
    }
}