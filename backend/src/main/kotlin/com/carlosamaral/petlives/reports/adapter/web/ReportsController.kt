package com.carlosamaral.petlives.reports.adapter.web

import com.carlosamaral.petlives.reports.application.ClinicalExportService
import com.carlosamaral.petlives.reports.application.DashboardService
import com.carlosamaral.petlives.reports.application.DashboardTodayResponse
import com.carlosamaral.petlives.reports.application.ReportSummaryResponse
import com.carlosamaral.petlives.reports.application.ReportSummaryService
import java.util.UUID
import org.springframework.http.ContentDisposition
import org.springframework.http.HttpHeaders
import org.springframework.http.MediaType
import org.springframework.http.ResponseEntity
import org.springframework.security.access.prepost.PreAuthorize
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RestController

/** B1, G1 e G2 (`/api/web/v1`, contratos §8.2 e §8.4). */
@RestController
@RequestMapping("/api/web/v1")
class ReportsController(
    private val dashboard: DashboardService,
    private val summary: ReportSummaryService,
    private val export: ClinicalExportService,
) {
    @GetMapping("/dashboard/today")
    @PreAuthorize("hasAnyRole('ADMIN','VET','OBSERVER')")
    fun today(@RequestParam(required = false) addressId: UUID?, @RequestParam(required = false) speciesId: UUID?): DashboardTodayResponse =
        dashboard.today(addressId, speciesId)

    @GetMapping("/reports/summary")
    @PreAuthorize("hasAnyRole('ADMIN','VET','OBSERVER','TUTOR')")
    fun summary(
        @RequestParam(required = false) scope: String?,
        @RequestParam(required = false) id: UUID?,
        @RequestParam(required = false) from: String?,
        @RequestParam(required = false) to: String?,
        @RequestParam(required = false) speciesId: UUID?,
    ): ReportSummaryResponse = summary.summary(scope, id, from, to, speciesId)

    @GetMapping("/exports/clinical-records")
    @PreAuthorize("hasAnyRole('ADMIN','VET','TUTOR')")
    fun exportClinicalRecords(
        @RequestParam(required = false) format: String?,
        @RequestParam(required = false) kind: String?,
        @RequestParam(required = false) addressId: UUID?,
        @RequestParam(required = false) animalId: UUID?,
        @RequestParam(required = false) from: String?,
        @RequestParam(required = false) to: String?,
    ): ResponseEntity<ByteArray> {
        val csv = export.export(format, kind, addressId, animalId, from, to)
        return ResponseEntity.ok()
            .contentType(MediaType.parseMediaType("text/csv; charset=utf-8"))
            .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment().filename(csv.fileName).build().toString())
            .body(csv.content)
    }
}
