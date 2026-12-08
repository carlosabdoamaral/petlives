package com.carlosamaral.petlives.health.adapter.persistence

import com.carlosamaral.petlives.health.domain.DoseStep
import com.carlosamaral.petlives.shared.clinicalcommon.ClinicalMeta
import com.carlosamaral.petlives.shared.clinicalcommon.ClinicalSql
import com.carlosamaral.petlives.shared.clinicalcommon.clinicalMeta
import com.carlosamaral.petlives.shared.domain.Page
import com.carlosamaral.petlives.shared.domain.PageRequest
import com.carlosamaral.petlives.shared.integration.ScheduleCandidate
import com.carlosamaral.petlives.shared.integration.ScheduleEvent
import com.carlosamaral.petlives.shared.persistence.KeysetPaginator
import com.carlosamaral.petlives.shared.persistence.SortSpec
import com.carlosamaral.petlives.shared.persistence.intOrNull
import com.carlosamaral.petlives.shared.persistence.localDateOrNull
import com.carlosamaral.petlives.shared.persistence.sql
import com.carlosamaral.petlives.shared.persistence.uuid
import com.carlosamaral.petlives.shared.persistence.uuidOrNull
import com.carlosamaral.petlives.shared.security.ScopeService
import java.time.Instant
import java.time.LocalDate
import java.util.UUID
import org.springframework.jdbc.core.simple.JdbcClient
import org.springframework.stereotype.Component

class VaccRow(
    val id: UUID, val version: Long, val serverSeq: Long, val animalId: UUID, val addressId: UUID, val encounterId: UUID?,
    val vaccineId: UUID, val vaccineCode: String, val vaccineName: String, val doseKind: String, val doseProtocolId: UUID?,
    val doseLabel: String?, val doseNumber: Int?, val milkDays: Int?, val meatDays: Int?, val manufacturer: String?, val lotNumber: String,
    val lotExpiryDate: LocalDate?, val route: String?, val bodySite: String?, val responsibleVetId: UUID, val nextDoseDueDate: LocalDate?,
    val nextDoseAdjusted: Boolean, val previousVersionId: UUID?, val correctionReason: String?, val divergent: Boolean,
    val rejectedByConflictId: UUID?, val corrected: Boolean, val meta: ClinicalMeta,
)

class AgendaRow(
    val lastVaccinationId: UUID, val animalId: UUID, val addressId: UUID, val addressName: String, val companyId: UUID,
    val vaccineId: UUID, val vaccineName: String, val dueDate: LocalDate, val leadDays: Int, val doseLabel: String,
)

class VaccineInfo(val id: UUID, val code: String, val speciesId: UUID, val active: Boolean, val generatesSchedule: Boolean, val boosterIntervalDays: Int?)

class ProtocolInfo(val id: UUID, val vaccineId: UUID, val active: Boolean, val step: DoseStep)

/** Dias de antecedência do alerta: coluna da espécie; sem valor, o `defaultDaysBefore` da regra VAC-AGENDA-01 no banco. */
const val LEAD_DAYS_SQL =
    "COALESCE(sp.vaccine_alert_lead_days, (SELECT (r.params ->> 'defaultDaysBefore')::int FROM alert_rule r WHERE r.code = 'VAC-AGENDA-01' AND r.active ORDER BY r.rule_version DESC LIMIT 1), 0)"

/** Rótulo da dose que vence: próxima do protocolo na série; senão "Reforço" (agenda V4 e texto do alerta, T-06). Exige os aliases `v` e `dp`. */
const val NEXT_DOSE_LABEL_SQL =
    "COALESCE((SELECT n.label FROM vaccine_dose_protocol n WHERE v.dose_kind = 'SERIES_DOSE' AND n.vaccine_id = v.vaccine_id AND n.active " +
        "AND n.dose_number = dp.dose_number + 1), 'Reforço')"

@Component
class VaccinationRepository(private val jdbc: JdbcClient, private val paginator: KeysetPaginator, private val scope: ScopeService) {

