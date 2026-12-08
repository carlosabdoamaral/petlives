package com.carlosamaral.petlives.clinical.adapter.persistence

import com.carlosamaral.petlives.shared.persistence.instant
import com.carlosamaral.petlives.shared.persistence.instantOrNull
import com.carlosamaral.petlives.shared.persistence.sql
import com.carlosamaral.petlives.shared.persistence.uuid
import com.carlosamaral.petlives.shared.persistence.uuidOrNull
import com.carlosamaral.petlives.shared.security.ScopeService
import java.math.BigDecimal
import com.carlosamaral.petlives.shared.clinicalcommon.ClinicalMeta
import java.time.Instant
import java.util.UUID
import org.springframework.jdbc.core.simple.JdbcClient
import org.springframework.stereotype.Component
import tools.jackson.databind.JsonNode
import tools.jackson.databind.ObjectMapper

/** Campos comuns de autoria/versão de uma linha clínica. */
data class RowMeta(
    val eventAt: Instant, val recordedAt: Instant, val recordedOffline: Boolean, val createdAt: Instant, val createdBy: UUID?, val sourceDevice: String,
    val previousVersionId: UUID?, val correctionReason: String?, val divergent: Boolean, val rejectedByConflictId: UUID?, val version: Long,
) {
    /** Os campos de autoria comuns a todo registro clínico (para o `AuthorshipFactory` compartilhado). */
    fun common() = ClinicalMeta(createdBy, eventAt, recordedAt, createdAt, sourceDevice, recordedOffline)
}

data class EncounterRow(
    val id: UUID, val animalId: UUID, val addressId: UUID, val vetId: UUID, val reason: String?, val notes: String?, val status: String,
    val startedAt: Instant, val finishedAt: Instant?, val recordedAt: Instant, val recordedOffline: Boolean, val createdAt: Instant,
    val createdBy: UUID?, val sourceDevice: String, val version: Long, val serverSeq: Long,
    /** Endereço atual do animal (escopo de leitura). */
    val animalAddressId: UUID,
)

data class MeasurementRow(
    val id: UUID, val encounterId: UUID, val animalId: UUID, val addressId: UUID, val type: String, val numericValue: BigDecimal?, val unit: String,
    val method: String?, val context: String, val details: JsonNode, val note: String?, val referenceStatus: String, val ageGroup: String,
    val referenceRangeId: UUID?, val bodyMeasurementTypeId: UUID?, val meta: RowMeta,
)

data class AnamnesisRow(
    val id: UUID, val encounterId: UUID, val animalId: UUID, val addressId: UUID, val templateId: UUID, val templateVersion: Int,
    val answers: JsonNode, val freeText: String?, val meta: RowMeta,
)

/** Acesso às tabelas `encounter`, `measurement` e `anamnesis`. Escopo é aplicado por quem chama (via [ScopeService]). */
@Component
class ClinicalRepository(private val jdbc: JdbcClient, private val mapper: ObjectMapper, private val scope: ScopeService) {

    // ------------------------------------------------------------------ atendimento

    val encounterSelect =
        "e.id, e.animal_id, e.address_id, e.vet_id, e.reason, e.notes, e.status, e.started_at, e.finished_at, e.recorded_at, e.recorded_offline, " +
            "e.created_at, e.created_by, e.source_device, e.version, e.server_seq, a.address_id AS animal_address_id"

    fun mapEncounter(rs: java.sql.ResultSet) = EncounterRow(
        rs.uuid("id"), rs.uuid("animal_id"), rs.uuid("address_id"), rs.uuid("vet_id"), rs.getString("reason"), rs.getString("notes"), rs.getString("status"),
        rs.instant("started_at"), rs.instantOrNull("finished_at"), rs.instant("recorded_at"), rs.getBoolean("recorded_offline"), rs.instant("created_at"),
        rs.uuidOrNull("created_by"), rs.getString("source_device"), rs.getLong("version"), rs.getLong("server_seq"), rs.uuid("animal_address_id"),
    )

    /** Atendimento visível no escopo (S-TUTOR pelo animal atual) ou `null`. */
    fun scopedEncounter(id: UUID, forUpdate: Boolean = false): EncounterRow? {
        val f = scope.animalFilter("a")
        return jdbc.sql(
            "SELECT $encounterSelect FROM encounter e JOIN animal a ON a.id = e.animal_id " +
                "WHERE e.id = :id AND a.deleted_at IS NULL AND ${f.sql}${if (forUpdate) " FOR UPDATE OF e" else ""}",
        ).param("id", id).params(f.params).query { rs, _ -> mapEncounter(rs) }.optional().orElse(null)
    }

