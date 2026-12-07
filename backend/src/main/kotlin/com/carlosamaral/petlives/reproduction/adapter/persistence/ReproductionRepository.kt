package com.carlosamaral.petlives.reproduction.adapter.persistence

import com.carlosamaral.petlives.reproduction.domain.LactationConfig
import com.carlosamaral.petlives.shared.clinicalcommon.ClinicalAnimalRef
import com.carlosamaral.petlives.shared.clinicalcommon.ClinicalMeta
import com.carlosamaral.petlives.shared.clinicalcommon.ClinicalSql
import com.carlosamaral.petlives.shared.clinicalcommon.clinicalMeta
import com.carlosamaral.petlives.shared.domain.Page
import com.carlosamaral.petlives.shared.domain.PageRequest
import com.carlosamaral.petlives.shared.integration.ScheduleCandidate
import com.carlosamaral.petlives.shared.integration.ScheduleEvent
import com.carlosamaral.petlives.shared.persistence.KeysetPaginator
import com.carlosamaral.petlives.shared.persistence.SortSpec
import com.carlosamaral.petlives.shared.persistence.instant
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

class RepRow(
    val id: UUID, val version: Long, val serverSeq: Long, val animalId: UUID, val addressId: UUID, val encounterId: UUID?, val type: String,
    val sireAnimalId: UUID?, val sireExternalName: String?, val sireExternalRegistry: String?, val semenCode: String?, val technicianName: String?,
    val diagnosisMethod: String?, val diagnosisResult: String?, val gestationalAgeDays: Int?, val expectedBirthDate: LocalDate?,
    val gestationReferenceId: UUID?, val birthType: String?, val offspringTotal: Int?, val offspringAlive: Int?, val offspringStillborn: Int?, val note: String?,
    val previousVersionId: UUID?, val correctionReason: String?, val divergent: Boolean, val rejectedByConflictId: UUID?, val corrected: Boolean,
    val meta: ClinicalMeta,
)

class GestationRef(
    val id: UUID, val meanDays: Int, val alertDaysBefore: Int?, val overdueAfterDays: Int?, val postpartumDays: Int?,
)

/** Evento de estado vigente com os dados da referência de gestação gravada nele. */
class StateRow(
    val id: UUID, val type: String, val diagnosisResult: String?, val eventAt: Instant, val expectedBirthDate: LocalDate?,
    val meanDays: Int?, val postpartumDays: Int?, val offspringAlive: Int? = null,
)

class SireInfo(val id: UUID, val sex: String, val speciesId: UUID, val addressId: UUID)

class ExpectedRow(
    val eventId: UUID, val animalId: UUID, val addressId: UUID, val addressName: String, val companyId: UUID, val expectedBirthDate: LocalDate,
    val type: String, val meanDays: Int,
)

class RepInsert(
    val id: UUID, val userId: UUID, val sourceDevice: String, val eventAt: Instant, val recordedAt: Instant, val recordedOffline: Boolean,
    val previousVersionId: UUID?, val correctionReason: String?, val divergent: Boolean, val animalId: UUID, val addressId: UUID, val encounterId: UUID?,
    val type: String, val sireAnimalId: UUID?, val sireExternalName: String?, val sireExternalRegistry: String?, val semenCode: String?,
    val technicianName: String?, val diagnosisMethod: String?, val diagnosisResult: String?, val gestationalAgeDays: Int?, val expectedBirthDate: LocalDate?,
    val gestationReferenceId: UUID?, val birthType: String?, val offspringTotal: Int?, val offspringAlive: Int?, val offspringStillborn: Int?, val note: String?,
)

class OffspringInsert(
    val id: UUID, val userId: UUID, val sourceDevice: String, val name: String, val speciesId: UUID, val sex: String, val birthDate: LocalDate,
    val coatColorId: UUID?, val markings: String?, val tutorId: UUID?, val addressId: UUID, val motherId: UUID, val fatherId: UUID?,
    val fatherExternalName: String?, val fatherExternalRegistry: String?, val birthEventId: UUID,
)

