package com.carlosamaral.petlives.reports.adapter.persistence

import com.carlosamaral.petlives.shared.clinicalcommon.ClinicalSql
import com.carlosamaral.petlives.shared.persistence.instantOrNull
import com.carlosamaral.petlives.shared.persistence.sql
import com.carlosamaral.petlives.shared.persistence.uuid
import java.math.BigDecimal
import java.time.Instant
import java.time.LocalDate
import java.util.UUID
import org.springframework.jdbc.core.simple.JdbcClient
import org.springframework.stereotype.Component

/**
 * Animais (alias `a`) e, quando o recorte é por endereço, os endereços (coluna `addressSql(coluna)`) que um relatório ou o painel cobre.
 * O escopo do usuário (S-ADDR/S-TUTOR) já está dentro de [animalSql] e de [addressSql].
 */
class Selection(val animalSql: String, val params: Map<String, Any?>, val addressSql: ((String) -> String)? = null)

class SpeciesCount(val speciesId: UUID, val code: String, val namePlural: String, val count: Long)
class VetCount(val vetId: UUID, val count: Long)
class MeasurementStat(val type: String, val count: Long, val outOfRange: Long, val mean: BigDecimal?, val min: BigDecimal?, val max: BigDecimal?)
class AlertStat(val severity: String, val state: String, val ruleCode: String, val count: Long)

/**
 * Agregados somente leitura do painel (B1) e dos relatórios (G1). Módulo de composição: lê tabelas dos módulos clínicos com as mesmas
 * regras de "versão vigente" ([ClinicalSql.current]); as listas continuam vindo dos serviços donos (agenda, partos, alimentação).
 */
@Component
class ReportsRepository(private val jdbc: JdbcClient) {

    private fun params(sel: Selection, vararg extra: Pair<String, Any?>): Map<String, Any?> = LinkedHashMap(sel.params).also { it.putAll(extra) }

    /** Nome do animal, do endereço ou da empresa do recorte do relatório (o chamador já validou o escopo). */
    fun label(table: String, id: UUID): String {
        val column = when (table) { "animal", "address" -> "name"; "company" -> "COALESCE(trade_name, legal_name)"; else -> throw IllegalArgumentException("tabela sem rótulo") }
        return jdbc.sql("SELECT $column FROM $table WHERE id = :id").param("id", id).query(String::class.java).optional().orElse("")
    }

    // ------------------------------------------------------------------ animais

    /** Animais não excluídos por espécie (`activeOnly`: só `ACTIVE`; `createdBefore`: já cadastrados até o instante). */
    fun animalsBySpecies(sel: Selection, activeOnly: Boolean, createdBefore: Instant? = null): List<SpeciesCount> {
        val extra = StringBuilder()
        if (activeOnly) extra.append(" AND a.status = 'ACTIVE'")
        createdBefore?.let { extra.append(" AND a.created_at < :createdBefore") }
        return jdbc.sql(
            "SELECT sp.id, sp.code, COALESCE(sp.name_plural, sp.name) AS plural, count(*) AS n FROM animal a JOIN species sp ON sp.id = a.species_id " +
                "WHERE ${sel.animalSql}$extra GROUP BY sp.id, sp.code, plural ORDER BY n DESC, sp.code",
        ).params(params(sel, "createdBefore" to createdBefore?.sql())).query { rs, _ -> SpeciesCount(rs.uuid("id"), rs.getString("code"), rs.getString("plural"), rs.getLong("n")) }.list()
    }

    // ------------------------------------------------------------------ atendimentos

    fun encounterCount(sel: Selection, from: Instant, toExclusive: Instant): Long =
        jdbc.sql("SELECT count(*) FROM encounter e JOIN animal a ON a.id = e.animal_id WHERE e.deleted_at IS NULL AND e.started_at >= :from AND e.started_at < :to AND ${sel.animalSql}")
            .params(params(sel, "from" to from.sql(), "to" to toExclusive.sql())).query(Long::class.java).single()

