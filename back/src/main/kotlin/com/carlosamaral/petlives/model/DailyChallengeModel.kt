package com.carlosamaral.petlives.model

import jakarta.persistence.*
import jakarta.validation.constraints.*
import org.hibernate.annotations.CreationTimestamp
import org.hibernate.annotations.UpdateTimestamp
import org.hibernate.annotations.UuidGenerator
import java.time.Instant
import java.util.Date
import java.util.UUID

@Entity
@Table(name = "daily_challenge_tb")
class DailyChallengeModel {
    @Id
    @UuidGenerator(style = UuidGenerator.Style.AUTO)
    var id: UUID? = null

    @NotBlank(message = "Title can't be blank")
    @NotEmpty(message = "Title can't be empty")
    @NotNull(message = "Title can't be null")
    @Size(max = 200)
    var title: String = ""

    @NotBlank(message = "Description can't be blank")
    @NotEmpty(message = "Description can't be empty")
    @NotNull(message = "Description can't be null")
    @Size(max = 255)
    var description: String = ""

    @NotNull(message = "Day can't be null, the mask is: dd-MM-yyyy")
    @Temporal(TemporalType.DATE)
    var day: Date? = null

    @CreationTimestamp
    val createdAt: Instant = Instant.now()

    @UpdateTimestamp
    val updateAt: Instant? = null
}