private const val STATE_TYPES = "('NATURAL_MATING','ARTIFICIAL_INSEMINATION','PREGNANCY_DIAGNOSIS','BIRTH','ABORTION','WEANING')"

@Component
class ReproductionRepository(private val jdbc: JdbcClient, private val paginator: KeysetPaginator, private val scope: ScopeService) {

    private val select = """
        e.id, e.version, e.server_seq, e.animal_id, e.address_id, e.encounter_id, e.type, e.sire_animal_id, e.sire_external_name, e.sire_external_registry,
        e.semen_code, e.technician_name, e.diagnosis_method, e.diagnosis_result, e.gestational_age_days, e.expected_birth_date, e.gestation_reference_id,
        e.birth_type, e.offspring_total, e.offspring_alive, e.offspring_stillborn, e.note, e.previous_version_id, e.correction_reason,
        e.divergent_correction, e.rejected_by_conflict_id,
        EXISTS (SELECT 1 FROM reproductive_event c WHERE c.previous_version_id = e.id AND c.rejected_by_conflict_id IS NULL) AS corrected,
        e.created_by, e.event_at, e.recorded_at, e.created_at, e.source_device, e.recorded_offline
    """.trimIndent()

    private val joins = "FROM reproductive_event e JOIN animal a ON a.id = e.animal_id"

    private fun map(rs: java.sql.ResultSet) = RepRow(
        rs.uuid("id"), rs.getLong("version"), rs.getLong("server_seq"), rs.uuid("animal_id"), rs.uuid("address_id"), rs.uuidOrNull("encounter_id"),
        rs.getString("type"), rs.uuidOrNull("sire_animal_id"), rs.getString("sire_external_name"), rs.getString("sire_external_registry"),
        rs.getString("semen_code"), rs.getString("technician_name"), rs.getString("diagnosis_method"), rs.getString("diagnosis_result"),
        rs.intOrNull("gestational_age_days"), rs.localDateOrNull("expected_birth_date"), rs.uuidOrNull("gestation_reference_id"), rs.getString("birth_type"),
        rs.intOrNull("offspring_total"), rs.intOrNull("offspring_alive"), rs.intOrNull("offspring_stillborn"), rs.getString("note"),
        rs.uuidOrNull("previous_version_id"), rs.getString("correction_reason"), rs.getBoolean("divergent_correction"),
        rs.uuidOrNull("rejected_by_conflict_id"), rs.getBoolean("corrected"), rs.clinicalMeta(),
    )

    fun find(id: UUID): RepRow? {
        val scoped = scope.animalFilter("a")
        return jdbc.sql("SELECT $select $joins WHERE e.id = :id AND a.deleted_at IS NULL AND ${scoped.sql}").param("id", id).params(scoped.params)
            .query { rs, _ -> map(rs) }.optional().orElse(null)
    }

    fun findUnscoped(id: UUID): RepRow? =
        jdbc.sql("SELECT $select $joins WHERE e.id = :id").param("id", id).query { rs, _ -> map(rs) }.optional().orElse(null)

    /** Linhas por id (qualquer versão), sem escopo: o chamador já validou o acesso (linha do tempo). */
    fun findAllUnscoped(ids: Collection<UUID>): List<RepRow> =
        if (ids.isEmpty()) emptyList()
        else jdbc.sql("SELECT $select $joins WHERE e.id IN (:ids)").param("ids", ids.toSet()).query { rs, _ -> map(rs) }.list()

    /** Q2: versões vigentes do animal, mais recentes primeiro (o chamador já validou o escopo do animal). */
    fun eventsOf(animalId: UUID): List<RepRow> =
        jdbc.sql("SELECT $select $joins WHERE e.animal_id = :a AND ${ClinicalSql.current("e", "reproductive_event")} ORDER BY e.event_at DESC, e.id DESC")
            .param("a", animalId).query { rs, _ -> map(rs) }.list()

