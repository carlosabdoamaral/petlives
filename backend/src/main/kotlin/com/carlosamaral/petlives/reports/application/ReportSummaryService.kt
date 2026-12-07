package com.carlosamaral.petlives.reports.application

import com.carlosamaral.petlives.clinical.domain.MeasurementRules
import com.carlosamaral.petlives.nutrition.application.FeedingExecutionService
import com.carlosamaral.petlives.registry.timeline.application.SeriesService
import com.carlosamaral.petlives.reports.adapter.persistence.ReportsRepository
import com.carlosamaral.petlives.reports.adapter.persistence.Selection
import com.carlosamaral.petlives.shared.clinicalcommon.AuthorshipFactory
import com.carlosamaral.petlives.shared.clinicalcommon.ClinicalGuard
import com.carlosamaral.petlives.shared.clinicalcommon.parseDateParam
import com.carlosamaral.petlives.shared.domain.FieldError
import com.carlosamaral.petlives.shared.domain.Problems
import com.carlosamaral.petlives.shared.security.ScopeService
import java.math.RoundingMode
import java.time.temporal.ChronoUnit
import java.util.UUID
import org.springframework.stereotype.Service

private const val MAX_DAYS = 366
private val SCOPES = listOf("ANIMAL", "ADDRESS", "COMPANY")
private val SEVERITIES = listOf("CRITICAL", "WARNING", "INFO")
private val STATES = listOf("OPEN", "ACKNOWLEDGED", "RESOLVED", "DISMISSED")

/**
 * G1: resumo do período por animal, endereço ou empresa (contratos §8.4). O escopo do usuário (S-TUTOR) entra em todas as consultas;
 * TUTOR só vê o próprio animal ou, num endereço, só os próprios animais, e não recebe alertas nem ambiente (telas dos outros perfis).
 */
@Service
class ReportSummaryService(
    private val repo: ReportsRepository,
    private val scope: ScopeService,
    private val guard: ClinicalGuard,
    private val authorship: AuthorshipFactory,
    private val feeding: FeedingExecutionService,
    private val series: SeriesService,
) {
    fun summary(scopeName: String?, id: UUID?, from: String?, to: String?, speciesId: UUID?): ReportSummaryResponse {
        val kind = scopeName?.trim()?.uppercase()
        val errors = ArrayList<FieldError>()
        if (kind == null || kind !in SCOPES) errors += FieldError("scope", if (kind == null) "REQUIRED" else "INVALID_VALUE", "Use ${SCOPES.joinToString(", ")}.", scopeName)
        if (id == null) errors += FieldError("id", "REQUIRED", "Informe o id do animal, endereço ou empresa.")
        val fromDay = parseDateParam("from", from)
        val toDay = parseDateParam("to", to)
        if (fromDay == null) errors += FieldError("from", "REQUIRED", "Informe o início do período (AAAA-MM-DD).")
        if (toDay == null) errors += FieldError("to", "REQUIRED", "Informe o fim do período (AAAA-MM-DD).")
        if (errors.isNotEmpty()) throw Problems.validation(errors)
        if (toDay!!.isBefore(fromDay!!)) throw Problems.validation("to", "OUT_OF_RANGE", "O fim não pode ser anterior ao início.")
        if (ChronoUnit.DAYS.between(fromDay, toDay) + 1 > MAX_DAYS) throw Problems.validation("to", "OUT_OF_RANGE", "O período máximo é de $MAX_DAYS dias.")
        if (scope.isTutor() && kind == "COMPANY") throw Problems.forbidden()

        val animalScope = scope.animalFilter("a")
        val where = StringBuilder("a.deleted_at IS NULL AND ${animalScope.sql}")
        val params = LinkedHashMap<String, Any?>(animalScope.params)
        val label: String
        var addressSql: ((String) -> String)? = null
        when (kind) {
            "ANIMAL" -> { scope.requireAnimal(id!!); where.append(" AND a.id = :repId"); label = repo.label("animal", id) }
            "ADDRESS" -> {
                scope.requireAddress(id!!); where.append(" AND a.address_id = :repId"); label = repo.label("address", id)
                addressSql = { col -> "($col = :repId AND ${scope.addressFilter(col).sql})" }
            }
            else -> {
                scope.requireCompany(id!!)
                where.append(" AND a.address_id IN (SELECT ad.id FROM address ad WHERE ad.company_id = :repId)"); label = repo.label("company", id)
                addressSql = { col -> "($col IN (SELECT ad.id FROM address ad WHERE ad.company_id = :repId) AND ${scope.addressFilter(col).sql})" }
            }
        }
        params["repId"] = id
        speciesId?.let { where.append(" AND a.species_id = :repSpecies"); params["repSpecies"] = it }
        val tutor = scope.isTutor()
        val sel = Selection(where.toString(), params, if (tutor) null else addressSql)

        val start = fromDay.atStartOfDay(guard.zone).toInstant()
        val end = toDay.plusDays(1).atStartOfDay(guard.zone).toInstant()

        val species = repo.animalsBySpecies(sel, activeOnly = false, createdBefore = end)
        val vets = repo.encountersByVet(sel, start, end)
        val vetRefs = authorship.authors(vets.map { it.vetId })
        val births = repo.births(sel, start, end)
        val env = if (sel.addressSql != null) repo.environment(sel, start, end) else null

        return ReportSummaryResponse(
            scope = kind!!, id = id, label = label, from = fromDay, to = toDay,
            animals = ReportAnimals(species.sumOf { it.count }, species.map { ReportSpecies(it.code, it.namePlural, it.count) }),
            encounters = ReportEncounters(vets.sumOf { it.count }, vets.map { ReportVetCount(authorship.author(it.vetId, vetRefs), it.count) }),
            measurements = repo.measurementStats(sel, start, end).map {
                ReportMeasurement(it.type, it.count, it.outOfRange, it.mean?.setScale(3, RoundingMode.HALF_UP), it.min, it.max, MeasurementRules.SI_UNIT.getValue(it.type))
            },
            alerts = alerts(sel, tutor, start, end),
            vaccinations = ReportVaccinations(repo.vaccinationsApplied(sel, start, end), repo.vaccinationsOverdueAt(sel, toDay, end)),
            reproduction = ReportReproduction(births.first, births.second, repo.pregnanciesActiveAt(sel, end)),
            feeding = ReportFeeding(
                feeding.adherencePercent(id.takeIf { kind == "ANIMAL" }, id.takeIf { kind == "ADDRESS" }, speciesId, id.takeIf { kind == "COMPANY" }, fromDay, toDay),
            ),
            environment = env?.let { ReportEnvironment(it.first, it.second) },
            weightSeries = if (kind == "ANIMAL") series.seriesBetween(id, "WEIGHT", fromDay, toDay) else null,
        )
    }

    private fun alerts(sel: Selection, tutor: Boolean, start: java.time.Instant, end: java.time.Instant): ReportAlerts {
        val stats = if (tutor) emptyList() else repo.alertStats(sel, includeEnvironment = true, start, end)
        val byRule = stats.groupBy { it.ruleCode }.map { (code, rows) -> ReportRuleCount(code, rows.sumOf { it.count }, rows.filter { it.state == "DISMISSED" }.sumOf { it.count }) }
            .sortedWith(compareByDescending<ReportRuleCount> { it.count }.thenBy { it.ruleCode })
        return ReportAlerts(
            stats.sumOf { it.count },
            SEVERITIES.associateWith { s -> stats.filter { it.severity == s }.sumOf { it.count } },
            STATES.associateWith { s -> stats.filter { it.state == s }.sumOf { it.count } },
            byRule,
        )
    }
}