    /** Sem escopo (idempotência do mesmo id: confere antes de revelar). */
    fun encounterById(id: UUID): EncounterRow? =
        jdbc.sql("SELECT $encounterSelect FROM encounter e JOIN animal a ON a.id = e.animal_id WHERE e.id = :id")
            .param("id", id).query { rs, _ -> mapEncounter(rs) }.optional().orElse(null)

    fun encountersByIds(ids: Collection<UUID>): List<EncounterRow> =
        if (ids.isEmpty()) emptyList()
        else jdbc.sql("SELECT $encounterSelect FROM encounter e JOIN animal a ON a.id = e.animal_id WHERE e.id IN (:ids)").param("ids", ids.toSet())
            .query { rs, _ -> mapEncounter(rs) }.list()

    fun openEncounterId(animalId: UUID, vetId: UUID): UUID? =
        jdbc.sql("SELECT id FROM encounter WHERE animal_id = :a AND vet_id = :v AND status = 'OPEN'")
            .param("a", animalId).param("v", vetId).query { rs, _ -> rs.uuid("id") }.optional().orElse(null)

    fun insertEncounter(
        id: UUID, animalId: UUID, addressId: UUID, vetId: UUID, reason: String?, startedAt: Instant, recordedAt: Instant, offline: Boolean, device: String,
    ) {
        jdbc.sql(
            "INSERT INTO encounter (id, created_by, updated_by, source_device, animal_id, address_id, vet_id, reason, status, started_at, recorded_at, recorded_offline) " +
                "VALUES (:id, :u, :u, :d, :animal, :address, :vet, :reason, 'OPEN', :started, :recorded, :offline)",
        ).param("id", id).param("u", vetId).param("d", device).param("animal", animalId).param("address", addressId).param("vet", vetId)
            .param("reason", reason).param("started", startedAt.sql()).param("recorded", recordedAt.sql()).param("offline", offline).update()
    }

    fun finishEncounter(id: UUID, finishedAt: Instant, notes: String?, userId: UUID, device: String) {
        jdbc.sql("UPDATE encounter SET status = 'FINISHED', finished_at = :f, notes = :n, updated_by = :u, source_device = :d WHERE id = :id AND status = 'OPEN'")
            .param("f", finishedAt.sql()).param("n", notes).param("u", userId).param("d", device).param("id", id).update()
    }

    // ------------------------------------------------------------------ versões

    private val metaSelect =
        "event_at, recorded_at, recorded_offline, created_at, created_by, source_device, previous_version_id, correction_reason, divergent_correction, rejected_by_conflict_id, version"

    private fun meta(rs: java.sql.ResultSet) = RowMeta(
        rs.instant("event_at"), rs.instant("recorded_at"), rs.getBoolean("recorded_offline"), rs.instant("created_at"), rs.uuidOrNull("created_by"),
        rs.getString("source_device"), rs.uuidOrNull("previous_version_id"), rs.getString("correction_reason"), rs.getBoolean("divergent_correction"),
        rs.uuidOrNull("rejected_by_conflict_id"), rs.getLong("version"),
    )

    private fun requireTable(table: String) = require(table == "measurement" || table == "anamnesis") { "tabela clínica inválida" }

    /** Ids das correções diretas de uma versão (inclui as preteridas). */
    fun childrenOf(table: String, id: UUID): List<UUID> {
        requireTable(table)
        return jdbc.sql("SELECT id FROM $table WHERE previous_version_id = :id ORDER BY created_at, id").param("id", id).query { rs, _ -> rs.uuid("id") }.list()
    }

    fun markDivergent(table: String, ids: Collection<UUID>) {
        requireTable(table)
        if (ids.isEmpty()) return
        jdbc.sql("UPDATE $table SET divergent_correction = true WHERE id IN (:ids) AND NOT divergent_correction").param("ids", ids.toSet()).update()
    }

    fun creatorOf(table: String, id: UUID): UUID? {
        requireTable(table)
        return jdbc.sql("SELECT created_by FROM $table WHERE id = :id").param("id", id).query { rs, _ -> rs.uuidOrNull("created_by") }.optional().orElse(null)
    }

