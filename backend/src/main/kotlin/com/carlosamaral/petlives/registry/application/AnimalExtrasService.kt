package com.carlosamaral.petlives.registry.application

import com.carlosamaral.petlives.organization.application.readClientId
import com.carlosamaral.petlives.registry.adapter.persistence.AnimalReader
import com.carlosamaral.petlives.registry.adapter.persistence.RegistryQueries
import com.carlosamaral.petlives.registry.domain.IdentifierRules
import com.carlosamaral.petlives.shared.audit.AuditAction
import com.carlosamaral.petlives.shared.audit.AuditWriter
import com.carlosamaral.petlives.shared.audit.AuthorRefs
import com.carlosamaral.petlives.shared.config.PetlivesProperties
import com.carlosamaral.petlives.shared.domain.AuthorRef
import com.carlosamaral.petlives.shared.domain.Authorship
import com.carlosamaral.petlives.shared.domain.CodeLabel
import com.carlosamaral.petlives.shared.domain.FieldError
import com.carlosamaral.petlives.shared.domain.FieldErrors
import com.carlosamaral.petlives.shared.domain.ProblemException
import com.carlosamaral.petlives.shared.domain.ProblemType
import com.carlosamaral.petlives.shared.domain.Problems
import com.carlosamaral.petlives.shared.domain.SourceDevice
import com.carlosamaral.petlives.shared.domain.Uuid7
import com.carlosamaral.petlives.shared.persistence.LwwPatcher
import com.carlosamaral.petlives.shared.persistence.instant
import com.carlosamaral.petlives.shared.persistence.localDateOrNull
import com.carlosamaral.petlives.shared.persistence.uuid
import com.carlosamaral.petlives.shared.persistence.uuidOrNull
import com.carlosamaral.petlives.shared.security.ScopeService
import com.carlosamaral.petlives.shared.web.SourceDeviceResolver
import java.time.Clock
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeParseException
import java.util.UUID
import org.springframework.dao.DuplicateKeyException
import org.springframework.jdbc.core.simple.JdbcClient
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import tools.jackson.databind.JsonNode