    private val select = """
        v.id, v.version, v.server_seq, v.animal_id, v.address_id, v.encounter_id, v.vaccine_id, vc.code AS vc_code, vc.name AS vc_name,
        v.dose_kind, v.dose_protocol_id, dp.label AS dp_label, dp.dose_number AS dp_number, v.milk_withdrawal_days, v.meat_withdrawal_days,
        v.manufacturer, v.lot_number, v.lot_expiry_date, v.route, v.body_site, v.responsible_vet_id, v.next_dose_due_date, v.next_dose_adjusted,
        v.previous_version_id, v.correction_reason, v.divergent_correction, v.rejected_by_conflict_id,
        EXISTS (SELECT 1 FROM vaccination c WHERE c.previous_version_id = v.id AND c.rejected_by_conflict_id IS NULL) AS corrected,
        v.created_by, v.event_at, v.recorded_at, v.created_at, v.source_device, v.recorded_offline
    """.trimIndent()

    private val joins = """
        FROM vaccination v JOIN vaccine vc ON vc.id = v.vaccine_id LEFT JOIN vaccine_dose_protocol dp ON dp.id = v.dose_protocol_id
        JOIN animal a ON a.id = v.animal_id
    """.trimIndent()

    private fun map(rs: java.sql.ResultSet) = VaccRow(
        rs.uuid("id"), rs.getLong("version"), rs.getLong("server_seq"), rs.uuid("animal_id"), rs.uuid("address_id"), rs.uuidOrNull("encounter_id"),
        rs.uuid("vaccine_id"), rs.getString("vc_code"), rs.getString("vc_name"), rs.getString("dose_kind"), rs.uuidOrNull("dose_protocol_id"),
        rs.getString("dp_label"), rs.intOrNull("dp_number"), rs.intOrNull("milk_withdrawal_days"), rs.intOrNull("meat_withdrawal_days"),
        rs.getString("manufacturer"), rs.getString("lot_number"), rs.localDateOrNull("lot_expiry_date"), rs.getString("route"), rs.getString("body_site"),
        rs.uuid("responsible_vet_id"), rs.localDateOrNull("next_dose_due_date"), rs.getBoolean("next_dose_adjusted"),
        rs.uuidOrNull("previous_version_id"), rs.getString("correction_reason"), rs.getBoolean("divergent_correction"),
        rs.uuidOrNull("rejected_by_conflict_id"), rs.getBoolean("corrected"), rs.clinicalMeta(),
    )

    private val sorts = listOf(SortSpec("-eventAt", "v.event_at", desc = true, sqlType = "timestamptz"))

    /** Registro (qualquer versão) visível pelo escopo do animal (S-TUTOR com o endereço atual do animal). */
    fun find(id: UUID): VaccRow? {
        val scoped = scope.animalFilter("a")
        return jdbc.sql("SELECT $select $joins WHERE v.id = :id AND a.deleted_at IS NULL AND ${scoped.sql}").param("id", id).params(scoped.params)
            .query { rs, _ -> map(rs) }.optional().orElse(null)
    }

    fun findUnscoped(id: UUID): VaccRow? =
        jdbc.sql("SELECT $select $joins WHERE v.id = :id").param("id", id).query { rs, _ -> map(rs) }.optional().orElse(null)

    /** Linhas por id (qualquer versão), sem escopo: o chamador já validou o acesso (linha do tempo). */
    fun findAllUnscoped(ids: Collection<UUID>): List<VaccRow> =
        if (ids.isEmpty()) emptyList()
        else jdbc.sql("SELECT $select $joins WHERE v.id IN (:ids)").param("ids", ids.toSet()).query { rs, _ -> map(rs) }.list()

