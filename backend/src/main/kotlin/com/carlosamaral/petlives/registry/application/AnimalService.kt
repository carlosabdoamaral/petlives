package com.carlosamaral.petlives.registry.application

import com.carlosamaral.petlives.organization.application.readClientId
import com.carlosamaral.petlives.registry.adapter.persistence.AnimalFilter
import com.carlosamaral.petlives.registry.adapter.persistence.AnimalReader
import com.carlosamaral.petlives.registry.adapter.persistence.AnimalRow
import com.carlosamaral.petlives.registry.adapter.persistence.RegistryQueries
import com.carlosamaral.petlives.registry.domain.AgeRules
import com.carlosamaral.petlives.registry.domain.GenealogyRules
import com.carlosamaral.petlives.registry.domain.IdentifierRules
import com.carlosamaral.petlives.registry.domain.ParentInfo
import com.carlosamaral.petlives.shared.audit.AuditAction
import com.carlosamaral.petlives.shared.audit.AuditWriter
import com.carlosamaral.petlives.shared.audit.AuthorRefs
import com.carlosamaral.petlives.shared.config.PetlivesProperties
import com.carlosamaral.petlives.shared.domain.AddressRef
import com.carlosamaral.petlives.shared.domain.CodeLabel
import com.carlosamaral.petlives.shared.domain.FieldError
import com.carlosamaral.petlives.shared.domain.FieldErrors
import com.carlosamaral.petlives.shared.domain.Page
import com.carlosamaral.petlives.shared.domain.PageRequest
import com.carlosamaral.petlives.shared.domain.ProblemException
import com.carlosamaral.petlives.shared.domain.ProblemType
import com.carlosamaral.petlives.shared.domain.Problems
import com.carlosamaral.petlives.shared.domain.Uuid7
import com.carlosamaral.petlives.shared.integration.OpenConflictQuery
import com.carlosamaral.petlives.shared.persistence.BaseVersion
import com.carlosamaral.petlives.shared.persistence.LwwPatcher
import com.carlosamaral.petlives.shared.persistence.ParseMode
import com.carlosamaral.petlives.shared.persistence.SpecParser
import com.carlosamaral.petlives.shared.security.ScopeService
import com.carlosamaral.petlives.shared.web.SourceDeviceResolver
import java.time.Clock
import java.time.LocalDate
import java.time.ZoneId
import java.util.UUID
import org.springframework.beans.factory.ObjectProvider
import org.springframework.jdbc.core.simple.JdbcClient
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import tools.jackson.databind.JsonNode
import tools.jackson.databind.ObjectMapper
import tools.jackson.databind.node.ObjectNode

/** Pedido de identificação já normalizado (criação do animal e N7). */
data class IdentifierInput(val type: String, val value: String, val appliedAt: LocalDate?)

