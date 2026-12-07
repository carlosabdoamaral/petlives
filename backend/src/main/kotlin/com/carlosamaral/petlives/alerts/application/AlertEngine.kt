package com.carlosamaral.petlives.alerts.application

import com.carlosamaral.petlives.alerts.adapter.persistence.AlertRepository
import com.carlosamaral.petlives.alerts.adapter.persistence.NewAlert
import com.carlosamaral.petlives.alerts.domain.AlertText
import com.carlosamaral.petlives.alerts.domain.CompositeEvaluator
import com.carlosamaral.petlives.alerts.domain.DedupKeys
import com.carlosamaral.petlives.alerts.domain.EnvironmentEvaluator
import com.carlosamaral.petlives.alerts.domain.MeasurementFact
import com.carlosamaral.petlives.alerts.domain.Params
import com.carlosamaral.petlives.alerts.domain.RangeEvaluator
import com.carlosamaral.petlives.alerts.domain.RangeHit
import com.carlosamaral.petlives.alerts.domain.RuleDef
import com.carlosamaral.petlives.alerts.domain.Substitution
import com.carlosamaral.petlives.alerts.domain.TrendEvaluator
import com.carlosamaral.petlives.alerts.domain.WeightPoint
import com.carlosamaral.petlives.shared.audit.AuditAction
import com.carlosamaral.petlives.shared.audit.AuditActor
import com.carlosamaral.petlives.shared.audit.AuditWriter
import com.carlosamaral.petlives.shared.domain.SourceDevice
import com.carlosamaral.petlives.shared.integration.AlertEvaluationPort
import com.carlosamaral.petlives.shared.integration.ClinicalRecordSaved
import com.carlosamaral.petlives.shared.persistence.instant
import com.carlosamaral.petlives.shared.persistence.sql
import com.carlosamaral.petlives.shared.persistence.uuid
import com.carlosamaral.petlives.shared.persistence.uuidOrNull
import com.carlosamaral.petlives.shared.security.ScopeService
import java.math.BigDecimal
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.util.UUID
import org.springframework.jdbc.core.simple.JdbcClient
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import tools.jackson.databind.ObjectMapper

/**
 * Motor de alertas (porta [AlertEvaluationPort]): avalia as regras do banco (nunca limiares fixos no código) contra fatos
 * clínicos gravados e grava os alertas deduplicados. Roda na mesma transação de quem grava o registro.
 */
