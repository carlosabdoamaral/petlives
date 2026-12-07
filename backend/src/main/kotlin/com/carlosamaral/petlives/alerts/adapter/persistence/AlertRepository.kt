package com.carlosamaral.petlives.alerts.adapter.persistence

import com.carlosamaral.petlives.alerts.application.AlertAckDto
import com.carlosamaral.petlives.alerts.application.AlertAnimalRef
import com.carlosamaral.petlives.alerts.application.AlertDismissedDto
import com.carlosamaral.petlives.alerts.application.AlertDto
import com.carlosamaral.petlives.alerts.application.AlertResolvedDto
import com.carlosamaral.petlives.alerts.domain.RuleDef
import com.carlosamaral.petlives.alerts.domain.Severity
import com.carlosamaral.petlives.shared.audit.AuthorRefs
import com.carlosamaral.petlives.shared.domain.AddressRef
import com.carlosamaral.petlives.shared.domain.AuthorRef
import com.carlosamaral.petlives.shared.domain.CodeLabel
import com.carlosamaral.petlives.shared.persistence.instant
import com.carlosamaral.petlives.shared.persistence.instantOrNull
import com.carlosamaral.petlives.shared.persistence.sql
import com.carlosamaral.petlives.shared.persistence.uuid
import com.carlosamaral.petlives.shared.persistence.uuidOrNull
import java.math.BigDecimal
import java.time.Instant
import java.util.UUID
import org.springframework.jdbc.core.simple.JdbcClient
import org.springframework.stereotype.Component
import tools.jackson.databind.JsonNode
import tools.jackson.databind.ObjectMapper

/** Alerta a gravar (já avaliado). `source_device` é sempre `SYSTEM`: o servidor é a fonte de verdade (ADR-014). */
data class NewAlert(
    val rule: RuleDef,
    val severity: Severity,
    val downgraded: Boolean,
    val animalId: UUID?,
    val addressId: UUID,
    val encounterId: UUID? = null,
    val environmentAssessmentId: UUID? = null,
    val measurementId: UUID? = null,
    val vaccinationId: UUID? = null,
    val reproductiveEventId: UUID? = null,
    val feedingPlanItemId: UUID? = null,
    val measurementType: String? = null,
    val observedValue: BigDecimal? = null,
    val unit: String? = null,
    val context: Map<String, Any?> = emptyMap(),
    val summary: String,
    val dedupKey: String,
    val triggeredAt: Instant,
)

/** Leitura de regras, gravação deduplicada, resoluções do sistema e montagem de `AlertDto`. */
@Component
class AlertRepository(private val jdbc: JdbcClient, private val mapper: ObjectMapper, private val authors: AuthorRefs) {

    fun activeRules(): List<RuleDef> =
        jdbc.sql(
            "SELECT id, code, rule_version, type, severity, species_id, quantity, CAST(params AS text) AS params, description, validated " +
                "FROM alert_rule WHERE active AND retired_at IS NULL ORDER BY code",
        ).query { rs, _ ->
            RuleDef(
                rs.uuid("id"), rs.getString("code"), rs.getInt("rule_version"), rs.getString("type"), Severity.valueOf(rs.getString("severity")),
                rs.uuidOrNull("species_id"), rs.getString("quantity"), mapper.readTree(rs.getString("params")), rs.getString("description"), rs.getBoolean("validated"),
            )
        }.list()