    // ------------------------------------------------------------------ aferição

    private val measurementSelect =
        "id, encounter_id, animal_id, address_id, type, numeric_value, unit, method, context, CAST(details AS text) AS details, note, reference_status, age_group, " +
            "reference_range_id, body_measurement_type_id, $metaSelect"

    private fun mapMeasurement(rs: java.sql.ResultSet) = MeasurementRow(
        rs.uuid("id"), rs.uuid("encounter_id"), rs.uuid("animal_id"), rs.uuid("address_id"), rs.getString("type"), rs.getBigDecimal("numeric_value"), rs.getString("unit"),
        rs.getString("method"), rs.getString("context"), mapper.readTree(rs.getString("details")), rs.getString("note"), rs.getString("reference_status"), rs.getString("age_group"),
        rs.uuidOrNull("reference_range_id"), rs.uuidOrNull("body_measurement_type_id"), meta(rs),
    )

    fun measurement(id: UUID): MeasurementRow? =
        jdbc.sql("SELECT $measurementSelect FROM measurement WHERE id = :id").param("id", id).query { rs, _ -> mapMeasurement(rs) }.optional().orElse(null)

    /** Todas as versões de todas as aferições do atendimento, da mais antiga para a mais nova. */
    fun measurementsOfEncounter(encounterId: UUID): List<MeasurementRow> =
        jdbc.sql("SELECT $measurementSelect FROM measurement WHERE encounter_id = :e ORDER BY event_at, created_at, id").param("e", encounterId)
            .query { rs, _ -> mapMeasurement(rs) }.list()

    /** Todas as versões das aferições de vários atendimentos (linha do tempo), da mais antiga para a mais nova. */
    fun measurementsOfEncounters(encounterIds: Collection<UUID>): List<MeasurementRow> =
        if (encounterIds.isEmpty()) emptyList()
        else jdbc.sql("SELECT $measurementSelect FROM measurement WHERE encounter_id IN (:e) ORDER BY event_at, created_at, id").param("e", encounterIds.toSet())
            .query { rs, _ -> mapMeasurement(rs) }.list()

    fun measurementsByIds(ids: Collection<UUID>): List<MeasurementRow> =
        if (ids.isEmpty()) emptyList()
        else jdbc.sql("SELECT $measurementSelect FROM measurement WHERE id IN (:ids)").param("ids", ids.toSet()).query { rs, _ -> mapMeasurement(rs) }.list()

    /** Ids que são `previous_version_id` de alguma linha (têm correção). */
    fun correctedIds(table: String, ids: Collection<UUID>): Set<UUID> {
        requireTable(table)
        if (ids.isEmpty()) return emptySet()
        return jdbc.sql("SELECT DISTINCT previous_version_id FROM $table WHERE previous_version_id IN (:ids)").param("ids", ids.toSet())
            .query { rs, _ -> rs.uuid("previous_version_id") }.list().toSet()
    }

    fun insertMeasurement(m: MeasurementRow, userId: UUID, device: String) {
        jdbc.sql(
            """
            INSERT INTO measurement (id, created_by, updated_by, source_device, event_at, recorded_at, recorded_offline, previous_version_id, correction_reason,
                                     divergent_correction, encounter_id, animal_id, address_id, type, numeric_value, unit, method, context, details, note,
                                     reference_status, age_group, reference_range_id, body_measurement_type_id)
            VALUES (:id, :u, :u, :d, :eventAt, :recordedAt, :offline, :prev, :reason, :divergent, :encounter, :animal, :address, :type, :value, :unit, :method,
                    :context, CAST(:details AS jsonb), :note, :status, :age, :range, :bodyType)
            """.trimIndent(),
        ).param("id", m.id).param("u", userId).param("d", device).param("eventAt", m.meta.eventAt.sql()).param("recordedAt", m.meta.recordedAt.sql())
            .param("offline", m.meta.recordedOffline).param("prev", m.meta.previousVersionId).param("reason", m.meta.correctionReason)
            .param("divergent", m.meta.divergent).param("encounter", m.encounterId).param("animal", m.animalId).param("address", m.addressId)
            .param("type", m.type).param("value", m.numericValue).param("unit", m.unit).param("method", m.method).param("context", m.context)
            .param("details", mapper.writeValueAsString(m.details)).param("note", m.note).param("status", m.referenceStatus).param("age", m.ageGroup)
            .param("range", m.referenceRangeId).param("bodyType", m.bodyMeasurementTypeId).update()
    }