    /** V2 (e V3): versões vigentes no escopo. */
    fun page(animalId: UUID?, vaccineId: UUID?, lot: String?, addressId: UUID?, from: Instant?, toExclusive: Instant?, request: PageRequest): Page<VaccRow> {
        val scoped = scope.animalFilter("a")
        val where = StringBuilder("WHERE a.deleted_at IS NULL AND ${scoped.sql} AND ${ClinicalSql.current("v", "vaccination")}")
        val params = LinkedHashMap<String, Any?>(scoped.params)
        animalId?.let { where.append(" AND v.animal_id = :animalId"); params["animalId"] = it }
        vaccineId?.let { where.append(" AND v.vaccine_id = :vaccineId"); params["vaccineId"] = it }
        lot?.let { where.append(" AND lower(v.lot_number) = lower(:lot)"); params["lot"] = it }
        addressId?.let { where.append(" AND a.address_id = :addressId"); params["addressId"] = it }
        from?.let { where.append(" AND v.event_at >= :from"); params["from"] = it.sql() }
        toExclusive?.let { where.append(" AND v.event_at < :to"); params["to"] = it.sql() }
        return paginator.page(select, "$joins $where", params, sorts, request, idExpr = "v.id") { rs, _ -> map(rs) }
    }

    fun changesSince(cursor: Long, limit: Int): List<VaccRow> {
        val scoped = scope.animalFilter("a")
        return jdbc.sql("SELECT $select $joins WHERE v.server_seq > :cursor AND v.${ClinicalSql.PULL_SAFE} AND ${scoped.sql} ORDER BY v.server_seq LIMIT :limit")
            .param("cursor", cursor).param("limit", limit).params(scoped.params).query { rs, _ -> map(rs) }.list()
    }

    // ------------------------------------------------------------------ V4: agenda sanitária

    private val agendaFrom = """
        FROM vaccination v JOIN animal a ON a.id = v.animal_id JOIN species sp ON sp.id = a.species_id JOIN vaccine vc ON vc.id = v.vaccine_id
        LEFT JOIN vaccine_dose_protocol dp ON dp.id = v.dose_protocol_id JOIN address ad ON ad.id = a.address_id
    """.trimIndent()

    private val agendaSelect = """
        v.id, v.animal_id, a.address_id, ad.name AS address_name, ad.company_id, v.vaccine_id, vc.name AS vc_name, v.next_dose_due_date,
        $LEAD_DAYS_SQL AS lead_days,
        $NEXT_DOSE_LABEL_SQL AS next_label
    """.trimIndent()

    /** Vacinação vigente mais recente por (animal, vaccine) com próxima dose, sem aplicação posterior. */
    fun agenda(addressId: UUID?, speciesId: UUID?, status: String?, today: LocalDate, horizonDays: Int, request: PageRequest): Page<AgendaRow> {
        val scoped = scope.animalFilter("a")
        val where = StringBuilder(
            "WHERE a.deleted_at IS NULL AND a.status = 'ACTIVE' AND ${scoped.sql} AND ${ClinicalSql.current("v", "vaccination")} " +
                "AND v.next_dose_due_date IS NOT NULL " +
                "AND NOT EXISTS (SELECT 1 FROM vaccination l WHERE l.animal_id = v.animal_id AND l.vaccine_id = v.vaccine_id AND ${ClinicalSql.current("l", "vaccination", "lc_")} " +
                "AND (l.event_at, l.id) > (v.event_at, v.id)) " +
                "AND v.next_dose_due_date <= CAST(:today AS date) + :horizon",
        )
        val params = LinkedHashMap<String, Any?>(scoped.params)
        params["today"] = today; params["horizon"] = horizonDays
        addressId?.let { where.append(" AND a.address_id = :addressId"); params["addressId"] = it }
        speciesId?.let { where.append(" AND a.species_id = :speciesId"); params["speciesId"] = it }
        when (status) {
            "OVERDUE" -> where.append(" AND v.next_dose_due_date < CAST(:today AS date)")
            "DUE_SOON" -> where.append(" AND v.next_dose_due_date >= CAST(:today AS date) AND v.next_dose_due_date <= CAST(:today AS date) + $LEAD_DAYS_SQL")
            "SCHEDULED" -> where.append(" AND v.next_dose_due_date > CAST(:today AS date) + $LEAD_DAYS_SQL")
        }
        val sorts = listOf(SortSpec("dueDate", "v.next_dose_due_date", sqlType = "date"))
        return paginator.page(agendaSelect, "$agendaFrom $where", params, sorts, request, idExpr = "v.id") { rs, _ ->
            AgendaRow(
                rs.uuid("id"), rs.uuid("animal_id"), rs.uuid("address_id"), rs.getString("address_name"), rs.uuid("company_id"), rs.uuid("vaccine_id"),
                rs.getString("vc_name"), rs.localDateOrNull("next_dose_due_date")!!, rs.getInt("lead_days"), rs.getString("next_label"),
            )
        }
    }

