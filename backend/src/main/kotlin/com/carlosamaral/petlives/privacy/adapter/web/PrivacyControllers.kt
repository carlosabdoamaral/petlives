package com.carlosamaral.petlives.privacy.adapter.web

import com.carlosamaral.petlives.privacy.application.AnonymizationService
import com.carlosamaral.petlives.privacy.application.AnonymizeResponse
import com.carlosamaral.petlives.privacy.application.PersonalDataExport
import com.carlosamaral.petlives.privacy.application.PersonalDataService
import com.carlosamaral.petlives.shared.domain.Problems
import com.carlosamaral.petlives.shared.security.ScopeService
import java.util.UUID
import org.springframework.security.access.prepost.PreAuthorize
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController
import tools.jackson.databind.JsonNode

/** P1 e P2 (`/api/admin/v1/tutors/{id}`): só ADMIN. */
@RestController
@RequestMapping("/api/admin/v1/tutors")
class TutorPrivacyController(private val personalData: PersonalDataService, private val anonymization: AnonymizationService) {

    @GetMapping("/{id}/personal-data")
    fun personalData(@PathVariable id: UUID): PersonalDataExport = personalData.exportFor(id, "P1")

    @PostMapping("/{id}/anonymize")
    fun anonymize(@PathVariable id: UUID, @RequestBody body: JsonNode): AnonymizeResponse = anonymization.anonymize(id, body)
}

/** P3 (`/api/web/v1/me/personal-data`): o tutor exporta os próprios dados. */
@RestController
@RequestMapping("/api/web/v1/me")
class MePrivacyController(private val personalData: PersonalDataService, private val scope: ScopeService) {

    @GetMapping("/personal-data")
    @PreAuthorize("hasRole('TUTOR')")
    fun personalData(): PersonalDataExport {
        val tutorId = scope.current().tutorId ?: throw Problems.notFound("Tutor não encontrado.")
        return personalData.exportFor(tutorId, "P3")
    }
}
