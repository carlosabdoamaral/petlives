package com.carlosamaral.petlives.reports.application

import com.carlosamaral.petlives.health.application.VaccineAgendaItem
import com.carlosamaral.petlives.nutrition.application.PendingExecutionItem
import com.carlosamaral.petlives.registry.timeline.application.SeriesResponse
import com.carlosamaral.petlives.reproduction.application.ExpectedBirthItem
import com.carlosamaral.petlives.shared.domain.AuthorRef
import java.math.BigDecimal
import java.time.Instant
import java.time.LocalDate
import java.util.UUID

// ---------------------------------------------------------------------- B1 (contratos §8.2)

data class DashboardSpecies(val speciesId: UUID, val speciesCode: String, val namePlural: String, val count: Long)
data class DashboardAnimals(val activeTotal: Long, val bySpecies: List<DashboardSpecies>)
data class DashboardEncounters(val week: Long, val today: Long)
data class DashboardAlerts(val activeTotal: Int, val critical: Int, val warning: Int, val info: Int)
data class DashboardConflicts(val open: Int)
data class DashboardFeeding(val adherence7dPercent: Int?, val pendingTodayCount: Long, val pendingToday: List<PendingExecutionItem>)

data class DashboardTodayResponse(
    val date: LocalDate,
    val lastSyncAt: Instant?,
    val animals: DashboardAnimals,
    val encounters: DashboardEncounters,
    val alerts: DashboardAlerts,
    val syncConflicts: DashboardConflicts,
    val sanitaryAgenda: List<VaccineAgendaItem>,
    val expectedBirths: List<ExpectedBirthItem>,
    val feeding: DashboardFeeding,
)

// ---------------------------------------------------------------------- G1 (contratos §8.4)

data class ReportSpecies(val speciesCode: String, val namePlural: String, val count: Long)
data class ReportAnimals(val total: Long, val bySpecies: List<ReportSpecies>)
data class ReportVetCount(val vet: AuthorRef, val count: Long)
data class ReportEncounters(val total: Long, val byVet: List<ReportVetCount>)
data class ReportMeasurement(
    val type: String, val count: Long, val outOfRange: Long, val mean: BigDecimal?, val min: BigDecimal?, val max: BigDecimal?, val unit: String,
)
data class ReportRuleCount(val ruleCode: String, val count: Long, val dismissed: Long)
data class ReportAlerts(val total: Long, val bySeverity: Map<String, Long>, val byState: Map<String, Long>, val byRule: List<ReportRuleCount>)
data class ReportVaccinations(val applied: Long, val overdueAtEnd: Long)
data class ReportReproduction(val births: Long, val offspringAlive: Long, val pregnanciesActiveAtEnd: Long)
data class ReportFeeding(val adherencePercent: Int?)
data class ReportEnvironment(val assessments: Long, val lastAssessmentAt: Instant?)

data class ReportSummaryResponse(
    val scope: String,
    val id: UUID,
    val label: String,
    val from: LocalDate,
    val to: LocalDate,
    val animals: ReportAnimals,
    val encounters: ReportEncounters,
    val measurements: List<ReportMeasurement>,
    val alerts: ReportAlerts,
    val vaccinations: ReportVaccinations,
    val reproduction: ReportReproduction,
    val feeding: ReportFeeding,
    val environment: ReportEnvironment?,
    @get:com.fasterxml.jackson.annotation.JsonInclude(com.fasterxml.jackson.annotation.JsonInclude.Include.NON_NULL) val weightSeries: SeriesResponse? = null,
)