    // ------------------------------------------------------------------ catálogo e auxiliares da escrita

    fun vaccine(id: UUID): VaccineInfo? =
        jdbc.sql("SELECT id, code, species_id, active, generates_schedule, booster_interval_days FROM vaccine WHERE id = :id AND deleted_at IS NULL").param("id", id)
            .query { rs, _ -> VaccineInfo(rs.uuid("id"), rs.getString("code"), rs.uuid("species_id"), rs.getBoolean("active"), rs.getBoolean("generates_schedule"), rs.intOrNull("booster_interval_days")) }
            .optional().orElse(null)

    fun protocol(id: UUID): ProtocolInfo? =
        jdbc.sql("SELECT id, vaccine_id, active, dose_number, label, age_weeks, interval_days_from_previous FROM vaccine_dose_protocol WHERE id = :id AND deleted_at IS NULL").param("id", id)
            .query { rs, _ -> ProtocolInfo(rs.uuid("id"), rs.uuid("vaccine_id"), rs.getBoolean("active"), step(rs)) }.optional().orElse(null)

    fun nextProtocolStep(vaccineId: UUID, doseNumber: Int): DoseStep? =
        jdbc.sql("SELECT dose_number, label, age_weeks, interval_days_from_previous FROM vaccine_dose_protocol WHERE vaccine_id = :v AND dose_number = :n AND active AND deleted_at IS NULL")
            .param("v", vaccineId).param("n", doseNumber + 1).query { rs, _ -> step(rs) }.optional().orElse(null)

    private fun step(rs: java.sql.ResultSet) = DoseStep(rs.getInt("dose_number"), rs.getString("label"), rs.intOrNull("age_weeks"), rs.intOrNull("interval_days_from_previous"))

    /** Última vacinação vigente do par (animal, vacina): o "sujeito" da agenda. */
    fun latestCurrentId(animalId: UUID, vaccineId: UUID): UUID? =
        jdbc.sql("SELECT v.id FROM vaccination v WHERE v.animal_id = :a AND v.vaccine_id = :vc AND ${ClinicalSql.current("v", "vaccination")} ORDER BY v.event_at DESC, v.id DESC LIMIT 1")
            .param("a", animalId).param("vc", vaccineId).query { rs, _ -> rs.uuid("id") }.optional().orElse(null)

    fun insert(v: VaccinationInsert) {
        jdbc.sql(
            """
            INSERT INTO vaccination (id, created_by, updated_by, source_device, event_at, recorded_at, recorded_offline, previous_version_id, correction_reason,
                divergent_correction, animal_id, address_id, encounter_id, vaccine_id, dose_protocol_id, dose_kind, milk_withdrawal_days, meat_withdrawal_days,
                manufacturer, lot_number, lot_expiry_date, route, body_site, responsible_vet_id, next_dose_due_date, next_dose_adjusted)
            VALUES (:id, :u, :u, :dev, :eventAt, :recordedAt, :offline, :prev, :reason, :div, :animal, :address, :encounter, :vaccine, :protocol, :kind, :milk, :meat,
                :manufacturer, :lot, :lotExpiry, :route, :site, :vet, :next, :adjusted)
            """.trimIndent(),
        ).param("id", v.id).param("u", v.userId).param("dev", v.sourceDevice).param("eventAt", v.eventAt.sql()).param("recordedAt", v.recordedAt.sql())
            .param("offline", v.recordedOffline).param("prev", v.previousVersionId).param("reason", v.correctionReason).param("div", v.divergent)
            .param("animal", v.animalId).param("address", v.addressId).param("encounter", v.encounterId).param("vaccine", v.vaccineId)
            .param("protocol", v.doseProtocolId).param("kind", v.doseKind).param("milk", v.milkDays).param("meat", v.meatDays)
            .param("manufacturer", v.manufacturer).param("lot", v.lotNumber).param("lotExpiry", v.lotExpiryDate).param("route", v.route)
            .param("site", v.bodySite).param("vet", v.responsibleVetId).param("next", v.nextDoseDueDate).param("adjusted", v.nextDoseAdjusted).update()
    }