    /** Grava o alerta se não há ativo com a mesma `dedup_key` (índice único parcial). Devolve o id, ou `null` se já existia. */
    fun insertIfAbsent(a: NewAlert): UUID? {
        val id = com.carlosamaral.petlives.shared.domain.Uuid7.generate()
        return jdbc.sql(
            """
            INSERT INTO alert (id, source_device, rule_id, rule_code, rule_version, type, severity, downgraded, state, animal_id, address_id, encounter_id,
                               environment_assessment_id, measurement_id, vaccination_id, reproductive_event_id, feeding_plan_item_id,
                               measurement_type, observed_value, unit, context, summary, dedup_key, triggered_at)
            VALUES (:id, 'SYSTEM', :ruleId, :ruleCode, :ruleVersion, :type, :severity, :downgraded, 'OPEN', :animalId, :addressId, :encounterId,
                    :eaId, :measurementId, :vaccinationId, :reproId, :feedingId,
                    :mType, :observed, :unit, CAST(:context AS jsonb), :summary, :dedup, :triggeredAt)
            ON CONFLICT (dedup_key) WHERE state IN ('OPEN', 'ACKNOWLEDGED') DO NOTHING
            RETURNING id
            """.trimIndent(),
        )
            .param("id", id).param("ruleId", a.rule.id).param("ruleCode", a.rule.code).param("ruleVersion", a.rule.version).param("type", a.rule.type)
            .param("severity", a.severity.name).param("downgraded", a.downgraded).param("animalId", a.animalId).param("addressId", a.addressId)
            .param("encounterId", a.encounterId).param("eaId", a.environmentAssessmentId).param("measurementId", a.measurementId)
            .param("vaccinationId", a.vaccinationId).param("reproId", a.reproductiveEventId).param("feedingId", a.feedingPlanItemId)
            .param("mType", a.measurementType).param("observed", a.observedValue).param("unit", a.unit)
            .param("context", mapper.writeValueAsString(a.context)).param("summary", a.summary.take(300)).param("dedup", a.dedupKey)
            .param("triggeredAt", a.triggeredAt.sql())
            .query(UUID::class.java).optional().orElse(null)
    }

    /**
     * Já existe alerta de agenda desta chave que o servidor não deve recriar: descartado pelo veterinário ou resolvido por
     * pessoa (resolvido pelo sistema, `resolved_by` nulo, pode reabrir quando o prazo volta a pendente).
     */
    fun scheduleClosedByPerson(dedupKey: String): Boolean =
        jdbc.sql(
            "SELECT EXISTS (SELECT 1 FROM alert WHERE dedup_key = :k AND (state = 'DISMISSED' OR (state = 'RESOLVED' AND resolved_by IS NOT NULL)))",
        ).param("k", dedupKey).query(Boolean::class.java).single()

    private fun resolveBySystem(where: String, params: Map<String, Any?>, note: String): List<UUID> =
        jdbc.sql(
            "UPDATE alert SET state = 'RESOLVED', resolved_at = now(), resolved_by = NULL, resolution_note = :note, updated_by = NULL " +
                "WHERE state IN ('OPEN', 'ACKNOWLEDGED') AND $where RETURNING id",
        ).param("note", note).params(params).query { rs, _ -> rs.uuid("id") }.list()

    /** Alertas `RANGE` e `TREND` ativos da aferição, ou seja, os derivados da versão que foi corrigida (REV-05); ids resolvidos. */
    fun resolveOfMeasurement(measurementId: UUID, note: String): List<UUID> =
        resolveBySystem("type IN ('RANGE', 'TREND') AND measurement_id = :m", mapOf("m" to measurementId), note)

    /**
     * Alertas compostos ativos do atendimento (sem `measurement_id`) que usaram alguma das grandezas dadas (`context.quantities`),
     * ou seja, os derivados da versão corrigida (REV-05); ids resolvidos.
     */
    fun resolveCompositesOfEncounter(encounterId: UUID, quantities: Collection<String>, note: String): List<UUID> =
        if (quantities.isEmpty()) emptyList()
        else resolveBySystem(
            "type = 'RANGE' AND measurement_id IS NULL AND encounter_id = :e AND jsonb_exists_any(context -> 'quantities', string_to_array(:qs, ','))",
            mapOf("e" to encounterId, "qs" to quantities.joinToString(",")), note,
        )

    /** Alertas ativos do atendimento das regras dadas, substituídos por um alerta de estágio seguinte (REV-11); ids resolvidos. */
    fun resolveSupersededInEncounter(encounterId: UUID, ruleCodes: Collection<String>, note: String): List<UUID> =
        if (ruleCodes.isEmpty()) emptyList()
        else resolveBySystem("encounter_id = :e AND rule_code IN (:codes)", mapOf("e" to encounterId, "codes" to ruleCodes.toSet()), note)

    /** Existe alerta ativo, no atendimento, de alguma das regras dadas? */
    fun activeInEncounter(encounterId: UUID, ruleCodes: Collection<String>): Boolean =
        ruleCodes.isNotEmpty() && jdbc.sql("SELECT EXISTS (SELECT 1 FROM alert WHERE encounter_id = :e AND rule_code IN (:codes) AND state IN ('OPEN', 'ACKNOWLEDGED'))")
            .param("e", encounterId).param("codes", ruleCodes.toSet()).query(Boolean::class.java).single()

