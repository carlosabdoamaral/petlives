package com.carlosamaral.petlives.alerts.application

import com.carlosamaral.petlives.alerts.adapter.persistence.AlertRepository
import com.carlosamaral.petlives.alerts.adapter.persistence.NewAlert
import com.carlosamaral.petlives.alerts.domain.AlertText
import com.carlosamaral.petlives.alerts.domain.DedupKeys
import com.carlosamaral.petlives.alerts.domain.RuleDef
import com.carlosamaral.petlives.alerts.domain.ScheduleMath
import com.carlosamaral.petlives.shared.audit.AuditAction
import com.carlosamaral.petlives.shared.audit.AuditActor
import com.carlosamaral.petlives.shared.audit.AuditWriter
import com.carlosamaral.petlives.shared.config.PetlivesProperties
import com.carlosamaral.petlives.shared.domain.SourceDevice
import com.carlosamaral.petlives.shared.integration.ScheduleCandidate
import com.carlosamaral.petlives.shared.integration.ScheduleCandidateSource
import com.carlosamaral.petlives.shared.integration.ScheduleEvent
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.UUID
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.ObjectProvider
import org.springframework.beans.factory.annotation.Value
import org.springframework.scheduling.annotation.Scheduled
import org.springframework.stereotype.Component
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

data class ScheduleRunResult(val created: List<UUID>, val resolved: List<UUID>)

/**
 * Regras `SCHEDULE` (vacina, parto previsto, execução do plano alimentar): cruza as regras do banco com os candidatos
 * fornecidos pelos módulos donos dos dados ([ScheduleCandidateSource], pode não haver nenhum). Roda como sistema, em toda a base.
 */
@Service
class AlertScheduleService(
    private val repo: AlertRepository,
    private val sources: ObjectProvider<ScheduleCandidateSource>,
    private val audit: AuditWriter,
    private val props: PetlivesProperties,
    private val clock: Clock,
    @Value("\${petlives.alerts.schedule-horizon-days:60}") private val horizonDays: Long,
) {
    private val zone: ZoneId get() = ZoneId.of(props.timezone)

    /** Corpo do job: callable dos testes com um instante fixo. Cria alertas novos e resolve os atendidos. */
    @Transactional
    fun runScheduleEvaluation(asOf: Instant = clock.instant()): ScheduleRunResult {
        val today = LocalDate.ofInstant(asOf, zone)
        val rules = scheduleRules()
        if (rules.isEmpty()) return ScheduleRunResult(emptyList(), emptyList())
        val created = ArrayList<UUID>()
        val resolved = ArrayList<UUID>()
        for (source in sources.orderedStream().toList()) {
            for (candidate in source.candidates(asOf, today.plusDays(horizonDays))) {
                val r = evaluate(candidate, rules, asOf, today)
                created += r.created
                resolved += r.resolved
            }
        }
        return ScheduleRunResult(created, resolved)
    }

    /**
     * Reavalia um sujeito depois que o módulo dono gravou algo (vacina aplicada, parto, execução). Sujeito que a fonte
     * não lista mais (ou lista como atendido) tem os alertas ativos resolvidos pelo sistema.
     */
    @Transactional
    fun reevaluateSubject(event: ScheduleEvent, subjectId: UUID, asOf: Instant = clock.instant()): ScheduleRunResult {
        val today = LocalDate.ofInstant(asOf, zone)
        val rules = scheduleRules().filter { ScheduleMath.event(it.params) == event.name }
        val candidates = sources.orderedStream().toList().filter { it.event == event }
            .flatMap { it.candidates(asOf, today.plusDays(horizonDays)) }.filter { it.subjectId == subjectId }
        if (candidates.isEmpty()) {
            val ids = repo.resolveScheduleBySubject(subjectId, SATISFIED_NOTE)
            ids.forEach { auditSystemResolve(it) }
            return ScheduleRunResult(emptyList(), ids)
        }
        val created = ArrayList<UUID>()
        val resolved = ArrayList<UUID>()
        candidates.forEach { c -> evaluate(c, rules, asOf, today).let { created += it.created; resolved += it.resolved } }
        return ScheduleRunResult(created, resolved)
    }

    private fun scheduleRules(): List<RuleDef> = repo.activeRules().filter { it.type == "SCHEDULE" }

    private fun evaluate(c: ScheduleCandidate, rules: List<RuleDef>, asOf: Instant, today: LocalDate): ScheduleRunResult {
        val created = ArrayList<UUID>()
        val resolved = ArrayList<UUID>()
        for (rule in rules) {
            if (ScheduleMath.event(rule.params) != c.event.name) continue
            val key = DedupKeys.schedule(rule.code, c.subjectId, c.scheduledAt)
            if (c.satisfied) {
                repo.resolveByDedupKey(key, SATISFIED_NOTE).also { ids -> ids.forEach { auditSystemResolve(it) }; resolved += ids }
                continue
            }
            val decision = ScheduleMath.decide(rule.params, c.sourceValues, c.dueDate, c.scheduledAt, today, asOf) ?: continue
            if (!decision.trigger || repo.scheduleClosedByPerson(key)) continue
            val local = c.scheduledAt?.let { DateTimeFormatter.ofPattern("HH:mm").format(it.atZone(zone)) }
            val context = LinkedHashMap<String, Any?>(c.context)
            c.dueDate?.let { context["dueDate"] = it.toString() }
            c.scheduledAt?.let { context["scheduledAt"] = it.toString() }
            val id = repo.insertIfAbsent(
                NewAlert(
                    rule = rule, severity = rule.severity, downgraded = false, animalId = c.animalId, addressId = c.addressId,
                    vaccinationId = c.vaccinationId, reproductiveEventId = c.reproductiveEventId, feedingPlanItemId = c.feedingPlanItemId,
                    context = context, summary = AlertText.schedule(c.event.name, decision.kind, c.context, c.dueDate, today, local),
                    dedupKey = key, triggeredAt = asOf,
                ),
            )
            if (id != null) created += id
        }
        return ScheduleRunResult(created, resolved)
    }

    private fun auditSystemResolve(alertId: UUID) =
        audit.record(AuditAction.STATE_CHANGE, "alert", alertId, changes = mapOf("state" to mapOf("new" to "RESOLVED")),
            metadata = mapOf("reason" to "SYSTEM", "note" to SATISFIED_NOTE), actor = AuditActor(null, null), sourceDevice = SourceDevice.SYSTEM)

    companion object {
        const val SATISFIED_NOTE = "Prazo atendido"
    }
}

/** Agendador: cron configurável (`petlives.alerts.schedule-cron`, padrão a cada 15 minutos). */
@Component
class AlertScheduleJob(private val service: AlertScheduleService) {
    private val log = LoggerFactory.getLogger(AlertScheduleJob::class.java)

    @Scheduled(cron = "\${petlives.alerts.schedule-cron:0 */15 * * * *}")
    fun run() {
        try {
            val r = service.runScheduleEvaluation()
            if (r.created.isNotEmpty() || r.resolved.isNotEmpty()) log.info("Alertas de agenda: {} criados, {} resolvidos", r.created.size, r.resolved.size)
        } catch (e: Exception) {
            log.error("Falha no job de alertas de agenda", e)
        }
    }
}
