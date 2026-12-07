package com.carlosamaral.petlives.identity.application

import com.carlosamaral.petlives.identity.domain.LinkRules
import com.carlosamaral.petlives.shared.audit.AuditAction
import com.carlosamaral.petlives.shared.audit.AuditWriter
import com.carlosamaral.petlives.shared.domain.ClientIds
import com.carlosamaral.petlives.shared.domain.FieldError
import com.carlosamaral.petlives.shared.domain.FieldErrors
import com.carlosamaral.petlives.shared.domain.Page
import com.carlosamaral.petlives.shared.domain.PageRequest
import com.carlosamaral.petlives.shared.domain.ProblemException
import com.carlosamaral.petlives.shared.domain.ProblemType
import com.carlosamaral.petlives.shared.domain.Problems
import com.carlosamaral.petlives.shared.domain.Profile
import com.carlosamaral.petlives.shared.domain.Uuid7
import com.carlosamaral.petlives.shared.persistence.FieldSpec
import com.carlosamaral.petlives.shared.persistence.FieldType
import com.carlosamaral.petlives.shared.persistence.ParseMode
import com.carlosamaral.petlives.shared.persistence.SpecParser
import com.carlosamaral.petlives.shared.security.ScopeService
import com.carlosamaral.petlives.shared.web.SourceDeviceResolver
import java.security.SecureRandom
import java.time.Clock
import java.time.Instant
import java.util.Base64
import java.util.UUID
import org.springframework.security.crypto.password.PasswordEncoder
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import tools.jackson.databind.JsonNode

