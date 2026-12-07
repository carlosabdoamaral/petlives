package com.carlosamaral.petlives.reports.application

import com.carlosamaral.petlives.reports.domain.Csv
import com.carlosamaral.petlives.shared.audit.AuditAction
import com.carlosamaral.petlives.shared.audit.AuditWriter
import com.carlosamaral.petlives.shared.clinicalcommon.ClinicalGuard
import com.carlosamaral.petlives.shared.clinicalcommon.parseDateParam
import com.carlosamaral.petlives.shared.domain.Problems
import com.carlosamaral.petlives.shared.persistence.sql
import com.carlosamaral.petlives.shared.security.ScopeService
import java.time.LocalDate
import java.time.OffsetDateTime
import java.util.UUID
import org.springframework.jdbc.core.simple.JdbcClient
import org.springframework.stereotype.Service

class CsvExport(val fileName: String, val content: ByteArray)

/** Consulta de uma exportação: colunas pt-BR, `select` na mesma ordem e tabela base (alias `x`; `al` nos alertas). */
private class ExportSpec(val headers: List<String>, val select: String, val from: String, val eventColumn: String)

private val VERSION_HEADERS = listOf("id", "versao_anterior_id", "motivo_correcao", "situacao_versao", "correcao_divergente", "animal_id", "animal", "especie", "endereco")
private val TRAILER_HEADERS = listOf("autor", "perfil_autor", "origem", "data_evento", "data_registro")

private fun versionSelect(table: String) =
    "x.id, x.previous_version_id, x.correction_reason, " +
        "CASE WHEN x.rejected_by_conflict_id IS NOT NULL THEN 'PRETERIDA' WHEN EXISTS (SELECT 1 FROM $table k WHERE k.previous_version_id = x.id AND k.rejected_by_conflict_id IS NULL) " +
        "THEN 'SUBSTITUIDA' ELSE 'VIGENTE' END AS situacao_versao, x.divergent_correction, a.id AS animal_id, a.name AS animal, sp.name AS especie, ad.name AS endereco"

/** Nome do autor nunca sai para autor com perfil TUTOR (regra de ouro 2 e 9: sem dado pessoal de tutor na exportação). */
private const val TRAILER_SELECT = "CASE WHEN au.profile = 'TUTOR' THEN NULL ELSE au.name END AS autor, au.profile AS perfil_autor, x.source_device AS origem, x.event_at, x.recorded_at"

private const val VERSIONED_JOINS =
    "JOIN animal a ON a.id = x.animal_id JOIN species sp ON sp.id = a.species_id JOIN address ad ON ad.id = a.address_id LEFT JOIN app_user au ON au.id = x.created_by"

private val SPECS: Map<String, ExportSpec> = mapOf(
    "MEASUREMENTS" to ExportSpec(
        VERSION_HEADERS + listOf("atendimento_id", "tipo", "valor", "unidade", "metodo", "contexto", "situacao_referencia", "faixa_etaria") + TRAILER_HEADERS,
        "${versionSelect("measurement")}, x.encounter_id, x.type, x.numeric_value, x.unit, x.method, x.context, x.reference_status, x.age_group, $TRAILER_SELECT",
        "FROM measurement x $VERSIONED_JOINS", "x.event_at",
    ),
    "VACCINATIONS" to ExportSpec(
        VERSION_HEADERS + listOf("vacina", "tipo_dose", "numero_dose", "fabricante", "lote", "validade_lote", "via", "local_aplicacao", "carencia_leite_dias", "carencia_carne_dias", "proxima_dose", "veterinario_responsavel") + TRAILER_HEADERS,
        "${versionSelect("vaccination")}, vc.name AS vacina, x.dose_kind, dp.dose_number, x.manufacturer, x.lot_number, x.lot_expiry_date, x.route, x.body_site, " +
            "x.milk_withdrawal_days, x.meat_withdrawal_days, x.next_dose_due_date, rv.name AS veterinario_responsavel, $TRAILER_SELECT",
        "FROM vaccination x $VERSIONED_JOINS JOIN vaccine vc ON vc.id = x.vaccine_id LEFT JOIN vaccine_dose_protocol dp ON dp.id = x.dose_protocol_id LEFT JOIN app_user rv ON rv.id = x.responsible_vet_id",
        "x.event_at",
    ),
    "REPRODUCTIVE_EVENTS" to ExportSpec(
        VERSION_HEADERS + listOf("tipo", "reprodutor", "metodo_diagnostico", "resultado_diagnostico", "idade_gestacional_dias", "data_prevista_parto", "tipo_parto", "filhotes_total", "filhotes_vivos", "natimortos") + TRAILER_HEADERS,
        "${versionSelect("reproductive_event")}, x.type, COALESCE(sire.name, x.sire_external_name) AS reprodutor, x.diagnosis_method, x.diagnosis_result, x.gestational_age_days, " +
            "x.expected_birth_date, x.birth_type, x.offspring_total, x.offspring_alive, x.offspring_stillborn, $TRAILER_SELECT",
        "FROM reproductive_event x $VERSIONED_JOINS LEFT JOIN animal sire ON sire.id = x.sire_animal_id", "x.event_at",
    ),
    "FEEDING_EXECUTIONS" to ExportSpec(
        VERSION_HEADERS + listOf("item_plano_id", "alimento", "horario_previsto", "situacao", "quantidade_prevista", "quantidade_real", "unidade", "motivo_nao_realizado") + TRAILER_HEADERS,
        "${versionSelect("feeding_execution")}, x.plan_item_id, f.name AS alimento, x.scheduled_at, x.status, i.quantity, x.actual_quantity, i.unit, x.not_done_reason, $TRAILER_SELECT",
        "FROM feeding_execution x $VERSIONED_JOINS JOIN feeding_plan_item i ON i.id = x.plan_item_id JOIN food f ON f.id = i.food_id", "x.event_at",
    ),
)

