package com.carlosamaral.petlives.shared.domain

import java.time.Instant
import java.util.UUID

/** `AuthorRef` do contrato (§2.1). Para observador, autores TUTOR saem com id e nome nulos (§2.2). */
data class AuthorRef(val id: UUID?, val name: String?, val profile: Profile?)

data class AddressRef(val id: UUID, val name: String, val companyId: UUID)

data class CompanyRef(val id: UUID, val name: String)

data class CodeLabel(val code: String, val label: String)

/** Autoria de registros (contrato §2.1). */
data class Authorship(
    val author: AuthorRef,
    val eventAt: Instant,
    val recordedAt: Instant,
    val receivedAt: Instant,
    val sourceDevice: SourceDevice,
    val recordedOffline: Boolean,
)