    // ------------------------------------------------------------------ anamnese

    private val anamnesisSelect =
        "id, encounter_id, animal_id, address_id, template_id, template_version, CAST(answers AS text) AS answers, free_text, $metaSelect"

    private fun mapAnamnesis(rs: java.sql.ResultSet) = AnamnesisRow(
        rs.uuid("id"), rs.uuid("encounter_id"), rs.uuid("animal_id"), rs.uuid("address_id"), rs.uuid("template_id"), rs.getInt("template_version"),
        mapper.readTree(rs.getString("answers")), rs.getString("free_text"), meta(rs),
    )

    fun anamnesis(id: UUID): AnamnesisRow? =
        jdbc.sql("SELECT $anamnesisSelect FROM anamnesis WHERE id = :id").param("id", id).query { rs, _ -> mapAnamnesis(rs) }.optional().orElse(null)

    fun anamnesesOfEncounter(encounterId: UUID): List<AnamnesisRow> =
        jdbc.sql("SELECT $anamnesisSelect FROM anamnesis WHERE encounter_id = :e ORDER BY event_at, created_at, id").param("e", encounterId)
            .query { rs, _ -> mapAnamnesis(rs) }.list()

    fun anamnesesOfEncounters(encounterIds: Collection<UUID>): List<AnamnesisRow> =
        if (encounterIds.isEmpty()) emptyList()
        else jdbc.sql("SELECT $anamnesisSelect FROM anamnesis WHERE encounter_id IN (:e) ORDER BY event_at, created_at, id").param("e", encounterIds.toSet())
            .query { rs, _ -> mapAnamnesis(rs) }.list()

    fun anamnesesByIds(ids: Collection<UUID>): List<AnamnesisRow> =
        if (ids.isEmpty()) emptyList()
        else jdbc.sql("SELECT $anamnesisSelect FROM anamnesis WHERE id IN (:ids)").param("ids", ids.toSet()).query { rs, _ -> mapAnamnesis(rs) }.list()

    fun insertAnamnesis(a: AnamnesisRow, userId: UUID, device: String) {
        jdbc.sql(
            """
            INSERT INTO anamnesis (id, created_by, updated_by, source_device, event_at, recorded_at, recorded_offline, previous_version_id, correction_reason,
                                   divergent_correction, encounter_id, animal_id, address_id, template_id, template_version, answers, free_text)
            VALUES (:id, :u, :u, :d, :eventAt, :recordedAt, :offline, :prev, :reason, :divergent, :encounter, :animal, :address, :template, :tv,
                    CAST(:answers AS jsonb), :free)
            """.trimIndent(),
        ).param("id", a.id).param("u", userId).param("d", device).param("eventAt", a.meta.eventAt.sql()).param("recordedAt", a.meta.recordedAt.sql())
            .param("offline", a.meta.recordedOffline).param("prev", a.meta.previousVersionId).param("reason", a.meta.correctionReason)
            .param("divergent", a.meta.divergent).param("encounter", a.encounterId).param("animal", a.animalId).param("address", a.addressId)
            .param("template", a.templateId).param("tv", a.templateVersion).param("answers", mapper.writeValueAsString(a.answers)).param("free", a.freeText).update()
    }

    /** O atendimento já tem anamnese vigente (não preterida e sem correção)? */
    fun hasVigenteAnamnesis(encounterId: UUID): Boolean =
        jdbc.sql(
            "SELECT EXISTS (SELECT 1 FROM anamnesis a WHERE a.encounter_id = :e AND a.rejected_by_conflict_id IS NULL AND NOT EXISTS (SELECT 1 FROM anamnesis c WHERE c.previous_version_id = a.id))",
        ).param("e", encounterId).query(Boolean::class.java).single()

    fun hasVigenteMeasurement(encounterId: UUID): Boolean =
        jdbc.sql(
            "SELECT EXISTS (SELECT 1 FROM measurement m WHERE m.encounter_id = :e AND m.rejected_by_conflict_id IS NULL AND NOT EXISTS (SELECT 1 FROM measurement c WHERE c.previous_version_id = m.id))",
        ).param("e", encounterId).query(Boolean::class.java).single()
}
