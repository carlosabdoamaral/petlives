package com.carlosamaral.petlives.alerts.application

import com.carlosamaral.petlives.alerts.adapter.persistence.AlertRepository
import com.carlosamaral.petlives.alerts.domain.AlertStates
import com.carlosamaral.petlives.shared.audit.AuditAction
import com.carlosamaral.petlives.shared.audit.AuditWriter
import com.carlosamaral.petlives.shared.config.PetlivesProperties
import com.carlosamaral.petlives.shared.domain.FieldErrors
import com.carlosamaral.petlives.shared.domain.Page
import com.carlosamaral.petlives.shared.domain.PageRequest
import com.carlosamaral.petlives.shared.domain.ProblemException
import com.carlosamaral.petlives.shared.domain.ProblemType
import com.carlosamaral.petlives.shared.domain.Problems
import com.carlosamaral.petlives.shared.persistence.KeysetPaginator
import com.carlosamaral.petlives.shared.persistence.SortSpec
import com.carlosamaral.petlives.shared.persistence.sql
import com.carlosamaral.petlives.shared.persistence.uuid
import com.carlosamaral.petlives.shared.security.ScopeService
import com.carlosamaral.petlives.shared.web.SourceDeviceResolver
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.UUID
import org.springframework.jdbc.core.simple.JdbcClient
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import tools.jackson.databind.JsonNode

data class AlertFilter(
    val tab: String, val severities: List<String>?, val addressId: UUID?, val speciesId: UUID?, val animalId: UUID?, val ruleCode: String?,
    val from: String?, val to: String?,
)