private val ALERT_HEADERS = listOf(
    "id", "regra", "severidade", "estado", "tipo", "animal_id", "animal", "especie", "endereco", "tipo_afericao", "valor_observado", "unidade", "resumo",
    "disparado_em", "reconhecido_em", "resolvido_em", "dispensado_em", "motivo_dispensa",
)

/**
 * G2: exportação CSV dos registros clínicos (contratos §8.4). ADMIN exporta tudo; VET só o que ele próprio criou (§4.1); TUTOR só os
 * próprios animais (S-TUTOR) e sem alertas. Traz todas as versões (com `versao_anterior_id`, `motivo_correcao` e `situacao_versao`),
 * nunca dado pessoal de tutor nem texto livre (observações, notas), e grava `audit_log` `EXPORT`.
 */
@Service
class ClinicalExportService(
    private val jdbc: JdbcClient,
    private val scope: ScopeService,
    private val guard: ClinicalGuard,
    private val audit: AuditWriter,
) {
    fun export(format: String?, kind: String?, addressId: UUID?, animalId: UUID?, from: String?, to: String?): CsvExport {
        if (format != null && !format.equals("csv", ignoreCase = true)) throw Problems.validation("format", "INVALID_VALUE", "Só há csv no MVP.")
        val key = kind?.trim()?.uppercase()
        if (key == null) throw Problems.validation("kind", "REQUIRED", "Informe o tipo de registro.")
        if (key != "ALERTS" && key !in SPECS) throw Problems.validation("kind", "INVALID_VALUE", "Use ${(SPECS.keys + "ALERTS").joinToString(", ")}.")
        val fromDay = parseDateParam("from", from)
        val toDay = parseDateParam("to", to)
        if (fromDay != null && toDay != null && toDay.isBefore(fromDay)) throw Problems.validation("to", "OUT_OF_RANGE", "O fim não pode ser anterior ao início.")
        val user = scope.current()
        if (user.isTutor && key == "ALERTS") throw Problems.forbidden()
        animalId?.let { scope.requireAnimal(it) }
        addressId?.let { scope.requireAddress(it) }

        val rows = if (key == "ALERTS") alerts(addressId, animalId, fromDay, toDay) else versioned(SPECS.getValue(key), addressId, animalId, fromDay, toDay)
        val headers = if (key == "ALERTS") ALERT_HEADERS else SPECS.getValue(key).headers
        val text = Csv.document(headers, rows, guard.zone)

        audit.record(
            AuditAction.EXPORT, "clinical_records", null, addressId = addressId,
            metadata = mapOf("kind" to key, "rows" to rows.size, "animalId" to animalId?.toString(), "from" to fromDay?.toString(), "to" to toDay?.toString()),
        )
        return CsvExport("registros-clinicos-${key.lowercase().replace('_', '-')}-${guard.today()}.csv", text.toByteArray(Charsets.UTF_8))
    }

    private fun bounds(column: String, from: LocalDate?, to: LocalDate?, where: StringBuilder, params: MutableMap<String, Any?>) {
        from?.let { where.append(" AND $column >= :expFrom"); params["expFrom"] = it.atStartOfDay(guard.zone).toInstant().sql() }
        to?.let { where.append(" AND $column < :expTo"); params["expTo"] = it.plusDays(1).atStartOfDay(guard.zone).toInstant().sql() }
    }

    private fun versioned(spec: ExportSpec, addressId: UUID?, animalId: UUID?, from: LocalDate?, to: LocalDate?): List<List<Any?>> {
        val animalScope = scope.animalFilter("a")
        val where = StringBuilder("WHERE a.deleted_at IS NULL AND ${animalScope.sql}")
        val params = LinkedHashMap<String, Any?>(animalScope.params)
        addressId?.let { where.append(" AND a.address_id = :expAddress"); params["expAddress"] = it }
        animalId?.let { where.append(" AND a.id = :expAnimal"); params["expAnimal"] = it }
        if (scope.isVet()) { where.append(" AND x.created_by = :expMe"); params["expMe"] = scope.current().id }
        bounds(spec.eventColumn, from, to, where, params)
        return fetch("SELECT ${spec.select} ${spec.from} $where ORDER BY ${spec.eventColumn}, x.id", params)
    }

    /**
     * Alertas do escopo, como a central L2. O VET só recebe os que nasceram de registro dele (aferição, vacinação ou evento reprodutivo que
     * ele criou, ou atendimento dele); alertas de ambiente e de alimentação ficam de fora (não são registro criado por ele).
     */
    private fun alerts(addressId: UUID?, animalId: UUID?, from: LocalDate?, to: LocalDate?): List<List<Any?>> {
        val animalScope = scope.animalFilter("a")
        val addressScope = scope.addressFilter("al.address_id")
        val where = StringBuilder("WHERE al.deleted_at IS NULL AND ((a.id IS NOT NULL AND a.deleted_at IS NULL AND ${animalScope.sql}) OR (al.animal_id IS NULL AND ${addressScope.sql}))")
        val params = LinkedHashMap<String, Any?>(animalScope.params + addressScope.params)
        addressId?.let { where.append(" AND COALESCE(a.address_id, al.address_id) = :expAddress"); params["expAddress"] = it }
        animalId?.let { where.append(" AND al.animal_id = :expAnimal"); params["expAnimal"] = it }
        if (scope.isVet()) {
            where.append(
                " AND (EXISTS (SELECT 1 FROM measurement s WHERE s.id = al.measurement_id AND s.created_by = :expMe) " +
                    "OR EXISTS (SELECT 1 FROM vaccination s WHERE s.id = al.vaccination_id AND s.created_by = :expMe) " +
                    "OR EXISTS (SELECT 1 FROM reproductive_event s WHERE s.id = al.reproductive_event_id AND s.created_by = :expMe) " +
                    "OR EXISTS (SELECT 1 FROM encounter s WHERE s.id = al.encounter_id AND s.vet_id = :expMe))",
            )
            params["expMe"] = scope.current().id
        }
        bounds("al.triggered_at", from, to, where, params)
        return fetch(
            "SELECT al.id, al.rule_code, al.severity, al.state, al.type, a.id AS animal_id, a.name AS animal, sp.name AS especie, ad.name AS endereco, al.measurement_type, " +
                "al.observed_value, al.unit, al.summary, al.triggered_at, al.acknowledged_at, al.resolved_at, al.dismissed_at, dr.label AS motivo_dispensa " +
                "FROM alert al LEFT JOIN animal a ON a.id = al.animal_id LEFT JOIN species sp ON sp.id = a.species_id " +
                "JOIN address ad ON ad.id = COALESCE(a.address_id, al.address_id) LEFT JOIN dismiss_reason dr ON dr.id = al.dismiss_reason_id " +
                "$where ORDER BY al.triggered_at, al.id",
            params,
        )
    }

    private fun fetch(sql: String, params: Map<String, Any?>): List<List<Any?>> =
        jdbc.sql(sql).params(params).query { rs, _ ->
            List(rs.metaData.columnCount) { i ->
                when (val v = rs.getObject(i + 1)) {
                    is OffsetDateTime -> v.toInstant()
                    is java.sql.Timestamp -> v.toInstant()
                    is java.sql.Date -> v.toLocalDate()
                    is UUID -> v.toString()
                    else -> v
                }
            }
        }.list()
}