    /** A chave só teve alertas resolvidos pelo sistema por substituição (e ao menos um)? Só então o alerta pode ser restaurado. */
    fun wasOnlySuperseded(dedupKey: String, supersededNotePrefix: String): Boolean =
        jdbc.sql(
            "SELECT EXISTS (SELECT 1 FROM alert WHERE dedup_key = :k) AND NOT EXISTS (SELECT 1 FROM alert WHERE dedup_key = :k AND " +
                "NOT (state = 'RESOLVED' AND resolved_by IS NULL AND resolution_note LIKE :p))",
        ).param("k", dedupKey).param("p", "$supersededNotePrefix%").query(Boolean::class.java).single()

    fun resolveOfEnvironmentAssessment(assessmentId: UUID, note: String): List<UUID> =
        resolveBySystem("environment_assessment_id = :e", mapOf("e" to assessmentId), note)

    /** Alertas de agenda ativos do sujeito (qualquer regra e ocorrência) ou só da chave exata. */
    fun resolveScheduleBySubject(subjectId: UUID, note: String): List<UUID> =
        resolveBySystem("type = 'SCHEDULE' AND dedup_key LIKE :p", mapOf("p" to "S:%:$subjectId%"), note)

    fun resolveByDedupKey(key: String, note: String): List<UUID> = resolveBySystem("dedup_key = :k", mapOf("k" to key), note)
    /** Rótulo do item do checklist ambiental pelo código (`environment_checklist_item.label`). */
    fun checklistLabels(codes: Collection<String>): Map<String, String> =
        if (codes.isEmpty()) emptyMap()
        else jdbc.sql("SELECT code, label FROM environment_checklist_item WHERE code IN (:codes)").param("codes", codes.toSet())
            .query { rs, _ -> rs.getString("code") to rs.getString("label") }.list().toMap()

    // ------------------------------------------------------------------ leitura de DTO

    private class Raw(
        val id: UUID, val ruleCode: String, val ruleVersion: Int, val ruleDescription: String, val ruleValidated: Boolean, val type: String,
        val severity: String, val state: String, val animal: AlertAnimalRef?, val address: AddressRef, val eaId: UUID?, val encounterId: UUID?,
        val downgraded: Boolean, val summary: String, val measurementId: UUID?, val measurementType: String?, val observed: BigDecimal?,
        val unit: String?, val context: JsonNode, val triggeredAt: Instant, val ackAt: Instant?, val ackBy: UUID?, val resolvedAt: Instant?,
        val resolvedBy: UUID?, val resolutionNote: String?, val dismissedAt: Instant?, val dismissedBy: UUID?, val reason: CodeLabel?,
        val dismissNote: String?, val version: Long,
    )

    companion object {
        const val SELECT = """
            al.id, al.rule_code, al.rule_version, r.description AS rule_description, r.validated AS rule_validated, al.type, al.severity, al.state,
            al.animal_id, an.name AS animal_name, sp.code AS sp_code, sp.name AS sp_name, ad.id AS address_id, ad.name AS address_name, ad.company_id,
            al.environment_assessment_id, al.encounter_id, al.downgraded, al.summary, al.measurement_id, al.measurement_type, al.observed_value, al.unit,
            CAST(al.context AS text) AS context, al.triggered_at, al.acknowledged_at, al.acknowledged_by, al.resolved_at, al.resolved_by, al.resolution_note,
            al.dismissed_at, al.dismissed_by, dr.code AS dr_code, dr.label AS dr_label, al.dismiss_note, al.version"""

        /** `an` = animal, `ad` = endereço atual do animal (ou o do alerta quando ele não tem animal). */
        const val FROM = """
            FROM alert al JOIN alert_rule r ON r.id = al.rule_id
            LEFT JOIN animal an ON an.id = al.animal_id LEFT JOIN species sp ON sp.id = an.species_id
            JOIN address ad ON ad.id = COALESCE(an.address_id, al.address_id)
            LEFT JOIN dismiss_reason dr ON dr.id = al.dismiss_reason_id"""
    }