    fun encountersByVet(sel: Selection, from: Instant, toExclusive: Instant): List<VetCount> =
        jdbc.sql(
            "SELECT e.vet_id, count(*) AS n FROM encounter e JOIN animal a ON a.id = e.animal_id WHERE e.deleted_at IS NULL AND e.started_at >= :from AND e.started_at < :to " +
                "AND ${sel.animalSql} GROUP BY e.vet_id ORDER BY n DESC, e.vet_id",
        ).params(params(sel, "from" to from.sql(), "to" to toExclusive.sql())).query { rs, _ -> VetCount(rs.uuid("vet_id"), rs.getLong("n")) }.list()

    // ------------------------------------------------------------------ aferições

    fun measurementStats(sel: Selection, from: Instant, toExclusive: Instant): List<MeasurementStat> =
        jdbc.sql(
            "SELECT m.type, count(*) AS n, count(*) FILTER (WHERE m.type <> 'WEIGHT' AND m.reference_status IN ('BELOW', 'ABOVE')) AS oor, avg(m.numeric_value) AS mean, " +
                "min(m.numeric_value) AS lo, max(m.numeric_value) AS hi FROM measurement m JOIN animal a ON a.id = m.animal_id " +
                "WHERE m.deleted_at IS NULL AND ${ClinicalSql.current("m", "measurement")} AND m.event_at >= :from AND m.event_at < :to AND ${sel.animalSql} " +
                "GROUP BY m.type ORDER BY m.type",
        ).params(params(sel, "from" to from.sql(), "to" to toExclusive.sql())).query { rs, _ ->
            MeasurementStat(rs.getString("type"), rs.getLong("n"), rs.getLong("oor"), rs.getBigDecimal("mean"), rs.getBigDecimal("lo"), rs.getBigDecimal("hi"))
        }.list()

    // ------------------------------------------------------------------ alertas

    /** Alertas disparados no período dos animais do recorte; os de ambiente (sem animal) só quando o recorte é por endereço. */
    fun alertStats(sel: Selection, includeEnvironment: Boolean, from: Instant, toExclusive: Instant): List<AlertStat> {
        val env = if (includeEnvironment && sel.addressSql != null) "(al.animal_id IS NULL AND ${sel.addressSql.invoke("al.address_id")})" else "FALSE"
        return jdbc.sql(
            "SELECT al.severity, al.state, al.rule_code, count(*) AS n FROM alert al LEFT JOIN animal a ON a.id = al.animal_id " +
                "WHERE al.deleted_at IS NULL AND al.triggered_at >= :from AND al.triggered_at < :to AND ((a.id IS NOT NULL AND ${sel.animalSql}) OR $env) " +
                "GROUP BY al.severity, al.state, al.rule_code",
        ).params(params(sel, "from" to from.sql(), "to" to toExclusive.sql())).query { rs, _ ->
            AlertStat(rs.getString("severity"), rs.getString("state"), rs.getString("rule_code"), rs.getLong("n"))
        }.list()
    }

    // ------------------------------------------------------------------ vacinas

    fun vaccinationsApplied(sel: Selection, from: Instant, toExclusive: Instant): Long =
        jdbc.sql(
            "SELECT count(*) FROM vaccination v JOIN animal a ON a.id = v.animal_id WHERE v.deleted_at IS NULL AND ${ClinicalSql.current("v", "vaccination")} " +
                "AND v.event_at >= :from AND v.event_at < :to AND ${sel.animalSql}",
        ).params(params(sel, "from" to from.sql(), "to" to toExclusive.sql())).query(Long::class.java).single()

    /** Última vacinação vigente de cada (animal, vacina) até o fim do período cuja próxima dose venceu antes do último dia (mesmo critério da agenda V4). */
    fun vaccinationsOverdueAt(sel: Selection, endDay: LocalDate, toExclusive: Instant): Long =
        jdbc.sql(
            "SELECT count(*) FROM vaccination v JOIN animal a ON a.id = v.animal_id WHERE v.deleted_at IS NULL AND a.status = 'ACTIVE' AND ${sel.animalSql} " +
                "AND ${ClinicalSql.current("v", "vaccination")} AND v.event_at < :to AND v.next_dose_due_date IS NOT NULL AND v.next_dose_due_date < :endDay " +
                "AND NOT EXISTS (SELECT 1 FROM vaccination l WHERE l.animal_id = v.animal_id AND l.vaccine_id = v.vaccine_id AND ${ClinicalSql.current("l", "vaccination", "lc_")} " +
                "AND l.event_at < :to AND (l.event_at, l.id) > (v.event_at, v.id))",
        ).params(params(sel, "to" to toExclusive.sql(), "endDay" to endDay)).query(Long::class.java).single()

