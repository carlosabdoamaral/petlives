package com.carlosamaral.petfriend

import org.springframework.boot.autoconfigure.SpringBootApplication
import org.springframework.boot.runApplication

@SpringBootApplication
class PetfriendApplication

fun main(args: Array<String>) {
	runApplication<PetfriendApplication>(*args)
}