@Service
class AlertEngine(
    private val jdbc: JdbcClient,
    private val mapper: ObjectMapper,
    private val repo: AlertRepository,
    private val schedule: AlertScheduleService,
    private val audit: AuditWriter,
    private val scope: ScopeService,
    private val clock: Clock,
) : AlertEvaluationPort {

    private val redactTutors: Boolean get() = scope.currentOrNull()?.isObserver == true

    @Transactional
    override fun onRecordSaved(event: ClinicalRecordSaved): List<Any> {
        val ids = when (event) {
            is ClinicalRecordSaved.Measurement -> onMeasurement(event)
            is ClinicalRecordSaved.EncounterFinished -> onEncounterFinished(event)
            is ClinicalRecordSaved.EnvironmentAssessment -> onEnvironment(event)
            is ClinicalRecordSaved.ScheduleSubjectChanged -> schedule.reevaluateSubject(event.event, event.subjectId, clock.instant()).created
        }
        // Um alerta criado e substituído na mesma chamada (REV-11) não volta na resposta.
        return repo.dtosByIds(ids, redactTutors).filter { it.state == "OPEN" || it.state == "ACKNOWLEDGED" }
    }

    override fun activeAlertsForRecord(entity: String, recordId: UUID): List<Any> {
        val column = when (entity) {
            "encounter" -> "encounter_id"
            "measurement" -> "measurement_id"
            "environment_assessment" -> "environment_assessment_id"
            else -> return emptyList()
        }
        // TUTOR nunca recebe alertas (contratos §2.3).
        if (scope.currentOrNull()?.isTutor == true) return emptyList()
        return repo.activeFor(column, recordId, redactTutors)
    }

    // ------------------------------------------------------------------ aferição

    private data class Loaded(val fact: MeasurementFact, val encounterId: UUID, val addressId: UUID, val eventAt: Instant, val unit: String)

    private fun load(measurementId: UUID): Loaded? =
        jdbc.sql(
            """
            SELECT m.id, m.animal_id, m.address_id, m.encounter_id, m.type, m.method, m.context, m.numeric_value, CAST(m.details AS text) AS details,
                   m.reference_status, m.age_group, m.event_at, m.unit, a.species_id, sp.code, sp.bcs_scale_code, COALESCE(b.brachycephalic, false) AS brachy
            FROM measurement m JOIN animal a ON a.id = m.animal_id JOIN species sp ON sp.id = a.species_id LEFT JOIN breed b ON b.id = a.breed_id
            WHERE m.id = :id
            """.trimIndent(),
        ).param("id", measurementId).query { rs, _ ->
            val details = rs.getString("details")?.let { mapper.readTree(it) }
            val scaleCode = details?.get("bcsScaleCode")?.takeIf { it.isString }?.stringValue() ?: rs.getString("bcs_scale_code")
            Loaded(
                MeasurementFact(
                    rs.uuid("id"), rs.uuid("animal_id"), rs.uuid("species_id"), rs.getString("code"), rs.getBoolean("brachy"), rs.getString("age_group"),
                    rs.getString("reference_status"), rs.getString("type"), rs.getString("method"), rs.getString("context"), rs.getBigDecimal("numeric_value"),
                    details, scaleCode,
                ),
                rs.uuid("encounter_id"), rs.uuid("address_id"), rs.instant("event_at"), rs.getString("unit"),
            )
        }.optional().orElse(null)

    private fun onMeasurement(event: ClinicalRecordSaved.Measurement): List<UUID> {
        val loaded = load(event.recordId) ?: return emptyList()
        val fact = loaded.fact
        // REV-05: corrigir uma aferição encerra tudo o que a versão anterior disparou (RANGE, TREND e as compostas do atendimento que
        // usaram as suas grandezas) e reavalia com a versão nova.
        event.previousVersionId?.let { previous ->
            val resolved = ArrayList(repo.resolveOfMeasurement(previous, CORRECTED_NOTE))
            load(previous)?.let { prior -> resolved += repo.resolveCompositesOfEncounter(loaded.encounterId, prior.fact.fedQuantities(), CORRECTED_NOTE) }
            resolved.forEach { auditSystemResolve(it, loaded.addressId, CORRECTED_NOTE) }
        }
        val now = clock.instant()
        val rules = repo.activeRules()
        val created = ArrayList<UUID>()

        // Compostas primeiro: a que substitui uma regra de faixa do atendimento (COLICA-EQU-01 × FC-EQU-02, REV-11) resolve a existente
        // e impede que a nova aferição recrie a substituída.
        created += evaluateComposites(rules, fact.animalId, fact.speciesId, loaded.encounterId, loaded.addressId, now)
        val hits = Substitution.pick(RangeEvaluator.evaluate(rules.filter { it.type == "RANGE" }, fact))
        for (hit in hits) {
            val supersedingCodes = rules.filter { it.kind == "COMPOSITE" && hit.rule.code in it.supersedes }.map { it.code }
            if (repo.activeInEncounter(loaded.encounterId, supersedingCodes)) continue
            repo.insertIfAbsent(rangeAlert(hit, loaded, now))?.let { created += it }
        }
        if (fact.type == "WEIGHT" && fact.numericValue != null) created += evaluateTrends(rules, loaded, now)
        if (event.previousVersionId != null) created += restoreSupersededRanges(rules, loaded, now)
        return created
    }

    /**
     * Corrigir a aferição pode desfazer a composta que tinha substituído a regra de faixa de OUTRA aferição do atendimento (ex.: a FC
     * continua > 60 bpm, mas o TPC corrigido não fecha mais a cólica): reavalia as demais aferições vigentes e recria o que a composta
     * só tinha substituído (nunca o que alguém descartou ou resolveu).
     */
    private fun restoreSupersededRanges(rules: List<RuleDef>, loaded: Loaded, now: Instant): List<UUID> {
        val created = ArrayList<UUID>()
        val rangeRules = rules.filter { it.type == "RANGE" }
        for (other in vigenteOfEncounter(loaded.encounterId)) {
            if (other.measurementId == loaded.fact.measurementId) continue
            val otherLoaded = load(other.measurementId) ?: continue
            for (hit in Substitution.pick(RangeEvaluator.evaluate(rangeRules, otherLoaded.fact))) {
                val supersedingCodes = rules.filter { it.kind == "COMPOSITE" && hit.rule.code in it.supersedes }.map { it.code }
                if (repo.activeInEncounter(loaded.encounterId, supersedingCodes)) continue
                val alert = rangeAlert(hit, otherLoaded, now)
                // só volta o que a composta tinha substituído: chave sem histórico (ou com alerta descartado/resolvido por pessoa) não é recriada
                if (!repo.wasOnlySuperseded(alert.dedupKey, SUPERSEDED_NOTE)) continue
                repo.insertIfAbsent(alert)?.let { created += it }
            }
        }
        return created
    }

    private fun rangeAlert(hit: RangeHit, l: Loaded, now: Instant): NewAlert {
        val f = l.fact
        val scaleMax = f.details?.get("scaleMax")?.takeIf { it.isNumber }?.decimalValue()
        val summary = hit.categorical?.let { AlertText.categorical(it.first, it.second) } ?: AlertText.range(
            hit.groupKey, hit.observed!!, scaleMax, f.systolicReadingsUsed(hit.rule.params).takeIf { hit.groupKey == "SYSTOLIC_BP" },
            Params.int(hit.rule.params.get("recommendedReadings")),
        )
        val context = LinkedHashMap<String, Any?>()
        context["quantity"] = hit.groupKey
        context["measurementContext"] = f.context
        context["referenceStatus"] = f.referenceStatus
        context["ageGroup"] = f.ageGroup
        f.method?.let { context["method"] = it }
        hit.categorical?.let { context[it.first] = it.second }
        return NewAlert(
            rule = hit.rule, severity = hit.effective, downgraded = hit.downgraded, animalId = f.animalId, addressId = l.addressId, encounterId = l.encounterId,
            measurementId = f.measurementId, measurementType = f.type, observedValue = hit.observed, unit = if (hit.observed != null) quantityUnit(hit.groupKey) else null,
            context = context, summary = summary, dedupKey = DedupKeys.range(hit.rule.code, f.measurementId), triggeredAt = now,
        )
    }

    // ------------------------------------------------------------------ atendimento (COMPOSITE)

    private fun onEncounterFinished(event: ClinicalRecordSaved.EncounterFinished): List<UUID> {
        val e = jdbc.sql("SELECT e.animal_id, e.address_id, a.species_id FROM encounter e JOIN animal a ON a.id = e.animal_id WHERE e.id = :id")
            .param("id", event.recordId).query { rs, _ -> Triple(rs.uuid("animal_id"), rs.uuid("address_id"), rs.uuid("species_id")) }.optional().orElse(null)
            ?: return emptyList()
        return evaluateComposites(repo.activeRules(), e.first, e.third, event.recordId, e.second, clock.instant())
    }

    private fun vigenteOfEncounter(encounterId: UUID): List<MeasurementFact> =
        jdbc.sql(
            """
            SELECT m.id, m.animal_id, m.type, m.method, m.context, m.numeric_value, CAST(m.details AS text) AS details, m.reference_status, m.age_group,
                   a.species_id, sp.code
            FROM measurement m JOIN animal a ON a.id = m.animal_id JOIN species sp ON sp.id = a.species_id
            WHERE m.encounter_id = :e AND m.rejected_by_conflict_id IS NULL AND NOT EXISTS (SELECT 1 FROM measurement c WHERE c.previous_version_id = m.id)
            ORDER BY m.event_at, m.id
            """.trimIndent(),
        ).param("e", encounterId).query { rs, _ ->
            MeasurementFact(
                rs.uuid("id"), rs.uuid("animal_id"), rs.uuid("species_id"), rs.getString("code"), false, rs.getString("age_group"), rs.getString("reference_status"),
                rs.getString("type"), rs.getString("method"), rs.getString("context"), rs.getBigDecimal("numeric_value"), rs.getString("details")?.let { mapper.readTree(it) }, null,
            )
        }.list()

    private fun evaluateComposites(rules: List<RuleDef>, animalId: UUID, speciesId: UUID, encounterId: UUID, addressId: UUID, now: Instant): List<UUID> {
        val composites = rules.filter { CompositeEvaluator.isClinical(it) }
        if (composites.isEmpty()) return emptyList()
        val facts = vigenteOfEncounter(encounterId)
        if (facts.isEmpty()) return emptyList()
        val ageGroup = facts.last().ageGroup
        val created = ArrayList<UUID>()
        for (rule in composites) {
            val values = LinkedHashMap<String, BigDecimal>()
            for (q in CompositeEvaluator.quantities(rule)) {
                latestOf(facts, q, rule)?.let { values[q] = it }
            }
            if (!CompositeEvaluator.matches(rule, speciesId, ageGroup, values)) continue
            val id = repo.insertIfAbsent(
                NewAlert(
                    rule = rule, severity = rule.severity, downgraded = false, animalId = animalId, addressId = addressId, encounterId = encounterId,
                    context = mapOf("quantities" to values.mapValues { it.value }), summary = AlertText.composite(values.map { it.key to it.value }),
                    dedupKey = DedupKeys.encounter(rule.code, encounterId), triggeredAt = now,
                ),
            )
            if (id != null) created += id
            // REV-11: a composta substitui, no mesmo atendimento, os alertas das regras que ela supersede.
            repo.resolveSupersededInEncounter(encounterId, rule.supersedes, "$SUPERSEDED_NOTE ${rule.code}").forEach { auditSystemResolve(it, addressId, "$SUPERSEDED_NOTE ${rule.code}") }
        }
        return created
    }

    /**
     * Último valor vigente da grandeza no atendimento. TPC: vale a aferição CRT mais recente; só sem nenhuma aferição CRT entra o
     * `crtSeconds` da hidratação (REV-18).
     */
    private fun latestOf(facts: List<MeasurementFact>, quantity: String, rule: RuleDef): BigDecimal? {
        facts.asReversed().firstNotNullOfOrNull { it.valueOf(quantity, rule.params) }?.let { return it }
        return if (quantity == "CRT") facts.asReversed().firstNotNullOfOrNull { it.hydrationCrt() } else null
    }

    // ------------------------------------------------------------------ tendência de peso

    private fun evaluateTrends(rules: List<RuleDef>, l: Loaded, now: Instant): List<UUID> {
        val f = l.fact
        val trendRules = rules.filter { it.type == "TREND" && it.quantity == "WEIGHT" && (it.speciesId == null || it.speciesId == f.speciesId) }
        if (trendRules.isEmpty()) return emptyList()
        val maxWindow = trendRules.maxOf { (it.params.get("windowDays")?.takeIf { n -> n.isNumber }?.intValue() ?: 0) }.toLong()
        val history = weightHistory(f.animalId, l.eventAt.minus(Duration.ofDays(maxWindow)), l.eventAt)
        val point = WeightPoint(f.measurementId, f.numericValue!!, f.method, l.eventAt)
        val lastParturitionAt = lastParturitionAt(f.animalId, l.eventAt)
        val created = ArrayList<UUID>()
        for (rule in trendRules) {
            val since = if (rule.params.has("excludeDaysAfterParturition")) lastParturitionAt?.let { Duration.between(it, l.eventAt).toDays() } else null
            val hit = TrendEvaluator.evaluate(rule.params, point, f.ageGroup, history, since, lastParturitionAt) ?: continue
            val context = mapOf(
                "lossPercent" to hit.lossPercent.setScale(1, java.math.RoundingMode.HALF_UP), "elapsedDays" to hit.elapsedDays,
                "baselineMeasurementId" to hit.baseline.id.toString(), "baselineValue" to hit.baseline.value, "method" to f.method,
            )
            val id = repo.insertIfAbsent(
                NewAlert(
                    rule = rule, severity = rule.severity, downgraded = false, animalId = f.animalId, addressId = l.addressId, encounterId = l.encounterId,
                    measurementId = f.measurementId, measurementType = "WEIGHT", observedValue = f.numericValue, unit = "kg", context = context,
                    summary = AlertText.trend(hit.lossPercent, hit.elapsedDays), dedupKey = DedupKeys.trend(rule.code, f.animalId), triggeredAt = now,
                ),
            )
            if (id != null) created += id
        }
        return created
    }

    private fun weightHistory(animalId: UUID, from: Instant, to: Instant): List<WeightPoint> =
        jdbc.sql(
            """
            SELECT m.id, m.numeric_value, m.method, m.event_at FROM measurement m
            WHERE m.animal_id = :a AND m.type = 'WEIGHT' AND m.numeric_value IS NOT NULL AND m.event_at >= :from AND m.event_at <= :to
              AND m.rejected_by_conflict_id IS NULL AND NOT EXISTS (SELECT 1 FROM measurement c WHERE c.previous_version_id = m.id)
            ORDER BY m.event_at, m.id
            """.trimIndent(),
        ).param("a", animalId).param("from", from.sql()).param("to", to.sql())
            .query { rs, _ -> WeightPoint(rs.uuid("id"), rs.getBigDecimal("numeric_value"), rs.getString("method"), rs.instant("event_at")) }.list()

    /**
     * Instante do último parto ou aborto vigente até `at` (REV-06), só se o módulo de reprodução já existe (a tabela é criada em
     * outra faixa de changelog); sem a tabela, a exclusão pós-parto da regra é ignorada.
     */
    private fun lastParturitionAt(animalId: UUID, at: Instant): Instant? {
        val exists = jdbc.sql("SELECT to_regclass('reproductive_event') IS NOT NULL").query(Boolean::class.java).single()
        if (!exists) return null
        return jdbc.sql(
            """
            SELECT max(r.event_at) FROM reproductive_event r
            WHERE r.animal_id = :a AND r.type IN ('BIRTH', 'ABORTION') AND r.event_at <= :at AND r.rejected_by_conflict_id IS NULL
              AND NOT EXISTS (SELECT 1 FROM reproductive_event c WHERE c.previous_version_id = r.id)
            """.trimIndent(),
        ).param("a", animalId).param("at", at.sql()).query { rs, _ -> rs.getObject(1, java.time.OffsetDateTime::class.java)?.toInstant() }.optional().orElse(null)
    }

    // ------------------------------------------------------------------ ambiente

    private fun onEnvironment(event: ClinicalRecordSaved.EnvironmentAssessment): List<UUID> {
        event.previousVersionId?.let { prev -> repo.resolveOfEnvironmentAssessment(prev, CORRECTED_NOTE_ENV).forEach { auditSystemResolve(it, event.addressId) } }
        val now = clock.instant()
        val created = ArrayList<UUID>()
        for (rule in repo.activeRules().filter { it.type == "RANGE" }) {
            when (rule.quantity) {
                "ENVIRONMENT_INDEX" -> if (EnvironmentEvaluator.indexHit(rule, event.indexScore)) {
                    val threshold = rule.params.get("threshold").decimalValue()
                    insertEnvironment(rule, event, AlertText.environmentIndex(event.indexScore!!, threshold), mapOf("indexScore" to event.indexScore), now)?.let { created += it }
                }
                "ENVIRONMENT_ITEM" -> {
                    val items = EnvironmentEvaluator.itemHits(rule, event.ratingsByItemCode)
                    if (items.isNotEmpty()) {
                        // T-05: o rótulo vem do catálogo (`environment_checklist_item`), nunca fixo no código.
                        val catalogLabels = repo.checklistLabels(items)
                        val labels = items.map { catalogLabels[it] ?: it.lowercase().replace('_', ' ') }
                        insertEnvironment(rule, event, AlertText.environmentItems(labels), mapOf("itemCodes" to items), now)?.let { created += it }
                    }
                }
            }
        }
        return created
    }

    private fun insertEnvironment(rule: RuleDef, e: ClinicalRecordSaved.EnvironmentAssessment, summary: String, context: Map<String, Any?>, now: Instant): UUID? =
        repo.insertIfAbsent(
            NewAlert(
                rule = rule, severity = rule.severity, downgraded = false, animalId = null, addressId = e.addressId, environmentAssessmentId = e.recordId,
                context = context, summary = summary, dedupKey = DedupKeys.environment(rule.code, e.recordId), triggeredAt = now,
            ),
        )

    private fun auditSystemResolve(alertId: UUID, addressId: UUID, note: String = CORRECTED_NOTE) =
        audit.record(
            AuditAction.STATE_CHANGE, "alert", alertId, addressId = addressId, changes = mapOf("state" to mapOf("new" to "RESOLVED")),
            metadata = mapOf("reason" to if (note == CORRECTED_NOTE) "CORRECTION" else "SUPERSEDED", "note" to note), actor = AuditActor(null, null), sourceDevice = SourceDevice.SYSTEM,
        )

    companion object {
        const val CORRECTED_NOTE = "Aferição corrigida"
        const val CORRECTED_NOTE_ENV = "Avaliação corrigida"
        const val SUPERSEDED_NOTE = "Substituído por"

        private val UNIT = mapOf(
            "TEMPERATURE" to "degC", "HEART_RATE" to "bpm", "RESPIRATORY_RATE" to "mpm", "SYSTOLIC_BP" to "mmHg", "DIASTOLIC_BP" to "mmHg",
            "MEAN_BP" to "mmHg", "CRT" to "s", "WEIGHT" to "kg", "BCS" to "score", "HYDRATION_PERCENT" to "percent", "BODY_MEASUREMENT" to "cm",
        )

        fun quantityUnit(quantity: String): String? = UNIT[quantity]
    }
}