    // ------------------------------------------------------------------ reprodução

    /** Partos vigentes no período e filhotes vivos. */
    fun births(sel: Selection, from: Instant, toExclusive: Instant): Pair<Long, Long> =
        jdbc.sql(
            "SELECT count(*) AS n, COALESCE(sum(e.offspring_alive), 0) AS alive FROM reproductive_event e JOIN animal a ON a.id = e.animal_id " +
                "WHERE e.deleted_at IS NULL AND e.type = 'BIRTH' AND ${ClinicalSql.current("e", "reproductive_event")} AND e.event_at >= :from AND e.event_at < :to AND ${sel.animalSql}",
        ).params(params(sel, "from" to from.sql(), "to" to toExclusive.sql())).query { rs, _ -> rs.getLong("n") to rs.getLong("alive") }.single()

    /** Gestações em aberto no fim: origem (cobertura, IA ou diagnóstico positivo) sem evento de estado posterior até o fim (mesma regra de Q3). */
    fun pregnanciesActiveAt(sel: Selection, toExclusive: Instant): Long =
        jdbc.sql(
            "SELECT count(*) FROM reproductive_event e JOIN animal a ON a.id = e.animal_id WHERE e.deleted_at IS NULL AND a.status = 'ACTIVE' AND a.sex = 'FEMALE' AND ${sel.animalSql} " +
                "AND ${ClinicalSql.current("e", "reproductive_event")} AND e.event_at < :to AND e.expected_birth_date IS NOT NULL " +
                "AND (e.type IN ('NATURAL_MATING', 'ARTIFICIAL_INSEMINATION') OR (e.type = 'PREGNANCY_DIAGNOSIS' AND e.diagnosis_result = 'POSITIVE')) " +
                "AND NOT EXISTS (SELECT 1 FROM reproductive_event l WHERE l.animal_id = e.animal_id AND l.type IN $STATE_TYPES AND l.deleted_at IS NULL " +
                "AND ${ClinicalSql.current("l", "reproductive_event", "lc_")} AND l.event_at < :to AND (l.event_at, l.id) > (e.event_at, e.id))",
        ).params(params(sel, "to" to toExclusive.sql())).query(Long::class.java).single()

    // ------------------------------------------------------------------ ambiente

    /** Avaliações vigentes no período e a última até o fim. Só para recortes por endereço. */
    fun environment(sel: Selection, from: Instant, toExclusive: Instant): Pair<Long, Instant?> {
        val address = sel.addressSql?.invoke("ea.address_id") ?: return 0L to null
        val base = "FROM environment_assessment ea WHERE ea.deleted_at IS NULL AND ${ClinicalSql.current("ea", "environment_assessment")} AND $address"
        val p = params(sel, "from" to from.sql(), "to" to toExclusive.sql())
        val count = jdbc.sql("SELECT count(*) $base AND ea.event_at >= :from AND ea.event_at < :to").params(p).query(Long::class.java).single()
        val last = jdbc.sql("SELECT max(ea.event_at) AS last $base AND ea.event_at < :to").params(p).query { rs, _ -> rs.instantOrNull("last") }.list().firstOrNull()
        return count to last
    }

    // ------------------------------------------------------------------ painel

    /** Última operação de sync recebida de usuários vinculados aos endereços do escopo (ADMIN sem filtro de endereço: toda a base). */
    fun lastSyncAt(addressSql: String?, addressParams: Map<String, Any?>): Instant? {
        val where = addressSql?.let { " WHERE EXISTS (SELECT 1 FROM user_address_link l WHERE l.user_id = so.user_id AND l.deleted_at IS NULL AND $it)" } ?: ""
        return jdbc.sql("SELECT max(so.received_at) AS last FROM sync_operation so$where").params(addressParams).query { rs, _ -> rs.instantOrNull("last") }.list().firstOrNull()
    }

    private companion object {
        const val STATE_TYPES = "('NATURAL_MATING','ARTIFICIAL_INSEMINATION','PREGNANCY_DIAGNOSIS','BIRTH','ABORTION','WEANING')"
    }
}
