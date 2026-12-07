package com.carlosamaral.petlives.dataexport.adapter.web

import com.carlosamaral.petlives.dataexport.application.DataExportRunDto
import com.carlosamaral.petlives.dataexport.application.DataExportService
import com.carlosamaral.petlives.dataexport.application.ExportFilter
import com.carlosamaral.petlives.shared.domain.Page
import com.carlosamaral.petlives.shared.domain.PageRequest
import com.carlosamaral.petlives.shared.security.ScopeService
import java.time.Instant
import java.util.UUID
import org.slf4j.LoggerFactory
import org.springframework.http.HttpStatus
import org.springframework.http.ResponseEntity
import org.springframework.scheduling.annotation.Scheduled
import org.springframework.security.access.prepost.PreAuthorize
import org.springframework.stereotype.Component
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RestController

/** X1 a X3 (contratos §5.6). */
@RestController
@RequestMapping("/api/admin/v1/data-export-runs")
@PreAuthorize("hasRole('ADMIN')")
class DataExportController(private val service: DataExportService, private val scope: ScopeService) {

    @PostMapping
    fun trigger(): ResponseEntity<DataExportRunDto> =
        ResponseEntity.status(HttpStatus.ACCEPTED).body(service.start("MANUAL", scope.current().id))

    @GetMapping
    fun list(
        @RequestParam(required = false) status: String?,
        @RequestParam(required = false) from: Instant?,
        @RequestParam(required = false) to: Instant?,
        @RequestParam(required = false) sort: String?,
        @RequestParam(required = false) cursor: String?,
        @RequestParam(required = false) limit: Int?,
    ): Page<DataExportRunDto> = service.list(ExportFilter(status, from, to), PageRequest.of(cursor, limit, sort))

    @GetMapping("/{id}")
    fun get(@PathVariable id: UUID): DataExportRunDto = service.get(id)
}

/** Disparo semanal agendado (padrão: segunda 03:00). Falha por já haver execução em andamento é esperada e só logada. */
@Component
class ExportScheduler(private val service: DataExportService) {
    private val log = LoggerFactory.getLogger(ExportScheduler::class.java)

    @Scheduled(cron = "\${petlives.export.cron:0 0 3 * * MON}", zone = "\${petlives.timezone:America/Sao_Paulo}")
    fun weekly() {
        try {
            service.start("SCHEDULED", null)
        } catch (e: Exception) {
            log.warn("Exportação agendada não iniciada: {}", e.javaClass.simpleName)
        }
    }
}