    fun changesSince(cursor: Long, limit: Int): List<RepRow> {
        val scoped = scope.animalFilter("a")
        return jdbc.sql("SELECT $select $joins WHERE e.server_seq > :cursor AND e.${ClinicalSql.PULL_SAFE} AND ${scoped.sql} ORDER BY e.server_seq LIMIT :limit")
            .param("cursor", cursor).param("limit", limit).params(scoped.params).query { rs, _ -> map(rs) }.list()
    }

    // ------------------------------------------------------------------ estado derivado e referência de gestação

    /** Evento de estado vigente mais recente do animal (opcionalmente anterior a [before] e diferente de [exclude]). */
    fun latestState(animalId: UUID, before: Instant? = null, exclude: UUID? = null): StateRow? {
        val where = StringBuilder("e.animal_id = :a AND e.type IN $STATE_TYPES AND ${ClinicalSql.current("e", "reproductive_event")}")
        if (before != null) where.append(" AND e.event_at < :before")
        if (exclude != null) where.append(" AND e.id <> :exclude")
        var q = jdbc.sql(
            """
            SELECT e.id, e.type, e.diagnosis_result, e.event_at, e.expected_birth_date, e.offspring_alive, g.mean_days, g.postpartum_days
            FROM reproductive_event e LEFT JOIN gestation_reference g ON g.id = e.gestation_reference_id
            WHERE $where ORDER BY e.event_at DESC, e.id DESC LIMIT 1
            """.trimIndent(),
        ).param("a", animalId)
        if (before != null) q = q.param("before", before.sql())
        if (exclude != null) q = q.param("exclude", exclude)
        return q.query { rs, _ ->
            StateRow(rs.uuid("id"), rs.getString("type"), rs.getString("diagnosis_result"), rs.instant("event_at"), rs.localDateOrNull("expected_birth_date"), rs.intOrNull("mean_days"), rs.intOrNull("postpartum_days"), rs.intOrNull("offspring_alive"))
        }.optional().orElse(null)
    }

    /**
     * Janelas de pós-parto/lactação da referência de gestação ATIVA da espécie/raça do animal (REV-07: ler da referência vigente,
     * não da gravada no evento) e se a espécie exige crias vivas (`clinical_setting` LACTATION_REQUIRES_OFFSPRING).
     */
    fun lactationConfig(animalId: UUID): LactationConfig? =
        jdbc.sql(
            """
            SELECT g.postpartum_days, g.lactation_max_days,
                   EXISTS (SELECT 1 FROM clinical_setting s WHERE s.code = 'LACTATION_REQUIRES_OFFSPRING' AND s.active
                           AND jsonb_exists(s.value -> 'speciesCodes', sp.code)) AS requires_offspring
            FROM animal a JOIN species sp ON sp.id = a.species_id
            LEFT JOIN gestation_reference g ON g.species_id = a.species_id AND g.active AND g.deleted_at IS NULL AND (g.breed_id IS NULL OR g.breed_id = a.breed_id)
            WHERE a.id = :a ORDER BY (g.breed_id IS NULL), g.rule_version DESC LIMIT 1
            """.trimIndent(),
        ).param("a", animalId)
            .query { rs, _ -> LactationConfig(rs.intOrNull("postpartum_days"), rs.intOrNull("lactation_max_days"), rs.getBoolean("requires_offspring")) }
            .optional().orElse(null)