/** Administração de usuários e vínculos (U1–U6, só ADMIN). */
@Service
class UserAdminService(
    private val repo: UserAdminRepository,
    private val auth: AuthService,
    private val encoder: PasswordEncoder,
    private val audit: AuditWriter,
    private val scope: ScopeService,
    private val devices: SourceDeviceResolver,
    private val clock: Clock,
) {
    private val random = SecureRandom()

    private val emailRegex = Regex("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$")
    private val createSpecs = listOf(
        FieldSpec("id", "id", FieldType.UUID),
        FieldSpec("name", "name", FieldType.STRING, required = true, nullable = false, min = 2.toBigDecimal(), max = 150.toBigDecimal()),
        FieldSpec("email", "email", FieldType.STRING, required = true, nullable = false, max = 254.toBigDecimal(), pattern = emailRegex,
            patternMessage = "E-mail inválido.", transform = { (it as String).lowercase() }),
        FieldSpec("profile", "profile", FieldType.ENUM, required = true, nullable = false, allowed = Profile.entries.map { it.name }.toSet()),
        FieldSpec("tutorId", "tutor_id", FieldType.UUID),
    )
    private val patchSpecs = listOf(
        FieldSpec("name", "name", FieldType.STRING, nullable = false, min = 2.toBigDecimal(), max = 150.toBigDecimal()),
        FieldSpec("email", "email", FieldType.STRING, nullable = false, max = 254.toBigDecimal(), pattern = emailRegex,
            patternMessage = "E-mail inválido.", transform = { (it as String).lowercase() }),
        FieldSpec("status", "status", FieldType.ENUM, nullable = false, allowed = setOf("ACTIVE", "INACTIVE")),
        FieldSpec("tutorId", "tutor_id", FieldType.UUID),
    )

    // ---------------------------------------------------------------- U1 / U2

    fun list(filter: UserFilter, request: PageRequest): Page<UserDto> = repo.page(filter, request)

    fun get(id: UUID): UserDto = repo.find(id) ?: throw Problems.notFound("Usuário não encontrado.")

    // ---------------------------------------------------------------- U3

    /** Cria o usuário com senha inatingível e envia o e-mail de definição de senha (mesmo fluxo de A4). */
    @Transactional
    fun create(body: JsonNode): Pair<UserDto, Boolean> {
        val parsed = SpecParser.parse(createSpecs, body, ParseMode.CREATE, ignore = setOf("companyIds", "addressIds"))
        val errors = FieldErrors().also { it.addAll(parsed.errors) }
        val companyIds = uuidSet(body, "companyIds", errors)
        val addressIds = uuidSet(body, "addressIds", errors)
        (parsed.values["id"] as UUID?)?.let { if (!ClientIds.isValid(it.toString())) errors.add("id", "INVALID_FORMAT", "Identificador (UUID) inválido.") }
        errors.throwIfAny()

        val profile = Profile.valueOf(parsed.values["profile"] as String)
        val email = parsed.values["email"] as String
        val tutorId = parsed.values["tutorId"] as UUID?
        validateLinks(profile, companyIds, addressIds, tutorId)

        val id = (parsed.values["id"] as UUID?) ?: Uuid7.generate()
        if (repo.idTaken(id)) {
            val existing = repo.find(id)
            if (existing != null && existing.email == email && existing.name == parsed.values["name"] && existing.profile == profile) return existing to false
            throw ProblemException(ProblemType.ID_ALREADY_USED, "Este identificador já foi usado por outro registro.")
        }
        if (repo.emailTaken(email)) throw ProblemException(ProblemType.EMAIL_ALREADY_USED, "Já existe um usuário com este e-mail.", listOf(FieldError("email", "UNIQUE", "E-mail já utilizado.")))

        val actor = scope.current()
        val device = devices.resolve(actor.profile)
        val unusable = encoder.encode(randomToken())!!
        repo.insert(NewUser(id, parsed.values["name"] as String, email, unusable, profile, tutorId, actor.id, device))
        repo.replaceLinks(id, companyIds, addressIds, actor.id, device)
        audit.record(
            AuditAction.CREATE, "app_user", id,
            changes = mapOf("profile" to mapOf("new" to profile.name), "name" to mapOf("changed" to true), "email" to mapOf("changed" to true)),
            metadata = mapOf("companyIds" to companyIds, "addressIds" to addressIds),
        )
        val dto = get(id)
        auth.sendPasswordLink(id, email, "PetLives: defina sua senha", "Sua conta no PetLives foi criada.")
        return dto to true
    }

    // ---------------------------------------------------------------- U4

    @Transactional
    fun patch(id: UUID, body: JsonNode): UserDto {
        if (body.has("profile")) throw ProblemException(ProblemType.PROFILE_IMMUTABLE, "O perfil não muda após a criação (um perfil por usuário).")
        val parsed = SpecParser.parse(patchSpecs, body, ParseMode.PATCH, ignore = setOf("baseVersion"))
        val errors = FieldErrors().also { it.addAll(parsed.errors) }
        if (!body.has("baseVersion") || !body.get("baseVersion").isIntegralNumber) errors.add("baseVersion", "REQUIRED", "Informe a versão em que a edição se baseou.")
        errors.throwIfAny()

        val current = get(id)
        val values = parsed.values
        val newEmail = values["email"] as String?
        if (newEmail != null && newEmail != current.email && repo.emailTaken(newEmail, exceptId = id)) {
            throw ProblemException(ProblemType.EMAIL_ALREADY_USED, "Já existe um usuário com este e-mail.", listOf(FieldError("email", "UNIQUE", "E-mail já utilizado.")))
        }
        val tutorPresent = body.has("tutorId")
        if (tutorPresent) {
            val tutorId = values["tutorId"] as UUID?
            if (current.profile != Profile.TUTOR) {
                if (tutorId != null) throw Problems.of(ProblemType.INVALID_LINKS, "Só o perfil TUTOR tem tutor vinculado.", FieldError("tutorId", "NOT_ALLOWED", "Só o perfil TUTOR tem tutor vinculado."))
            } else {
                val errs = LinkRules.validate(
                    Profile.TUTOR, current.companies.map { it.id }.toSet(), current.addresses.associate { it.id to it.companyId },
                    tutorId = tutorId, tutorCompanyId = tutorId?.let { repo.tutorCompany(it) },
                ).filter { it.field == "tutorId" }
                if (errs.isNotEmpty()) throw ProblemException(ProblemType.INVALID_LINKS, "Vínculos inválidos.", errs)
                if (tutorId != null && repo.tutorLinkedToOtherUser(tutorId, id)) {
                    throw ProblemException(ProblemType.INVALID_LINKS, "Este tutor já está vinculado a outro usuário.", listOf(FieldError("tutorId", "UNIQUE", "Tutor já vinculado a outro usuário.")))
                }
            }
        }
        val actor = scope.current()
        val device = devices.resolve(actor.profile)
        repo.update(id, UserPatch(values["name"] as String?, newEmail, values["status"] as String?, values["tutorId"] as UUID?, tutorPresent), actor.id, device)
        if (values["status"] == "INACTIVE") repo.revokeTokens(id, Instant.now(clock))
        val after = get(id)
        val changes = LinkedHashMap<String, Any?>()
        if (values.containsKey("name") && after.name != current.name) changes["name"] = mapOf("changed" to true)
        if (values.containsKey("email") && after.email != current.email) changes["email"] = mapOf("changed" to true)
        if (after.status != current.status) changes["status"] = mapOf("old" to current.status, "new" to after.status)
        if (after.tutorId != current.tutorId) changes["tutorId"] = mapOf("old" to current.tutorId, "new" to after.tutorId)
        if (changes.isNotEmpty()) audit.record(AuditAction.UPDATE, "app_user", id, changes = changes)
        return after
    }

    // ---------------------------------------------------------------- U5

    @Transactional
    fun delete(id: UUID) {
        val actor = scope.current()
        if (actor.id == id) throw ProblemException(ProblemType.CANNOT_DELETE_SELF, "Você não pode excluir o próprio usuário.")
        get(id)
        repo.softDelete(id, actor.id, devices.resolve(actor.profile))
        repo.revokeTokens(id, Instant.now(clock))
        audit.record(AuditAction.DELETE, "app_user", id)
    }

    // ---------------------------------------------------------------- U6

    @Transactional
    fun replaceLinks(id: UUID, body: JsonNode): UserDto {
        val current = get(id)
        val errors = FieldErrors()
        val unknown = body.propertyNames().filter { it != "companyIds" && it != "addressIds" }
        unknown.forEach { errors.add(it, "UNKNOWN_FIELD", "Campo desconhecido.") }
        val companyIds = uuidSet(body, "companyIds", errors)
        val addressIds = uuidSet(body, "addressIds", errors)
        errors.throwIfAny()
        validateLinks(current.profile, companyIds, addressIds, current.tutorId, exceptUserId = id)
        val actor = scope.current()
        repo.replaceLinks(id, companyIds, addressIds, actor.id, devices.resolve(actor.profile))
        audit.record(
            AuditAction.UPDATE, "app_user", id,
            changes = mapOf("links" to mapOf("changed" to true)),
            metadata = mapOf("companyIds" to companyIds, "addressIds" to addressIds),
        )
        return get(id)
    }

    // ---------------------------------------------------------------- internos

    private fun validateLinks(profile: Profile, companyIds: Set<UUID>, addressIds: Set<UUID>, tutorId: UUID?, exceptUserId: UUID? = null) {
        val existingCompanies = repo.existingCompanies(companyIds)
        val addressCompany = repo.addressCompanies(addressIds)
        val tutorCompany = tutorId?.let { repo.tutorCompany(it) }
        val errors = LinkRules.validate(
            profile = profile,
            companyIds = companyIds,
            addressCompany = addressIds.associateWith { addressCompany[it] },
            unknownCompanyIds = companyIds - existingCompanies,
            tutorId = tutorId,
            tutorCompanyId = tutorCompany,
        ).toMutableList()
        if (profile == Profile.TUTOR && tutorId != null && repo.tutorLinkedToOtherUser(tutorId, exceptUserId)) {
            errors += FieldError("tutorId", "UNIQUE", "Este tutor já está vinculado a outro usuário.")
        }
        if (errors.isNotEmpty()) throw ProblemException(ProblemType.INVALID_LINKS, "Os vínculos informados não respeitam as regras do perfil.", errors)
    }

    private fun uuidSet(body: JsonNode, field: String, errors: FieldErrors): Set<UUID> {
        val node = body.get(field) ?: return emptySet()
        if (node.isNull) return emptySet()
        if (!node.isArray) {
            errors.add(field, "INVALID_FORMAT", "Deve ser uma lista de identificadores.")
            return emptySet()
        }
        val result = LinkedHashSet<UUID>()
        node.forEachIndexed { i, item ->
            try {
                result += UUID.fromString(item.stringValue())
            } catch (e: Exception) {
                errors.add("$field[$i]", "INVALID_FORMAT", "Identificador (UUID) inválido.")
            }
        }
        return result
    }

    private fun randomToken(): String {
        val bytes = ByteArray(32)
        random.nextBytes(bytes)
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)
    }
}