/** N1–N6: cadastro de animais. Identificações e pelagem ficam em [AnimalExtrasService]. */
@Service
class AnimalService(
    private val reader: AnimalReader,
    private val queries: RegistryQueries,
    private val lww: LwwPatcher,
    private val audit: AuditWriter,
    private val scope: ScopeService,
    private val devices: SourceDeviceResolver,
    private val authors: AuthorRefs,
    private val extras: AnimalExtrasService,
    private val jdbc: JdbcClient,
    private val mapper: ObjectMapper,
    private val clock: Clock,
    private val props: PetlivesProperties,
    private val openConflicts: ObjectProvider<OpenConflictQuery>,
    private val reproductiveStatusPort: ObjectProvider<com.carlosamaral.petlives.shared.integration.ReproductiveStatusPort>,
) {
    private fun today(): LocalDate = LocalDate.now(clock.withZone(ZoneId.of(props.timezone)))

    // ------------------------------------------------------------------ leitura

    fun list(filter: AnimalFilter, request: PageRequest): Page<AnimalSummaryDto> {
        val observer = scope.isObserver()
        val page = reader.page(filter, request)
        val counts = reader.activeAlertCounts(page.items.map { it.id })
        return page.map { summary(it, observer, counts[it.id] ?: AlertCountsDto()) }
    }

    fun get(id: UUID): AnimalDetailDto = detail(reader.find(id) ?: throw Problems.notFound("Animal não encontrado."))

    fun summary(r: AnimalRow, redactTutor: Boolean, activeAlerts: AlertCountsDto = AlertCountsDto()): AnimalSummaryDto = AnimalSummaryDto(
        r.id, r.name, SpeciesRefDto(r.speciesId, r.speciesCode, r.speciesName), r.breedId?.let { BreedRefDto(it, r.breedName ?: "") }, r.breedKind, r.sex,
        r.birthDate, r.birthDateEstimated, AgeRules.ageMonths(r.birthDate, today()), AddressRef(r.addressId, r.addressName, r.companyId),
        if (redactTutor || r.tutorId == null) null else TutorRefDto(r.tutorId, r.tutorName ?: "", r.tutorPhone, r.tutorEmail),
        redactTutor, r.status, activeAlerts, r.validated,
    )

    private fun detail(r: AnimalRow): AnimalDetailDto {
        val observer = scope.isObserver()
        val identifiers = reader.identifiers(r.id)
        val refs = reader.refs(listOfNotNull(r.motherId, r.fatherId))
        return AnimalDetailDto(
            summary = summary(r, observer, reader.activeAlertCounts(listOf(r.id))[r.id] ?: AlertCountsDto()),
            version = r.version,
            coat = CoatDto(r.coatColorId?.let { CodeLabel(r.coatColorCode ?: "", r.coatColorName ?: "") }, r.coatPattern, r.hairType, r.markingsDescription),
            identifiers = identifiers,
            breedOrigins = reader.breedOrigins(r.id),
            mother = r.motherId?.let { refs[it] }, father = r.fatherId?.let { refs[it] },
            motherExternal = r.motherExternalName?.let { ExternalParentDto(it, r.motherExternalRegistry) },
            fatherExternal = r.fatherExternalName?.let { ExternalParentDto(it, r.fatherExternalRegistry) },
            reproductiveStatus = if (r.sex == "FEMALE") reproductiveStatusPort.ifAvailable?.statusOf(r.id, r.sex) else null,
            completeness = completeness(r, identifiers),
            validatedBy = authors.one(r.validatedBy, observer), validatedAt = r.validatedAt,
            openConflicts = openConflicts.getIfAvailable()?.openFieldConflicts(scope.current(), "animal", r.id)
                ?.map { OpenConflictDto(it.field, it.conflictId) } ?: emptyList(),
            createdAt = r.createdAt, updatedAt = r.updatedAt,
        )
    }

    private fun completeness(r: AnimalRow, identifiers: List<AnimalIdentifierDto>): CompletenessDto {
        val fields = reader.completenessFields()
        if (fields.isEmpty()) return CompletenessDto(100, emptyList())
        fun present(path: String): Boolean = when (path) {
            "animal.species", "animal.sex", "animal.address" -> true
            "animal.breed" -> r.breedKind != "DEFINED" || r.breedId != null
            "animal.birthDate" -> r.birthDate != null
            "animal.tutor" -> r.tutorId != null
            "animal.identification" -> identifiers.any { it.status == "ACTIVE" }
            "animal.coatColor" -> r.coatColorId != null
            else -> true
        }
        val total = fields.sumOf { it.weight }
        val missing = fields.filter { !present(it.fieldPath) }
        val done = total - missing.sumOf { it.weight }
        return CompletenessDto(if (total == 0) 100 else done * 100 / total, missing.map { CodeLabel(it.code, it.label) })
    }

    // ------------------------------------------------------------------ N3 criação

    /** Devolve `(animal, criado)`; `criado = false` na repetição idempotente do mesmo `id` com o mesmo conteúdo. */
    @Transactional
    fun create(body: JsonNode): Pair<AnimalDetailDto, Boolean> {
        val actor = scope.current()
        val errors = FieldErrors()
        val flat = flatten(body, errors)
        val parsed = SpecParser.parse(AnimalSpecs.create, flat, ParseMode.CREATE, ignore = EXTRA_KEYS)
        errors.addAll(parsed.errors)
        val clientId = readClientId(body, errors)
        val origins = uuidList(body, "breedOriginIds", errors)
        val identifiers = identifierInputs(body, errors)
        errors.throwIfAny()

        val values = LinkedHashMap(parsed.values)
        if (actor.isTutor) values["tutorId"] = actor.tutorId
        val addressId = values["addressId"] as UUID
        scope.requireAddress(addressId)
        val speciesId = values["speciesId"] as UUID
        if (!queries.speciesExists(speciesId)) throw Problems.validation("speciesId", "NOT_FOUND", "Espécie não encontrada.")

        val id = clientId ?: Uuid7.generate()
        if (clientId != null && lww.existingForCreate("animal", id, AnimalSpecs.create, values) { visible(id) }) return get(id) to false

        validateState(id, values, values.keys, origins.toSet())
        checkIdentifiers(identifiers, null)

        lww.insert("animal", id, AnimalSpecs.create, values, actor.id, devices.resolve(actor.profile), extra = mapOf("status" to "ACTIVE"))
        replaceOrigins(id, origins.toSet(), actor.id)
        identifiers.forEach { extras.insertIdentifier(id, null, it, actor.id) }
        audit.record(
            AuditAction.CREATE, "animal", id, addressId = addressId,
            changes = AuditWriter.created(values),
            metadata = if (identifiers.isEmpty()) null else mapOf("identifierCount" to identifiers.size),
        )
        return get(id) to true
    }

    private fun visible(id: UUID): Boolean = reader.find(id) != null

    // ------------------------------------------------------------------ N4 edição

    @Transactional
    fun patch(id: UUID, body: JsonNode): AnimalDetailDto {
        val actor = scope.current()
        scope.requireAnimal(id)
        val errors = FieldErrors()
        val flat = flatten(body, errors)
        val parsed = SpecParser.parse(AnimalSpecs.all, flat, ParseMode.PATCH, ignore = EXTRA_KEYS + "baseVersion")
        errors.addAll(parsed.errors)
        val baseVersion = BaseVersion.read(body, errors)
        val origins = if (body.has("breedOriginIds")) uuidList(body, "breedOriginIds", errors).toSet() else null
        if (body.has("identifiers")) errors.add("identifiers", "NOT_EDITABLE", "Use as rotas de identificação para alterar identificadores.")
        errors.throwIfAny()

        val changes = LinkedHashMap(parsed.values)
        if (actor.isTutor) {
            val current = reader.find(id) ?: throw Problems.notFound("Animal não encontrado.")
            if (current.validated) throw Problems.forbidden("O cadastro já foi validado por um veterinário; apenas a equipe pode editá-lo.")
            if (changes.containsKey("status")) throw Problems.validation("status", "NOT_EDITABLE", "Este campo não pode ser alterado.")
            changes.remove("tutorId")
        }
        (changes["addressId"] as UUID?)?.let { scope.requireAddress(it) }

        val row = lww.load("animal", id, AnimalSpecs.all, forUpdate = true) ?: throw Problems.notFound("Animal não encontrado.")
        val before = row.values["addressId"] as UUID
        val outcome = lww.applyPatch("animal", row, AnimalSpecs.all, changes, baseVersion, actor.id, devices.resolve(actor.profile), validate = { merged ->
            val touched = changes.keys
            val merged2 = merged
            val effectiveOrigins = origins
            validateState(id, merged2, touched, effectiveOrigins)
        })
        val kindAfter = outcome.applied["breedKind"] ?: row.values["breedKind"]
        if (origins != null || (outcome.applied.containsKey("breedKind") && kindAfter != "CROSSBREED")) {
            replaceOrigins(id, if (kindAfter == "CROSSBREED") (origins ?: emptySet()) else emptySet(), actor.id)
        }
        if (outcome.wrote) {
            val after = (outcome.applied["addressId"] as UUID?) ?: before
            audit.record(
                AuditAction.UPDATE, "animal", id, addressId = after, changes = AuditWriter.diff(outcome.before, outcome.applied),
                metadata = if (after != before) mapOf("transferFromAddressId" to before, "transferToAddressId" to after) else null,
            )
        }
        return get(id)
    }

    // ------------------------------------------------------------------ N5 exclusão, N6 validação

    @Transactional
    fun delete(id: UUID) {
        val access = scope.requireAnimal(id)
        val actor = scope.current()
        lww.softDelete("animal", id, actor.id, devices.resolve(actor.profile))
        audit.record(AuditAction.DELETE, "animal", id, addressId = access.addressId)
    }

    @Transactional
    fun validate(id: UUID): AnimalDetailDto {
        val access = scope.requireAnimal(id)
        val row = reader.find(id) ?: throw Problems.notFound("Animal não encontrado.")
        if (row.validated) throw ProblemException(ProblemType.ALREADY_VALIDATED, "Este cadastro já está validado.")
        val actor = scope.current()
        jdbc.sql("UPDATE animal SET validated_by = :by, validated_at = now(), updated_by = :by, source_device = :device WHERE id = :id")
            .param("by", actor.id).param("device", devices.resolve(actor.profile).name).param("id", id).update()
        audit.record(AuditAction.VALIDATE, "animal", id, addressId = access.addressId)
        return get(id)
    }

    // ------------------------------------------------------------------ regras

    /**
     * Valida o estado resultante (criação ou PATCH mesclado). Só reavalia o que mudou, para que uma edição
     * qualquer não falhe por um ascendente que saiu do escopo depois (ex.: transferência).
     */
    private fun validateState(id: UUID, v: Map<String, Any?>, touched: Set<String>, origins: Set<UUID>?) {
        val errors = FieldErrors()
        val speciesId = v["speciesId"] as UUID
        val birth = v["birthDate"] as LocalDate?
        if ("birthDate" in touched && birth != null && birth.isAfter(today())) {
            errors.add("birthDate", "OUT_OF_RANGE", "A data de nascimento não pode ser futura.")
        }
        val breedTouched = "breedKind" in touched || "breedId" in touched || origins != null
        val kind = v["breedKind"] as String
        val breedId = v["breedId"] as UUID?
        if (breedTouched) {
            if (kind == "DEFINED" && breedId == null) errors.add("breedId", "REQUIRED", "Informe a raça.")
            if (kind != "DEFINED" && breedId != null) errors.add("breedId", "INVALID_VALUE", "A raça só é informada quando breedKind é DEFINED.")
            if (kind != "CROSSBREED" && !origins.isNullOrEmpty()) errors.add("breedOriginIds", "INVALID_VALUE", "As raças de origem só valem para breedKind CROSSBREED.")
        }
        val coatId = v["coatColorId"] as UUID?
        if ("coatColorId" in touched && coatId != null) {
            val coatSpecies = queries.coatColorSpecies(coatId)
            if (coatSpecies == null) errors.add("coatColorId", "NOT_FOUND", "Cor de pelagem não encontrada.")
            else if (coatSpecies != speciesId) errors.add("coatColorId", "INVALID_VALUE", "A cor de pelagem não pertence à espécie do animal.")
        }
        val tutorId = v["tutorId"] as UUID?
        if (tutorId != null && ("tutorId" in touched || "addressId" in touched)) {
            val tutor = queries.tutor(tutorId)
            val address = queries.address(v["addressId"] as UUID)
            if (tutor == null) errors.add("tutorId", "NOT_FOUND", "Tutor não encontrado.")
            else if (tutor.anonymized) errors.add("tutorId", "INVALID_VALUE", "Tutor anonimizado não pode receber animais.")
            else if (address != null && tutor.companyId != address.companyId) errors.add("tutorId", "INVALID_VALUE", "O tutor deve ser da mesma empresa do endereço.")
        }
        for ((side, idKey, nameKey) in listOf(Triple("mother", "motherId", "motherExternalName"), Triple("father", "fatherId", "fatherExternalName"))) {
            if (v[idKey] != null && v[nameKey] != null) errors.add(nameKey, "CONFLICT", "Informe o ascendente cadastrado ou o externo, não os dois ($side).")
        }
        errors.throwIfAny()

        if (breedTouched) {
            val mismatched = ArrayList<FieldError>()
            fun check(field: String, breed: UUID) {
                val species = queries.breedSpecies(breed)
                if (species == null) errors.add(field, "NOT_FOUND", "Raça não encontrada.")
                else if (species != speciesId) mismatched += FieldError(field, "BREED_SPECIES_MISMATCH", "A raça não pertence à espécie do animal.")
            }
            if (kind == "DEFINED" && breedId != null) check("breedId", breedId)
            origins?.forEach { check("breedOriginIds", it) }
            errors.throwIfAny()
            if (mismatched.isNotEmpty()) throw ProblemException(ProblemType.BREED_SPECIES_MISMATCH, "A raça informada não pertence à espécie do animal.", mismatched)
        }

        if (touched.any { it in GENEALOGY_KEYS }) {
            val motherId = v["motherId"] as UUID?
            val fatherId = v["fatherId"] as UUID?
            val mother = motherId?.let { queries.parent(it) ?: run { errors.add("motherId", "NOT_FOUND", "Animal não encontrado."); null } }
            val father = fatherId?.let { queries.parent(it) ?: run { errors.add("fatherId", "NOT_FOUND", "Animal não encontrado."); null } }
            errors.throwIfAny()
            val problems = GenealogyRules.validate(
                animalId = id, speciesId = speciesId, birthDate = birth, mother = mother as ParentInfo?, father = father as ParentInfo?,
                motherAncestors = mother?.let { queries.ancestorsInclusive(it.id) } ?: emptySet(),
                fatherAncestors = father?.let { queries.ancestorsInclusive(it.id) } ?: emptySet(),
            )
            if (problems.isNotEmpty()) throw ProblemException(ProblemType.GENEALOGY_INVALID, "A genealogia informada é inválida.", problems)
        }
    }

    private fun checkIdentifiers(inputs: List<IdentifierInput>, exceptAnimal: UUID?) {
        val seen = HashSet<Pair<String, String>>()
        inputs.forEachIndexed { i, input ->
            val key = input.type to input.value
            if (input.type in IdentifierRules.UNIQUE_TYPES && (!seen.add(key) || queries.identifierTaken(input.type, input.value))) {
                throw ProblemException(
                    ProblemType.IDENTIFIER_ALREADY_USED, "Esta identificação já está em uso por outro animal.",
                    listOf(FieldError("identifiers[$i].value", "UNIQUE", "Identificação já utilizada.")),
                )
            }
        }
    }

    private fun replaceOrigins(animalId: UUID, wanted: Set<UUID>, userId: UUID?) {
        val device = devices.resolve(scope.current().profile).name
        val current = jdbc.sql("SELECT breed_id FROM animal_breed_origin WHERE animal_id = :a AND deleted_at IS NULL").param("a", animalId)
            .query { rs, _ -> rs.getObject("breed_id", UUID::class.java) }.set()
        (current - wanted).forEach {
            jdbc.sql("UPDATE animal_breed_origin SET deleted_at = now(), updated_by = :by, source_device = :d WHERE animal_id = :a AND breed_id = :b AND deleted_at IS NULL")
                .param("by", userId).param("d", device).param("a", animalId).param("b", it).update()
        }
        (wanted - current).forEach {
            jdbc.sql("INSERT INTO animal_breed_origin (id, created_by, updated_by, source_device, animal_id, breed_id) VALUES (:id, :by, :by, :d, :a, :b)")
                .param("id", Uuid7.generate()).param("by", userId).param("d", device).param("a", animalId).param("b", it).update()
        }
    }

    // ------------------------------------------------------------------ corpo da requisição

    /** Converte `motherExternal`/`fatherExternal` aninhados nos campos planos e remove as chaves que não são colunas. */
    private fun flatten(body: JsonNode, errors: FieldErrors): JsonNode {
        if (!body.isObject) return body
        val out: ObjectNode = mapper.createObjectNode()
        for ((key, value) in body.properties()) {
            when (key) {
                "motherExternal", "fatherExternal" -> {
                    val prefix = key.removeSuffix("External") + "External"
                    if (value.isNull) {
                        out.putNull("${prefix}Name"); out.putNull("${prefix}Registry")
                    } else if (!value.isObject) {
                        errors.add(key, "INVALID_FORMAT", "Deve ser um objeto { name, registry }.")
                    } else {
                        for (inner in value.propertyNames()) if (inner != "name" && inner != "registry") errors.add("$key.$inner", "UNKNOWN_FIELD", "Campo desconhecido.")
                        if (!value.has("name") || !value.get("name").isString || value.get("name").stringValue().isBlank()) errors.add("$key.name", "REQUIRED", "Campo obrigatório.")
                        out.set("${prefix}Name", value.get("name") ?: mapper.nullNode())
                        out.set("${prefix}Registry", value.get("registry") ?: mapper.nullNode())
                    }
                }
                else -> if (key !in EXTRA_KEYS) out.set(key, value)
            }
        }
        return out
    }

    private fun uuidList(body: JsonNode, field: String, errors: FieldErrors): List<UUID> {
        val node = body.get(field) ?: return emptyList()
        if (node.isNull) return emptyList()
        if (!node.isArray) { errors.add(field, "INVALID_FORMAT", "Deve ser uma lista de identificadores."); return emptyList() }
        val list = ArrayList<UUID>()
        node.forEachIndexed { i, item ->
            try { list += UUID.fromString(item.stringValue()) } catch (e: Exception) { errors.add("$field[$i]", "INVALID_FORMAT", "Identificador (UUID) inválido.") }
        }
        return list
    }

    private fun identifierInputs(body: JsonNode, errors: FieldErrors): List<IdentifierInput> {
        val node = body.get("identifiers") ?: return emptyList()
        if (node.isNull) return emptyList()
        if (!node.isArray) { errors.add("identifiers", "INVALID_FORMAT", "Deve ser uma lista."); return emptyList() }
        val result = ArrayList<IdentifierInput>()
        node.forEachIndexed { i, item -> extras.parseIdentifier(item, "identifiers[$i]", errors)?.let { result += it } }
        return result
    }

    companion object {
        /** Chaves do corpo que não são colunas de `animal` (tratadas à parte). */
        private val EXTRA_KEYS = setOf("id", "breedOriginIds", "identifiers", "motherExternal", "fatherExternal")
        private val GENEALOGY_KEYS = setOf("motherId", "fatherId", "sex", "birthDate", "speciesId")
    }
}