    /** Referência de gestação ativa: da raça quando existe, senão a da espécie. */
    fun gestationReference(speciesId: UUID, breedId: UUID?): GestationRef? =
        jdbc.sql(
            """
            SELECT id, mean_days, alert_days_before, overdue_after_days, postpartum_days FROM gestation_reference
            WHERE species_id = :s AND active AND deleted_at IS NULL AND (breed_id IS NULL OR breed_id = :b)
            ORDER BY (breed_id IS NULL), rule_version DESC LIMIT 1
            """.trimIndent(),
        ).param("s", speciesId).param("b", breedId)
            .query { rs, _ -> GestationRef(rs.uuid("id"), rs.getInt("mean_days"), rs.intOrNull("alert_days_before"), rs.intOrNull("overdue_after_days"), rs.intOrNull("postpartum_days")) }
            .optional().orElse(null)

    fun breedIdOf(animalId: UUID): UUID? =
        jdbc.sql("SELECT breed_id FROM animal WHERE id = :id").param("id", animalId).query { rs, _ -> rs.uuidOrNull("breed_id") }.optional().orElse(null)

    fun sire(id: UUID): SireInfo? =
        jdbc.sql("SELECT id, sex, species_id, address_id FROM animal WHERE id = :id AND deleted_at IS NULL").param("id", id)
            .query { rs, _ -> SireInfo(rs.uuid("id"), rs.getString("sex"), rs.uuid("species_id"), rs.uuid("address_id")) }.optional().orElse(null)

    fun coatColorBelongsToSpecies(coatColorId: UUID, speciesId: UUID): Boolean =
        jdbc.sql("SELECT EXISTS (SELECT 1 FROM coat_color WHERE id = :c AND species_id = :s AND deleted_at IS NULL)").param("c", coatColorId).param("s", speciesId)
            .query(Boolean::class.java).single()

    fun animalExists(id: UUID): Boolean = jdbc.sql("SELECT EXISTS (SELECT 1 FROM animal WHERE id = :id)").param("id", id).query(Boolean::class.java).single()

    fun insert(v: RepInsert) {
        jdbc.sql(
            """
            INSERT INTO reproductive_event (id, created_by, updated_by, source_device, event_at, recorded_at, recorded_offline, previous_version_id, correction_reason,
                divergent_correction, animal_id, address_id, encounter_id, type, sire_animal_id, sire_external_name, sire_external_registry, semen_code,
                technician_name, diagnosis_method, diagnosis_result, gestational_age_days, expected_birth_date, gestation_reference_id, birth_type,
                offspring_total, offspring_alive, offspring_stillborn, note)
            VALUES (:id, :u, :u, :dev, :eventAt, :recordedAt, :offline, :prev, :reason, :div, :animal, :address, :encounter, :type, :sire, :sireName, :sireReg,
                :semen, :tech, :method, :result, :gestAge, :expected, :gestRef, :birthType, :total, :alive, :still, :note)
            """.trimIndent(),
        ).param("id", v.id).param("u", v.userId).param("dev", v.sourceDevice).param("eventAt", v.eventAt.sql()).param("recordedAt", v.recordedAt.sql())
            .param("offline", v.recordedOffline).param("prev", v.previousVersionId).param("reason", v.correctionReason).param("div", v.divergent)
            .param("animal", v.animalId).param("address", v.addressId).param("encounter", v.encounterId).param("type", v.type)
            .param("sire", v.sireAnimalId).param("sireName", v.sireExternalName).param("sireReg", v.sireExternalRegistry).param("semen", v.semenCode)
            .param("tech", v.technicianName).param("method", v.diagnosisMethod).param("result", v.diagnosisResult).param("gestAge", v.gestationalAgeDays)
            .param("expected", v.expectedBirthDate).param("gestRef", v.gestationReferenceId).param("birthType", v.birthType)
            .param("total", v.offspringTotal).param("alive", v.offspringAlive).param("still", v.offspringStillborn).param("note", v.note).update()
    }

