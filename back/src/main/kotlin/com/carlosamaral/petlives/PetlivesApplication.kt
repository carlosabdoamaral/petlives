package com.carlosamaral.petlives

import org.springframework.boot.autoconfigure.SpringBootApplication
import org.springframework.boot.runApplication

@SpringBootApplication
class PetlivesApplication

fun main(args: Array<String>) {
	runApplication<PetlivesApplication>(*args)
}