/** L2–L6: central de alertas. Escopo S-ADDR pelo endereço atual do animal (alertas de ambiente: endereço do alerta). */
@Service
class AlertService(
    private val jdbc: JdbcClient,
    private val repo: AlertRepository,
    private val paginator: KeysetPaginator,
    private val scope: ScopeService,
    private val audit: AuditWriter,
    private val devices: SourceDeviceResolver,
    private val props: PetlivesProperties,
) {
    private val activeSort = SortSpec(
        "severity",
        "(CASE al.severity WHEN 'CRITICAL' THEN '3' WHEN 'WARNING' THEN '2' ELSE '1' END || to_char(al.triggered_at AT TIME ZONE 'UTC', 'YYYYMMDDHH24MISSUS'))",
        desc = true, sqlType = "text",
    )
    private val outcomeSort = SortSpec("outcome", "COALESCE(al.resolved_at, al.dismissed_at)", desc = true, sqlType = "timestamptz")

    private fun scopeFilter(): Pair<String, Map<String, Any?>> {
        val animal = scope.animalFilter("an")
        val address = scope.addressFilter("al.address_id")
        return "((an.id IS NOT NULL AND an.deleted_at IS NULL AND ${animal.sql}) OR (al.animal_id IS NULL AND ${address.sql}))" to (animal.params + address.params)
    }

    // ------------------------------------------------------------------ L2, L3

    fun list(filter: AlertFilter, request: PageRequest): Page<AlertDto> {
        val errors = FieldErrors()
        val tab = filter.tab.uppercase()
        if (tab !in setOf("ACTIVE", "DISMISSED", "RESOLVED")) errors.add("tab", "INVALID_VALUE", "Use ACTIVE, DISMISSED ou RESOLVED.", filter.tab)
        filter.severities?.forEach { if (it !in setOf("INFO", "WARNING", "CRITICAL")) errors.add("severity", "INVALID_VALUE", "Use INFO, WARNING ou CRITICAL.", it) }
        val from = parseBound(filter.from, "from", errors, endOfDay = false)
        val to = parseBound(filter.to, "to", errors, endOfDay = true)
        errors.throwIfAny()

        val (scopeSql, scopeParams) = scopeFilter()
        val params = LinkedHashMap<String, Any?>(scopeParams)
        val where = StringBuilder("WHERE $scopeSql")
        when (tab) {
            "ACTIVE" -> where.append(" AND al.state IN ('OPEN', 'ACKNOWLEDGED')")
            "DISMISSED" -> where.append(" AND al.state = 'DISMISSED'")
            else -> where.append(" AND al.state = 'RESOLVED'")
        }
        filter.severities?.takeIf { it.isNotEmpty() }?.let { where.append(" AND al.severity IN (:severities)"); params["severities"] = it }
        filter.addressId?.let { where.append(" AND ad.id = :addressId"); params["addressId"] = it }
        filter.speciesId?.let { where.append(" AND an.species_id = :speciesId"); params["speciesId"] = it }
        filter.animalId?.let { where.append(" AND al.animal_id = :animalId"); params["animalId"] = it }
        filter.ruleCode?.takeIf { it.isNotBlank() }?.let { where.append(" AND al.rule_code = :ruleCode"); params["ruleCode"] = it }
        from?.let { where.append(" AND al.triggered_at >= :from"); params["from"] = it.sql() }
        to?.let { where.append(" AND al.triggered_at < :to"); params["to"] = it.sql() }

        val sort = if (tab == "ACTIVE") activeSort else outcomeSort
        val page = paginator.page(
            AlertRepository.SELECT, "${AlertRepository.FROM} $where", params, listOf(sort), request.copy(sort = null), idExpr = "al.id", mapper = repo.rowMapper(),
        )
        return Page(repo.toDtos(page.items, scope.isObserver()), page.nextCursor, page.totalCount)
    }

    /** Alertas ativos (`OPEN` + `ACKNOWLEDGED`) do escopo por gravidade (`INFO`, `WARNING`, `CRITICAL`, todas as chaves presentes), para o painel B1. */
    fun activeCounts(addressId: UUID?, speciesId: UUID?): Map<String, Int> {
        val (scopeSql, scopeParams) = scopeFilter()
        val params = LinkedHashMap<String, Any?>(scopeParams)
        val where = StringBuilder("WHERE $scopeSql AND al.state IN ('OPEN', 'ACKNOWLEDGED')")
        addressId?.let { where.append(" AND ad.id = :addressId"); params["addressId"] = it }
        speciesId?.let { where.append(" AND an.species_id = :speciesId"); params["speciesId"] = it }
        val counts = jdbc.sql("SELECT al.severity, count(*) AS n ${AlertRepository.FROM} $where GROUP BY al.severity").params(params)
            .query { rs, _ -> rs.getString("severity") to rs.getInt("n") }.list().toMap()
        return listOf("INFO", "WARNING", "CRITICAL").associateWith { counts[it] ?: 0 }
    }

    fun get(id: UUID): AlertDto {
        val (scopeSql, scopeParams) = scopeFilter()
        val rows = jdbc.sql("SELECT ${AlertRepository.SELECT} ${AlertRepository.FROM} WHERE al.id = :id AND $scopeSql")
            .param("id", id).params(scopeParams).query(repo.rowMapper()).list()
        if (rows.isEmpty()) throw Problems.notFound("Alerta não encontrado.")
        return repo.toDtos(rows, scope.isObserver()).single()
    }

    private fun parseBound(raw: String?, field: String, errors: FieldErrors, endOfDay: Boolean): Instant? {
        if (raw.isNullOrBlank()) return null
        return try {
            if (raw.length == 10) {
                val day = LocalDate.parse(raw)
                (if (endOfDay) day.plusDays(1) else day).atStartOfDay(ZoneId.of(props.timezone)).toInstant()
            } else Instant.parse(raw)
        } catch (e: java.time.format.DateTimeParseException) {
            errors.add(field, "INVALID_FORMAT", "Use data (AAAA-MM-DD) ou data e hora ISO-8601 em UTC.", raw)
            null
        }
    }

    // ------------------------------------------------------------------ L4–L6

    private data class Locked(val id: UUID, val state: String, val version: Long, val addressId: UUID, val ruleCode: String, val ruleName: String)

    private fun lockVisible(id: UUID): Locked {
        val (scopeSql, scopeParams) = scopeFilter()
        return jdbc.sql(
            "SELECT al.id, al.state, al.version, al.address_id, al.rule_code, r.name AS rule_name FROM alert al JOIN alert_rule r ON r.id = al.rule_id " +
                "LEFT JOIN animal an ON an.id = al.animal_id WHERE al.id = :id AND $scopeSql FOR UPDATE OF al",
        ).param("id", id).params(scopeParams).query { rs, _ ->
            Locked(rs.uuid("id"), rs.getString("state"), rs.getLong("version"), rs.uuid("address_id"), rs.getString("rule_code"), rs.getString("rule_name"))
        }.optional().orElseThrow { Problems.notFound("Alerta não encontrado.") }
    }

    private fun baseVersion(body: JsonNode?): Long? {
        val node = body?.get("baseVersion") ?: return null
        if (node.isNull) return null
        if (!node.isIntegralNumber) throw Problems.validation("baseVersion", "INVALID_FORMAT", "Deve ser um número inteiro.")
        return node.longValue()
    }

    private fun checkTransition(locked: Locked, allowed: Boolean, body: JsonNode?) {
        baseVersion(body)?.let {
            if (it != locked.version) throw ProblemException(ProblemType.VERSION_CONFLICT, "O alerta foi alterado por outra pessoa. Atualize e tente de novo.")
        }
        if (!allowed) throw ProblemException(ProblemType.INVALID_ALERT_TRANSITION, "O alerta está em um estado que não permite esta ação.")
    }

    private fun text(body: JsonNode?, field: String): String? {
        val node = body?.get(field) ?: return null
        if (node.isNull) return null
        if (!node.isString) throw Problems.validation(field, "INVALID_FORMAT", "Deve ser um texto.")
        val value = node.stringValue().trim()
        if (value.length > 1000) throw Problems.validation(field, "INVALID_FORMAT", "No máximo 1000 caracteres.")
        return value.ifEmpty { null }
    }

    @Transactional
    fun acknowledge(id: UUID, body: JsonNode?): AlertDto {
        val user = scope.current()
        val locked = lockVisible(id)
        checkTransition(locked, AlertStates.canAcknowledge(locked.state), body)
        jdbc.sql("UPDATE alert SET state = 'ACKNOWLEDGED', acknowledged_at = now(), acknowledged_by = :u, updated_by = :u, source_device = :d WHERE id = :id AND state = 'OPEN'")
            .param("u", user.id).param("d", devices.resolve(user.profile).name).param("id", id).update()
        audit.record(AuditAction.STATE_CHANGE, "alert", id, locked.addressId, mapOf("state" to mapOf("old" to locked.state, "new" to "ACKNOWLEDGED")), mapOf("ruleCode" to locked.ruleCode, "ruleName" to locked.ruleName))
        return get(id)
    }

    @Transactional
    fun resolve(id: UUID, body: JsonNode?): AlertDto {
        val user = scope.current()
        val note = text(body, "note")
        val locked = lockVisible(id)
        checkTransition(locked, AlertStates.canClose(locked.state), body)
        jdbc.sql(
            "UPDATE alert SET state = 'RESOLVED', resolved_at = now(), resolved_by = :u, resolution_note = :n, updated_by = :u, source_device = :d WHERE id = :id AND state IN ('OPEN', 'ACKNOWLEDGED')",
        ).param("u", user.id).param("n", note).param("d", devices.resolve(user.profile).name).param("id", id).update()
        // A nota livre fica só em `alert.resolution_note`; o audit_log guarda apenas se havia nota (sem texto livre).
        audit.record(AuditAction.STATE_CHANGE, "alert", id, locked.addressId, mapOf("state" to mapOf("old" to locked.state, "new" to "RESOLVED")),
            mapOf("ruleCode" to locked.ruleCode, "ruleName" to locked.ruleName, "hasNote" to (note != null)))
        return get(id)
    }

    @Transactional
    fun dismiss(id: UUID, body: JsonNode?): AlertDto {
        val user = scope.current()
        val errors = FieldErrors()
        val reasonCode = body?.get("reasonCode")?.takeIf { it.isString }?.stringValue()?.trim()?.ifEmpty { null }
        val note = text(body, "note")
        var reason: Triple<UUID, String, Boolean>? = null
        if (reasonCode == null) errors.add("reasonCode", "REQUIRED", "Informe o motivo do descarte.")
        else {
            reason = jdbc.sql("SELECT id, label, requires_note FROM dismiss_reason WHERE code = :c AND active").param("c", reasonCode)
                .query { rs, _ -> Triple(rs.uuid("id"), rs.getString("label"), rs.getBoolean("requires_note")) }.optional().orElse(null)
            if (reason == null) errors.add("reasonCode", "INVALID_OPTION", "Motivo de descarte inválido.", reasonCode)
            else if (reason.third && note == null) errors.add("note", "REQUIRED", "Este motivo exige uma observação.")
        }
        errors.throwIfAny()
        val locked = lockVisible(id)
        checkTransition(locked, AlertStates.canClose(locked.state), body)
        jdbc.sql(
            "UPDATE alert SET state = 'DISMISSED', dismissed_at = now(), dismissed_by = :u, dismiss_reason_id = :r, dismiss_note = :n, updated_by = :u, source_device = :d " +
                "WHERE id = :id AND state IN ('OPEN', 'ACKNOWLEDGED')",
        ).param("u", user.id).param("r", reason!!.first).param("n", note).param("d", devices.resolve(user.profile).name).param("id", id).update()
        audit.record(AuditAction.STATE_CHANGE, "alert", id, locked.addressId, mapOf("state" to mapOf("old" to locked.state, "new" to "DISMISSED")),
            mapOf("ruleCode" to locked.ruleCode, "ruleName" to locked.ruleName, "reasonCode" to reasonCode, "reasonLabel" to reason.second, "hasNote" to (note != null)))
        return get(id)
    }
}