    /** Cria a cria como `animal` (registry) na mesma transação do parto. Colunas de LWW (`field_versions`) ficam no padrão. */
    fun insertOffspring(o: OffspringInsert) {
        jdbc.sql(
            """
            INSERT INTO animal (id, created_by, updated_by, source_device, name, species_id, breed_kind, sex, birth_date, birth_date_estimated, coat_color_id,
                markings_description, tutor_id, address_id, mother_id, father_id, father_external_name, father_external_registry, birth_event_id, status)
            VALUES (:id, :u, :u, :dev, :name, :species, 'UNDEFINED', :sex, :birth, false, :coat, :markings, :tutor, :address, :mother, :father, :fatherName,
                :fatherReg, :event, 'ACTIVE')
            """.trimIndent(),
        ).param("id", o.id).param("u", o.userId).param("dev", o.sourceDevice).param("name", o.name).param("species", o.speciesId).param("sex", o.sex)
            .param("birth", o.birthDate).param("coat", o.coatColorId).param("markings", o.markings).param("tutor", o.tutorId).param("address", o.addressId)
            .param("mother", o.motherId).param("father", o.fatherId).param("fatherName", o.fatherExternalName).param("fatherReg", o.fatherExternalRegistry)
            .param("event", o.birthEventId).update()
    }

    /** Crias de cada evento (inclui as ligadas a versões anteriores da mesma cadeia de correções). */
    fun offspringOf(eventIds: Collection<UUID>): Map<UUID, List<ClinicalAnimalRef>> {
        if (eventIds.isEmpty()) return emptyMap()
        val result = LinkedHashMap<UUID, MutableList<ClinicalAnimalRef>>()
        jdbc.sql(
            """
            WITH RECURSIVE chain (root, id, prev) AS (
                SELECT id, id, previous_version_id FROM reproductive_event WHERE id IN (:ids)
                UNION ALL
                SELECT c.root, e.id, e.previous_version_id FROM reproductive_event e JOIN chain c ON c.prev = e.id
            )
            SELECT c.root, a.id, a.name, sp.code, sp.name AS sp_name FROM chain c JOIN animal a ON a.birth_event_id = c.id JOIN species sp ON sp.id = a.species_id
            WHERE a.deleted_at IS NULL ORDER BY a.created_at, a.id
            """.trimIndent(),
        ).param("ids", eventIds.toSet()).query { rs, _ ->
            result.getOrPut(rs.uuid("root")) { mutableListOf() }.add(ClinicalAnimalRef(rs.uuid("id"), rs.getString("name"), rs.getString("code"), rs.getString("sp_name")))
        }.list()
        return result
    }

    // ------------------------------------------------------------------ Q3: partos previstos

    private val expectedFrom = """
        FROM reproductive_event e JOIN animal a ON a.id = e.animal_id JOIN address ad ON ad.id = a.address_id
        JOIN gestation_reference g ON g.id = e.gestation_reference_id
    """.trimIndent()

    private val expectedSelect = "e.id, e.animal_id, a.address_id, ad.name AS address_name, ad.company_id, e.expected_birth_date, e.type, g.mean_days"

    /** Condição "evento é a origem do estado BRED/PREGNANT vigente": cobertura/IA ou diagnóstico positivo, sem estado posterior. */
    private val openPregnancy = """
        e.expected_birth_date IS NOT NULL AND (e.type IN ('NATURAL_MATING','ARTIFICIAL_INSEMINATION') OR (e.type = 'PREGNANCY_DIAGNOSIS' AND e.diagnosis_result = 'POSITIVE'))
        AND NOT EXISTS (SELECT 1 FROM reproductive_event l WHERE l.animal_id = e.animal_id AND l.type IN $STATE_TYPES AND ${ClinicalSql.current("l", "reproductive_event", "lc_")}
                        AND (l.event_at, l.id) > (e.event_at, e.id))
    """.trimIndent()