/** N7 (identificações), N8 (status de identificação) e N9 (troca de pelagem). */
@Service
class AnimalExtrasService(
    private val jdbc: JdbcClient,
    private val queries: RegistryQueries,
    private val reader: AnimalReader,
    private val lww: LwwPatcher,
    private val audit: AuditWriter,
    private val authors: AuthorRefs,
    private val scope: ScopeService,
    private val devices: SourceDeviceResolver,
    private val clock: Clock,
    private val props: PetlivesProperties,
) {
    // ------------------------------------------------------------------ N7

    /** Lê `{type, value, appliedAt?}` (usado também em `identifiers[]` da criação do animal). */
    fun parseIdentifier(node: JsonNode, prefix: String, errors: FieldErrors): IdentifierInput? {
        if (!node.isObject) { errors.add(prefix, "INVALID_FORMAT", "Deve ser um objeto."); return null }
        for (name in node.propertyNames()) if (name !in setOf("id", "type", "value", "appliedAt")) errors.add("$prefix.$name", "UNKNOWN_FIELD", "Campo desconhecido.")
        val type = node.get("type")?.takeIf { it.isString }?.stringValue()
        if (type == null) { errors.add("$prefix.type", "REQUIRED", "Campo obrigatório."); return null }
        if (type !in IdentifierRules.TYPES) { errors.add("$prefix.type", "INVALID_VALUE", "Tipo inválido."); return null }
        val raw = node.get("value")?.takeIf { it.isString }?.stringValue()
        if (raw == null) { errors.add("$prefix.value", "REQUIRED", "Campo obrigatório."); return null }
        val (value, err) = IdentifierRules.normalize(type, raw, "$prefix.value")
        if (err != null) { errors.add(err); return null }
        var appliedAt: LocalDate? = null
        val applied = node.get("appliedAt")
        if (applied != null && !applied.isNull) {
            try { appliedAt = LocalDate.parse(applied.stringValue()) } catch (e: Exception) {
                errors.add("$prefix.appliedAt", "INVALID_FORMAT", "Use o formato AAAA-MM-DD."); return null
            }
        }
        return IdentifierInput(type, value!!, appliedAt)
    }

    fun insertIdentifier(animalId: UUID, clientId: UUID?, input: IdentifierInput, userId: UUID?): UUID {
        val id = clientId ?: Uuid7.generate()
        val device = devices.resolve(scope.current().profile).name
        try {
            jdbc.sql(
                "INSERT INTO animal_identifier (id, created_by, updated_by, source_device, animal_id, type, value, applied_at, status) " +
                    "VALUES (:id, :by, :by, :d, :a, :t, :v, :applied, 'ACTIVE')",
            ).param("id", id).param("by", userId).param("d", device).param("a", animalId).param("t", input.type).param("v", input.value)
                .param("applied", input.appliedAt).update()
        } catch (e: DuplicateKeyException) {
            throw ProblemException(
                ProblemType.IDENTIFIER_ALREADY_USED, "Esta identificação já está em uso por outro animal.",
                listOf(FieldError("value", "UNIQUE", "Identificação já utilizada.")),
            )
        }
        return id
    }

    @Transactional
    fun addIdentifier(animalId: UUID, body: JsonNode): Pair<AnimalIdentifierDto, Boolean> {
        val access = scope.requireAnimal(animalId)
        val errors = FieldErrors()
        val input = parseIdentifier(body, "body", errors)
        val clientId = readClientId(body, errors)
        errors.throwIfAny()
        input!!
        if (clientId != null) {
            findIdentifier(clientId)?.let { (ownerAnimal, dto) ->
                if (ownerAnimal == animalId && dto.type == input.type && dto.value == input.value) return dto to false
                throw ProblemException(ProblemType.ID_ALREADY_USED, "Este identificador já foi usado por outro registro.")
            }
        }
        if (input.type in IdentifierRules.UNIQUE_TYPES && queries.identifierTaken(input.type, input.value)) {
            throw ProblemException(
                ProblemType.IDENTIFIER_ALREADY_USED, "Esta identificação já está em uso por outro animal.",
                listOf(FieldError("value", "UNIQUE", "Identificação já utilizada.")),
            )
        }
        val actor = scope.current()
        val id = insertIdentifier(animalId, clientId, input, actor.id)
        audit.record(AuditAction.CREATE, "animal_identifier", id, addressId = access.addressId, changes = mapOf("type" to mapOf("new" to input.type)), metadata = mapOf("animalId" to animalId))
        return findIdentifier(id)!!.second to true
    }

    private fun findIdentifier(id: UUID): Pair<UUID, AnimalIdentifierDto>? =
        jdbc.sql("SELECT id, animal_id, type, value, applied_at, status FROM animal_identifier WHERE id = :id AND deleted_at IS NULL").param("id", id).query { rs, _ ->
            rs.uuid("animal_id") to AnimalIdentifierDto(rs.uuid("id"), rs.getString("type"), rs.getString("value"), rs.localDateOrNull("applied_at"), rs.getString("status"))
        }.optional().orElse(null)

    // ------------------------------------------------------------------ N8

    @Transactional
    fun patchIdentifier(animalId: UUID, identifierId: UUID, body: JsonNode): AnimalIdentifierDto {
        val access = scope.requireAnimal(animalId)
        val (owner, current) = findIdentifier(identifierId) ?: throw Problems.notFound("Identificação não encontrada.")
        if (owner != animalId) throw Problems.notFound("Identificação não encontrada.")
        val errors = FieldErrors()
        if (!body.isObject) errors.add("body", "INVALID_FORMAT", "O corpo deve ser um objeto JSON.")
        else body.propertyNames().filter { it != "status" && it != "replacedById" }.forEach { errors.add(it, "UNKNOWN_FIELD", "Campo desconhecido.") }
        val status = body.get("status")?.takeIf { it.isString }?.stringValue()
        if (status == null || status !in setOf("LOST", "REPLACED")) errors.add("status", "INVALID_VALUE", "Informe LOST ou REPLACED.")
        var replacedBy: UUID? = null
        val replacedNode = body.get("replacedById")
        if (replacedNode != null && !replacedNode.isNull) {
            try { replacedBy = UUID.fromString(replacedNode.stringValue()) } catch (e: Exception) { errors.add("replacedById", "INVALID_FORMAT", "Identificador (UUID) inválido.") }
            if (status == "LOST") errors.add("replacedById", "INVALID_VALUE", "Só se informa a substituta quando o status é REPLACED.")
        }
        errors.throwIfAny()
        if (current.status != "ACTIVE") throw Problems.validation("status", "INVALID_TRANSITION", "Só identificações ativas mudam de status.")
        if (replacedBy != null) {
            val replacement = findIdentifier(replacedBy)
            if (replacement == null || replacement.first != animalId || replacedBy == identifierId) {
                throw Problems.validation("replacedById", "INVALID_VALUE", "A substituta deve ser outra identificação do mesmo animal.")
            }
        }
        val actor = scope.current()
        jdbc.sql("UPDATE animal_identifier SET status = :s, replaced_by_id = :r, updated_by = :by, source_device = :d WHERE id = :id")
            .param("s", status).param("r", replacedBy).param("by", actor.id).param("d", devices.resolve(actor.profile).name).param("id", identifierId).update()
        audit.record(
            AuditAction.UPDATE, "animal_identifier", identifierId, addressId = access.addressId,
            changes = mapOf("status" to mapOf("old" to current.status, "new" to status)), metadata = mapOf("animalId" to animalId),
        )
        return findIdentifier(identifierId)!!.second
    }

    // ------------------------------------------------------------------ N9

    @Transactional
    fun changeCoat(animalId: UUID, body: JsonNode): Pair<CoatHistoryDto, Boolean> {
        val access = scope.requireAnimal(animalId)
        val errors = FieldErrors()
        if (!body.isObject) errors.add("body", "INVALID_FORMAT", "O corpo deve ser um objeto JSON.")
        else body.propertyNames().filter { it !in COAT_KEYS }.forEach { errors.add(it, "UNKNOWN_FIELD", "Campo desconhecido.") }
        val clientId = readClientId(body, errors)
        fun text(name: String, max: Int): String? {
            val n = body.get(name) ?: return null
            if (n.isNull) return null
            if (!n.isString) { errors.add(name, "INVALID_FORMAT", "Deve ser um texto."); return null }
            val t = n.stringValue().trim()
            if (t.length > max) { errors.add(name, "INVALID_FORMAT", "Máximo de $max caracteres."); return null }
            return t.ifEmpty { null }
        }
        val pattern = text("coatPattern", 100)
        val hair = text("hairType", 50)
        val markings = text("markingsDescription", 2000)
        val note = text("note", 500)
        var colorId: UUID? = null
        body.get("coatColorId")?.takeIf { !it.isNull }?.let {
            try { colorId = UUID.fromString(it.stringValue()) } catch (e: Exception) { errors.add("coatColorId", "INVALID_FORMAT", "Identificador (UUID) inválido.") }
        }
        var changedAt: LocalDate? = null
        val changedNode = body.get("changedAt")
        if (changedNode == null || changedNode.isNull) errors.add("changedAt", "REQUIRED", "Campo obrigatório.")
        else try { changedAt = LocalDate.parse(changedNode.stringValue()) } catch (e: Exception) { errors.add("changedAt", "INVALID_FORMAT", "Use o formato AAAA-MM-DD.") }
        if (colorId == null && pattern == null && hair == null && markings == null && errors.all().isEmpty()) {
            errors.add("coatColorId", "REQUIRED", "Informe ao menos um dado de pelagem.")
        }
        errors.throwIfAny()
        val today = LocalDate.now(clock.withZone(ZoneId.of(props.timezone)))
        if (changedAt!!.isAfter(today)) throw Problems.validation("changedAt", "OUT_OF_RANGE", "A data da mudança não pode ser futura.")
        colorId?.let {
            val species = queries.coatColorSpecies(it) ?: throw Problems.validation("coatColorId", "NOT_FOUND", "Cor de pelagem não encontrada.")
            if (species != access.speciesId) throw Problems.validation("coatColorId", "INVALID_VALUE", "A cor de pelagem não pertence à espécie do animal.")
        }
        clientId?.let { id ->
            coatHistory(id)?.let { existing ->
                val same = existing.second == animalId && existing.first.coatColor?.let { true } == (colorId != null) && existing.first.coatPattern == pattern &&
                    existing.first.hairType == hair && existing.first.markingsDescription == markings && existing.first.changedAt == changedAt && existing.first.note == note
                if (same) return existing.first to false
                throw ProblemException(ProblemType.ID_ALREADY_USED, "Este identificador já foi usado por outro registro.")
            }
        }

        val actor = scope.current()
        val device = devices.resolve(actor.profile)
        val id = clientId ?: Uuid7.generate()
        jdbc.sql(
            "INSERT INTO coat_history (id, created_by, updated_by, source_device, animal_id, coat_color_id, coat_pattern, hair_type, markings_description, changed_at, note) " +
                "VALUES (:id, :by, :by, :d, :a, :c, :p, :h, :m, :ch, :n)",
        ).param("id", id).param("by", actor.id).param("d", device.name).param("a", animalId).param("c", colorId).param("p", pattern).param("h", hair)
            .param("m", markings).param("ch", changedAt).param("n", note).update()

        val row = lww.load("animal", animalId, AnimalSpecs.all, forUpdate = true) ?: throw Problems.notFound("Animal não encontrado.")
        val changes = mapOf("coatColorId" to colorId, "coatPattern" to pattern, "hairType" to hair, "markingsDescription" to markings)
        val outcome = lww.applyPatch("animal", row, AnimalSpecs.all, changes, row.version, actor.id, device)
        audit.record(
            AuditAction.UPDATE, "animal", animalId, addressId = access.addressId,
            changes = AuditWriter.diff(outcome.before, outcome.applied), metadata = mapOf("coatHistoryId" to id),
        )
        return coatHistory(id)!!.first to true
    }

    private fun coatHistory(id: UUID): Pair<CoatHistoryDto, UUID>? = coatHistoriesWithAnimal(listOf(id)).firstOrNull()

    /** `CoatHistoryDto` por id (linha do tempo H1), com autores em lote; o chamador já validou o acesso ao animal. */
    fun coatHistories(ids: Collection<UUID>): List<CoatHistoryDto> = coatHistoriesWithAnimal(ids).map { it.first }

    private fun coatHistoriesWithAnimal(ids: Collection<UUID>): List<Pair<CoatHistoryDto, UUID>> {
        if (ids.isEmpty()) return emptyList()
        class Raw(val id: UUID, val animalId: UUID, val colorId: UUID?, val colorCode: String?, val colorName: String?, val pattern: String?, val hair: String?,
                  val markings: String?, val changedAt: java.time.LocalDate, val note: String?, val by: UUID?, val createdAt: java.time.Instant, val device: String)
        val raws = jdbc.sql(
            """
            SELECT h.id, h.animal_id, h.coat_color_id, cc.code AS cc_code, cc.name AS cc_name, h.coat_pattern, h.hair_type, h.markings_description,
                   h.changed_at, h.note, h.created_by, h.created_at, h.source_device
            FROM coat_history h LEFT JOIN coat_color cc ON cc.id = h.coat_color_id WHERE h.id IN (:ids) AND h.deleted_at IS NULL
            """.trimIndent(),
        ).param("ids", ids.toSet()).query { rs, _ ->
            Raw(rs.uuid("id"), rs.uuid("animal_id"), rs.uuidOrNull("coat_color_id"), rs.getString("cc_code"), rs.getString("cc_name"), rs.getString("coat_pattern"),
                rs.getString("hair_type"), rs.getString("markings_description"), rs.localDateOrNull("changed_at")!!, rs.getString("note"), rs.uuidOrNull("created_by"),
                rs.instant("created_at"), rs.getString("source_device"))
        }.list()
        val people = authors.byIds(raws.mapNotNull { it.by }, scope.isObserver())
        return raws.map { r ->
            CoatHistoryDto(
                r.id, r.colorId?.let { CodeLabel(r.colorCode!!, r.colorName!!) }, r.pattern, r.hair, r.markings, r.changedAt, r.note,
                Authorship(r.by?.let { people[it] } ?: AuthorRef(null, null, null), r.changedAt.atStartOfDay(ZoneId.of(props.timezone)).toInstant(), r.createdAt, r.createdAt,
                    SourceDevice.valueOf(r.device), false),
            ) to r.animalId
        }
    }

    private companion object {
        val COAT_KEYS = setOf("id", "coatColorId", "coatPattern", "hairType", "markingsDescription", "changedAt", "note")
    }
}