    private fun raw(rs: java.sql.ResultSet) = Raw(
        rs.uuid("id"), rs.getString("rule_code"), rs.getInt("rule_version"), rs.getString("rule_description"), rs.getBoolean("rule_validated"),
        rs.getString("type"), rs.getString("severity"), rs.getString("state"),
        rs.uuidOrNull("animal_id")?.let { AlertAnimalRef(it, rs.getString("animal_name"), rs.getString("sp_code"), rs.getString("sp_name")) },
        AddressRef(rs.uuid("address_id"), rs.getString("address_name"), rs.uuid("company_id")),
        rs.uuidOrNull("environment_assessment_id"), rs.uuidOrNull("encounter_id"), rs.getBoolean("downgraded"), rs.getString("summary"),
        rs.uuidOrNull("measurement_id"), rs.getString("measurement_type"), rs.getBigDecimal("observed_value"), rs.getString("unit"),
        mapper.readTree(rs.getString("context")), rs.instant("triggered_at"), rs.instantOrNull("acknowledged_at"), rs.uuidOrNull("acknowledged_by"),
        rs.instantOrNull("resolved_at"), rs.uuidOrNull("resolved_by"), rs.getString("resolution_note"), rs.instantOrNull("dismissed_at"),
        rs.uuidOrNull("dismissed_by"), rs.getString("dr_code")?.let { CodeLabel(it, rs.getString("dr_label")) }, rs.getString("dismiss_note"), rs.getLong("version"),
    )

    /** Mapeia linhas lidas com [SELECT]/[FROM] para DTOs, resolvendo autores uma vez (observador não vê nome de tutor). */
    fun toDtos(rawRows: List<Any>, redactTutors: Boolean): List<AlertDto> {
        @Suppress("UNCHECKED_CAST") val rows = rawRows as List<Raw>
        val userIds = rows.flatMap { listOfNotNull(it.ackBy, it.resolvedBy, it.dismissedBy) }
        val people = authors.byIds(userIds, redactTutors)
        fun author(id: UUID?): AuthorRef? = id?.let { people[it] ?: AuthorRef(it, null, null) }
        return rows.map { r ->
            AlertDto(
                r.id, r.ruleCode, r.ruleVersion, r.ruleDescription, r.ruleValidated, r.type, r.severity, r.state, r.animal, r.address, r.eaId, r.encounterId,
                r.downgraded, r.summary, r.measurementId, r.measurementType, r.observed, r.unit, r.context, r.triggeredAt,
                r.ackAt?.let { AlertAckDto(author(r.ackBy)!!, it) },
                r.resolvedAt?.let { AlertResolvedDto(author(r.resolvedBy), it, r.resolutionNote) },
                r.dismissedAt?.let { AlertDismissedDto(author(r.dismissedBy)!!, it, r.reason!!, r.dismissNote) },
                r.version,
            )
        }
    }

    fun rowMapper(): org.springframework.jdbc.core.RowMapper<Any> = org.springframework.jdbc.core.RowMapper { rs, _ -> raw(rs) }

    /** DTOs pelos ids, na ordem dada (sem filtro de escopo: o chamador decide). */
    fun dtosByIds(ids: List<UUID>, redactTutors: Boolean): List<AlertDto> {
        if (ids.isEmpty()) return emptyList()
        val rows = jdbc.sql("SELECT $SELECT $FROM WHERE al.id IN (:ids)").param("ids", ids.toSet()).query { rs, _ -> raw(rs) as Any }.list()
        val byId = toDtos(rows, redactTutors).associateBy { it.id }
        return ids.mapNotNull { byId[it] }
    }

    /** Alertas ativos ligados a um registro (coluna fixa: encounter_id, measurement_id, environment_assessment_id). */
    fun activeFor(column: String, recordId: UUID, redactTutors: Boolean): List<AlertDto> {
        require(column in setOf("encounter_id", "measurement_id", "environment_assessment_id"))
        val rows = jdbc.sql(
            "SELECT $SELECT $FROM WHERE al.$column = :id AND al.state IN ('OPEN', 'ACKNOWLEDGED') " +
                "ORDER BY CASE al.severity WHEN 'CRITICAL' THEN 3 WHEN 'WARNING' THEN 2 ELSE 1 END DESC, al.triggered_at DESC, al.id",
        ).param("id", recordId).query { rs, _ -> raw(rs) as Any }.list()
        return toDtos(rows, redactTutors)
    }
}
