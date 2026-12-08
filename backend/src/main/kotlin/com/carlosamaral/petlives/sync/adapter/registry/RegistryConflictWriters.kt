package com.carlosamaral.petlives.sync.adapter.registry

import com.carlosamaral.petlives.registry.application.AnimalService
import com.carlosamaral.petlives.registry.application.AnimalSpecs
import com.carlosamaral.petlives.registry.application.TutorService
import com.carlosamaral.petlives.registry.application.TutorSpecs
import com.carlosamaral.petlives.shared.domain.ProblemException
import com.carlosamaral.petlives.shared.domain.ProblemType
import com.carlosamaral.petlives.shared.domain.Problems
import com.carlosamaral.petlives.shared.persistence.CadastroRow
import com.carlosamaral.petlives.shared.persistence.FieldSpec
import com.carlosamaral.petlives.shared.persistence.LwwPatcher
import com.carlosamaral.petlives.shared.security.ScopeService
import com.carlosamaral.petlives.shared.web.SourceDeviceResolver
import com.carlosamaral.petlives.sync.application.ConflictEntityWriter
import java.util.UUID
import org.springframework.jdbc.core.simple.JdbcClient
import org.springframework.stereotype.Component
import tools.jackson.databind.JsonNode
import tools.jackson.databind.ObjectMapper
import tools.jackson.databind.node.ObjectNode

/** Base da resolução de conflitos de cadastros do registry: a escrita passa pelo PATCH do serviço (mesma validação do portal). */
abstract class RegistryConflictWriter(
    override val entity: String,
    private val table: String,
    private val specs: List<FieldSpec>,
    protected val lww: LwwPatcher,
    protected val scope: ScopeService,
    protected val jdbc: JdbcClient,
    protected val devices: SourceDeviceResolver,
    private val mapper: ObjectMapper,
) : ConflictEntityWriter {

    protected abstract fun patch(id: UUID, body: ObjectNode)
    protected abstract fun assertRestorable(row: CadastroRow)

    override fun load(id: UUID): CadastroRow? = lww.load(table, id, specs, includeDeleted = true)

    override fun applyFields(id: UUID, fields: Map<String, JsonNode>) {
        val row = load(id) ?: throw Problems.notFound("Registro não encontrado.")
        val body = mapper.createObjectNode()
        body.put("baseVersion", row.version)
        fields.forEach { (name, value) -> body.set(name, value) }
        patch(id, body)
    }

    override fun restore(id: UUID) {
        val row = load(id) ?: throw Problems.notFound("Registro não encontrado.")
        assertRestorable(row)
        val actor = scope.current()
        jdbc.sql("UPDATE $table SET deleted_at = NULL, updated_by = :by, source_device = :d WHERE id = :id AND deleted_at IS NOT NULL")
            .param("by", actor.id).param("d", devices.resolve(actor.profile).name).param("id", id).update()
    }
}

@Component
class AnimalConflictWriter(
    private val animals: AnimalService, lww: LwwPatcher, scope: ScopeService, jdbc: JdbcClient, devices: SourceDeviceResolver, mapper: ObjectMapper,
) : RegistryConflictWriter("animal", "animal", AnimalSpecs.all, lww, scope, jdbc, devices, mapper) {
    override fun patch(id: UUID, body: ObjectNode) { animals.patch(id, body) }
    override fun assertRestorable(row: CadastroRow) { scope.requireAddress(row.values["addressId"] as UUID) }
    override fun label(id: UUID): String? = jdbc.sql("SELECT name FROM animal WHERE id = :id").param("id", id).query(String::class.java).optional().orElse(null)
}

@Component
class TutorConflictWriter(
    private val tutors: TutorService, lww: LwwPatcher, scope: ScopeService, jdbc: JdbcClient, devices: SourceDeviceResolver, mapper: ObjectMapper,
) : RegistryConflictWriter("tutor", "tutor", TutorSpecs.fields, lww, scope, jdbc, devices, mapper) {
    override fun patch(id: UUID, body: ObjectNode) { tutors.patch(id, body) }
    override fun assertRestorable(row: CadastroRow) {
        scope.requireCompany(row.values["companyId"] as UUID)
        val anonymized = jdbc.sql("SELECT anonymized_at IS NOT NULL FROM tutor WHERE id = :id").param("id", row.id).query(Boolean::class.java).single()
        if (anonymized) throw ProblemException(ProblemType.TUTOR_ANONYMIZED, "Tutor anonimizado não pode ser restaurado.")
    }
    override fun label(id: UUID): String? =
        jdbc.sql("SELECT name FROM tutor WHERE id = :id AND anonymized_at IS NULL").param("id", id).query(String::class.java).optional().orElse(null)
}