    fun expectedBirths(addressId: UUID?, speciesId: UUID?, today: LocalDate, horizonDays: Int, request: PageRequest): Page<ExpectedRow> {
        val scoped = scope.animalFilter("a")
        val where = StringBuilder(
            "WHERE a.deleted_at IS NULL AND a.status = 'ACTIVE' AND a.sex = 'FEMALE' AND ${scoped.sql} AND ${ClinicalSql.current("e", "reproductive_event")} " +
                "AND $openPregnancy AND e.expected_birth_date <= CAST(:today AS date) + :horizon",
        )
        val params = LinkedHashMap<String, Any?>(scoped.params)
        params["today"] = today; params["horizon"] = horizonDays
        addressId?.let { where.append(" AND a.address_id = :addressId"); params["addressId"] = it }
        speciesId?.let { where.append(" AND a.species_id = :speciesId"); params["speciesId"] = it }
        val sorts = listOf(SortSpec("expectedBirthDate", "e.expected_birth_date", sqlType = "date"))
        return paginator.page(expectedSelect, "$expectedFrom $where", params, sorts, request, idExpr = "e.id") { rs, _ ->
            ExpectedRow(
                rs.uuid("id"), rs.uuid("animal_id"), rs.uuid("address_id"), rs.getString("address_name"), rs.uuid("company_id"),
                rs.localDateOrNull("expected_birth_date")!!, rs.getString("type"), rs.getInt("mean_days"),
            )
        }
    }

    // ------------------------------------------------------------------ candidatos de agenda (porta ScheduleCandidateSource)

    /**
     * Origem de cada gravidez prevista (cobertura/IA/diagnóstico positivo vigente com data prevista) com data até `horizonEnd` (vencidas inclusive).
     * Os atendidos recentemente (evento de estado posterior registrado nos últimos 30 dias: parto, aborto, diagnóstico negativo ou nova origem)
     * saem como `satisfied` para o job fechar os alertas.
     */
    fun candidates(asOf: Instant, horizonEnd: LocalDate): List<ScheduleCandidate> =
        jdbc.sql(
            """
            SELECT e.id, e.animal_id, a.address_id, e.expected_birth_date, g.alert_days_before, g.overdue_after_days,
                   (SELECT min(l.created_at) FROM reproductive_event l WHERE l.animal_id = e.animal_id AND l.type IN $STATE_TYPES
                      AND ${ClinicalSql.current("l", "reproductive_event", "lc_")} AND (l.event_at, l.id) > (e.event_at, e.id)) AS superseded_at
            FROM reproductive_event e JOIN animal a ON a.id = e.animal_id LEFT JOIN gestation_reference g ON g.id = e.gestation_reference_id
            WHERE a.deleted_at IS NULL AND a.status = 'ACTIVE' AND a.sex = 'FEMALE' AND ${ClinicalSql.current("e", "reproductive_event")}
              AND e.expected_birth_date IS NOT NULL AND e.expected_birth_date <= :horizon
              AND (e.type IN ('NATURAL_MATING','ARTIFICIAL_INSEMINATION') OR (e.type = 'PREGNANCY_DIAGNOSIS' AND e.diagnosis_result = 'POSITIVE'))
            """.trimIndent(),
        ).param("horizon", horizonEnd).query { rs, _ ->
            val supersededAt = rs.getObject("superseded_at", java.time.OffsetDateTime::class.java)?.toInstant()
            val values = LinkedHashMap<String, Number>()
            rs.intOrNull("alert_days_before")?.let { values["gestation.alertDaysBefore"] = it }
            rs.intOrNull("overdue_after_days")?.let { values["gestation.overdueAfterDays"] = it }
            supersededAt to ScheduleCandidate(
                ScheduleEvent.EXPECTED_PARTURITION, rs.uuid("id"), rs.uuid("animal_id"), rs.uuid("address_id"), rs.localDateOrNull("expected_birth_date"), null,
                supersededAt != null, values, emptyMap(), reproductiveEventId = rs.uuid("id"),
            )
        }.list().filter { (supersededAt, _) -> supersededAt == null || supersededAt >= asOf.minus(java.time.Duration.ofDays(30)) }.map { it.second }
}
