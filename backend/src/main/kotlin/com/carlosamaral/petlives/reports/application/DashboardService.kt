package com.carlosamaral.petlives.reports.application

import com.carlosamaral.petlives.alerts.application.AlertService
import com.carlosamaral.petlives.health.application.VaccinationService
import com.carlosamaral.petlives.nutrition.application.FeedingExecutionService
import com.carlosamaral.petlives.reports.adapter.persistence.ReportsRepository
import com.carlosamaral.petlives.reports.adapter.persistence.Selection
import com.carlosamaral.petlives.reproduction.application.ReproductiveEventService
import com.carlosamaral.petlives.shared.clinicalcommon.ClinicalGuard
import com.carlosamaral.petlives.shared.domain.PageRequest
import com.carlosamaral.petlives.shared.integration.OpenConflictQuery
import com.carlosamaral.petlives.shared.security.Scope
import com.carlosamaral.petlives.shared.security.ScopeService
import java.time.DayOfWeek
import java.util.UUID
import org.springframework.beans.factory.ObjectProvider
import org.springframework.stereotype.Service

private const val LIST_LIMIT = 5

/**
 * B1: painel "Hoje" (contratos §8.2). Os números vêm de agregados do escopo; as listas reaproveitam os serviços de V4 (agenda sanitária),
 * Q3 (partos previstos) e F8 (alimentações pendentes), cada um com o seu próprio escopo e variante de perfil.
 */
@Service
class DashboardService(
    private val repo: ReportsRepository,
    private val scope: ScopeService,
    private val guard: ClinicalGuard,
    private val alerts: AlertService,
    private val vaccinations: VaccinationService,
    private val reproduction: ReproductiveEventService,
    private val feeding: FeedingExecutionService,
    private val conflicts: ObjectProvider<OpenConflictQuery>,
) {
    fun today(addressId: UUID?, speciesId: UUID?): DashboardTodayResponse {
        val user = scope.current()
        val today = guard.today()
        val weekStart = today.with(DayOfWeek.MONDAY)
        fun at(day: java.time.LocalDate) = day.atStartOfDay(guard.zone).toInstant()

        val animalScope = scope.animalFilter("a")
        val where = StringBuilder("a.deleted_at IS NULL AND ${animalScope.sql}")
        val params = LinkedHashMap<String, Any?>(animalScope.params)
        addressId?.let { where.append(" AND a.address_id = :dashAddress"); params["dashAddress"] = it }
        speciesId?.let { where.append(" AND a.species_id = :dashSpecies"); params["dashSpecies"] = it }
        val sel = Selection(where.toString(), params)

        val species = repo.animalsBySpecies(sel, activeOnly = true).map { DashboardSpecies(it.speciesId, it.code, it.namePlural, it.count) }
        val counts = alerts.activeCounts(addressId, speciesId)
        val critical = counts.getValue("CRITICAL"); val warning = counts.getValue("WARNING"); val info = counts.getValue("INFO")
        val pending = feeding.pending(addressId, speciesId, null, null, PageRequest(null, LIST_LIMIT, null))

        return DashboardTodayResponse(
            date = today,
            lastSyncAt = lastSync(addressId),
            animals = DashboardAnimals(species.sumOf { it.count }, species),
            encounters = DashboardEncounters(
                repo.encounterCount(sel, at(weekStart), at(weekStart.plusDays(7))),
                repo.encounterCount(sel, at(today), at(today.plusDays(1))),
            ),
            alerts = DashboardAlerts(critical + warning + info, critical, warning, info),
            syncConflicts = DashboardConflicts(conflicts.getIfAvailable()?.openCount(user) ?: 0),
            sanitaryAgenda = vaccinations.agenda(addressId, speciesId, null, null, PageRequest(null, LIST_LIMIT, null)).items,
            expectedBirths = reproduction.expectedBirths(addressId, speciesId, null, PageRequest(null, LIST_LIMIT, null)).items,
            feeding = DashboardFeeding(
                feeding.adherencePercent(null, addressId, speciesId, null, today.minusDays(6), today), pending.totalCount, pending.items,
            ),
        )
    }

    private fun lastSync(addressId: UUID?): java.time.Instant? {
        val filter = scope.addressFilter("l.address_id", "dashScopeAddresses")
        val params = LinkedHashMap<String, Any?>(filter.params)
        val parts = ArrayList<String>()
        if (scope.scope() !is Scope.Global) parts += filter.sql
        addressId?.let { parts += "l.address_id = :dashSyncAddress"; params["dashSyncAddress"] = it }
        return repo.lastSyncAt(parts.takeIf { it.isNotEmpty() }?.joinToString(" AND "), params)
    }
}