    // ------------------------------------------------------------------ candidatos de agenda (porta ScheduleCandidateSource)

    /**
     * Última vacinação vigente de cada par (animal, vacina) com `next_dose_due_date ≤ horizonEnd` (vencidas inclusive), e as recém-superadas
     * (dose posterior registrada nos últimos 30 dias) como `satisfied` para o job fechar os alertas.
     */
    fun candidates(asOf: Instant, horizonEnd: LocalDate): List<ScheduleCandidate> =
        jdbc.sql(
            """
            SELECT v.id, v.animal_id, a.address_id, v.next_dose_due_date, vc.name AS vc_name, vc.code AS vc_code, v.vaccine_id,
                   $LEAD_DAYS_SQL AS lead_days, $NEXT_DOSE_LABEL_SQL AS next_label,
                   (SELECT max(l.created_at) FROM vaccination l WHERE l.animal_id = v.animal_id AND l.vaccine_id = v.vaccine_id
                      AND ${ClinicalSql.current("l", "vaccination", "lc_")} AND (l.event_at, l.id) > (v.event_at, v.id)) AS superseded_at
            FROM vaccination v JOIN animal a ON a.id = v.animal_id JOIN species sp ON sp.id = a.species_id JOIN vaccine vc ON vc.id = v.vaccine_id
                 LEFT JOIN vaccine_dose_protocol dp ON dp.id = v.dose_protocol_id
            WHERE a.deleted_at IS NULL AND a.status = 'ACTIVE' AND ${ClinicalSql.current("v", "vaccination")} AND v.next_dose_due_date IS NOT NULL
              AND v.next_dose_due_date <= :horizon
            """.trimIndent(),
        ).param("horizon", horizonEnd).query { rs, _ ->
            val supersededAt = rs.getObject("superseded_at", java.time.OffsetDateTime::class.java)?.toInstant()
            val lead = rs.getInt("lead_days")
            Triple(supersededAt, rs.uuid("id"), ScheduleCandidate(
                ScheduleEvent.VACCINE_NEXT_DOSE_DUE, rs.uuid("id"), rs.uuid("animal_id"), rs.uuid("address_id"), rs.localDateOrNull("next_dose_due_date"), null,
                supersededAt != null, mapOf("species.vaccineAlertLeadDays" to lead),
                mapOf("vaccineName" to rs.getString("vc_name"), "vaccineCode" to rs.getString("vc_code"), "vaccineId" to rs.uuid("vaccine_id").toString(), "doseLabel" to rs.getString("next_label")),
                vaccinationId = rs.uuid("id"),
            ))
        }.list().filter { (supersededAt, _, _) -> supersededAt == null || supersededAt >= asOf.minus(java.time.Duration.ofDays(30)) }.map { it.third }
}

class VaccinationInsert(
    val id: UUID, val userId: UUID, val sourceDevice: String, val eventAt: Instant, val recordedAt: Instant, val recordedOffline: Boolean,
    val previousVersionId: UUID?, val correctionReason: String?, val divergent: Boolean, val animalId: UUID, val addressId: UUID, val encounterId: UUID?,
    val vaccineId: UUID, val doseProtocolId: UUID?, val doseKind: String, val milkDays: Int?, val meatDays: Int?, val manufacturer: String?,
    val lotNumber: String, val lotExpiryDate: LocalDate?, val route: String?, val bodySite: String?, val responsibleVetId: UUID,
    val nextDoseDueDate: LocalDate?, val nextDoseAdjusted: Boolean,
)
