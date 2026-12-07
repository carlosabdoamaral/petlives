package com.carlosamaral.petlives.shared.persistence

import com.carlosamaral.petlives.shared.domain.FieldError
import com.carlosamaral.petlives.shared.domain.FieldVersion
import com.carlosamaral.petlives.shared.domain.LastWriteWins
import com.carlosamaral.petlives.shared.domain.ProblemException
import com.carlosamaral.petlives.shared.domain.ProblemType
import com.carlosamaral.petlives.shared.domain.SourceDevice
import java.math.BigDecimal
import java.sql.ResultSet
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.util.UUID
import org.springframework.jdbc.core.simple.JdbcClient
import org.springframework.stereotype.Component
import tools.jackson.databind.ObjectMapper

/** Linha de cadastro carregada: `values` por nome JSON do campo (camelCase). */
class CadastroRow(
    val id: UUID,
    val version: Long,
    val fieldVersions: Map<String, FieldVersion>,
    val values: Map<String, Any?>,
    val deleted: Boolean,
)

data class PatchOutcome(val applied: Map<String, Any?>, val before: Map<String, Any?>, val newVersion: Long, val wrote: Boolean)

/**
 * Motor comum de cadastros com last-write-wins por campo (ADR-009), usado por company, address, tutor e animal.
 *
 * Fluxo do PATCH: [load] (com `FOR UPDATE`) -> [applyPatch]. Conflito (`field_versions[campo].v > baseVersion` e valor
 * diferente) responde 409 `field-conflict` sem aplicar nada. Escreve `field_versions[f].v = versão atual + 1`, que é
 * a versão que o gatilho `set_sync_columns` dará à linha. A aplicação nunca grava `version`, `server_seq` nem `server_txid`.
 */
@Component
class LwwPatcher(private val jdbc: JdbcClient, private val mapper: ObjectMapper, private val clock: Clock) {

    fun load(table: String, id: UUID, specs: List<FieldSpec>, forUpdate: Boolean = false, includeDeleted: Boolean = false, extraWhere: String? = null): CadastroRow? {
        val cols = specs.joinToString(", ") { it.column }
        val where = buildString {
            append("id = :id")
            if (!includeDeleted) append(" AND deleted_at IS NULL")
            if (extraWhere != null) append(" AND ($extraWhere)")
        }
        val sql = "SELECT version, CAST(field_versions AS text) AS fv, deleted_at IS NOT NULL AS is_deleted, $cols FROM $table WHERE $where" +
            if (forUpdate) " FOR UPDATE" else ""
        return jdbc.sql(sql).param("id", id).query { rs, _ ->
            CadastroRow(id, rs.getLong("version"), parseFieldVersions(rs.getString("fv")), readValues(rs, specs), rs.getBoolean("is_deleted"))
        }.optional().orElse(null)
    }

    fun readValues(rs: ResultSet, specs: List<FieldSpec>): Map<String, Any?> {
        val values = LinkedHashMap<String, Any?>()
        for (spec in specs) {
            values[spec.name] = when (spec.type) {
                FieldType.STRING, FieldType.ENUM -> rs.getString(spec.column)?.trimEnd()
                FieldType.BOOLEAN -> rs.getBoolean(spec.column).takeUnless { rs.wasNull() }
                FieldType.INTEGER -> rs.getInt(spec.column).takeUnless { rs.wasNull() }
                FieldType.DECIMAL -> rs.getBigDecimal(spec.column)
                FieldType.DATE -> rs.getObject(spec.column, LocalDate::class.java)
                FieldType.UUID -> rs.getObject(spec.column, UUID::class.java)
            }
        }
        return values
    }

    fun parseFieldVersions(json: String?): Map<String, FieldVersion> {
        if (json.isNullOrBlank()) return emptyMap()
        val result = LinkedHashMap<String, FieldVersion>()
        for ((name, node) in mapper.readTree(json).properties()) {
            result[name] = FieldVersion(
                node.get("v").asLong(1),
                node.get("at")?.takeIf { it.isString }?.let { Instant.parse(it.stringValue()) } ?: Instant.EPOCH,
                node.get("by")?.takeIf { it.isString }?.let { UUID.fromString(it.stringValue()) },
            )
        }
        return result
    }

    private fun fieldVersionsJson(map: Map<String, FieldVersion>): String {
        val root = mapper.createObjectNode()
        for ((name, fv) in map) {
            root.putObject(name).put("v", fv.v).put("at", fv.at.toString()).apply { if (fv.by != null) put("by", fv.by.toString()) else putNull("by") }
        }
        return mapper.writeValueAsString(root)
    }

    /** PATCH com LWW. [validate] recebe o estado resultante (valores atuais + aplicados) e pode lançar erros de regra de negócio. */
    fun applyPatch(
        table: String,
        row: CadastroRow,
        specs: List<FieldSpec>,
        changes: Map<String, Any?>,
        baseVersion: Long,
        userId: UUID?,
        device: SourceDevice,
        validate: ((Map<String, Any?>) -> Unit)? = null,
        extraSet: Map<String, Any?> = emptyMap(),
    ): PatchOutcome {
        val result = LastWriteWins.resolve(row.values, row.fieldVersions, baseVersion, changes)
        if (result.conflicts.isNotEmpty()) {
            throw ProblemException(
                ProblemType.FIELD_CONFLICT,
                "Outra pessoa alterou estes campos depois da versão que você abriu. Recarregue e envie de novo.",
                result.conflicts.map { FieldError(it.field, "FIELD_CONFLICT", "Campo alterado por outra edição.", rejectedValue = it.serverValue) },
            )
        }
        val merged = row.values + result.applied
        validate?.invoke(merged)
        if (result.applied.isEmpty() && extraSet.isEmpty()) return PatchOutcome(emptyMap(), emptyMap(), row.version, false)

        val newVersion = row.version + 1
        val now = Instant.now(clock)
        val stamped = LastWriteWins.stamp(row.fieldVersions, result.applied.keys, newVersion, now, userId)
        val byName = specs.associateBy { it.name }
        val sets = ArrayList<String>()
        val params = LinkedHashMap<String, Any?>()
        for ((name, value) in result.applied) {
            val spec = byName.getValue(name)
            sets += "${spec.column} = :p_${spec.column}"
            params["p_${spec.column}"] = value
        }
        for ((column, value) in extraSet) {
            sets += "$column = :x_$column"
            params["x_$column"] = value
        }
        sets += "field_versions = CAST(:fv AS jsonb)"
        sets += "updated_by = :by"
        sets += "source_device = :device"
        params["fv"] = fieldVersionsJson(stamped)
        params["by"] = userId
        params["device"] = device.name
        params["id"] = row.id
        params["ver"] = row.version
        val updated = jdbc.sql("UPDATE $table SET ${sets.joinToString(", ")} WHERE id = :id AND version = :ver").params(params).update()
        if (updated != 1) {
            throw ProblemException(ProblemType.VERSION_CONFLICT, "O registro foi alterado em paralelo. Recarregue e tente de novo.")
        }
        val before = result.applied.keys.associateWith { row.values[it] }
        return PatchOutcome(result.applied, before, newVersion, true)
    }

    /** INSERT de cadastro: colunas dos [specs] presentes em [values] + autoria. `version`, `server_seq`, `server_txid` ficam com o gatilho. */
    fun insert(
        table: String,
        id: UUID,
        specs: List<FieldSpec>,
        values: Map<String, Any?>,
        userId: UUID?,
        device: SourceDevice,
        extra: Map<String, Any?> = emptyMap(),
        hasFieldVersions: Boolean = true,
    ) {
        val cols = arrayListOf("id", "created_by", "updated_by", "source_device")
        val params = LinkedHashMap<String, Any?>()
        params["id"] = id
        params["created_by"] = userId
        params["updated_by"] = userId
        params["source_device"] = device.name
        for (spec in specs) {
            if (!values.containsKey(spec.name)) continue
            cols += spec.column
            params[spec.column] = values[spec.name]
        }
        for ((column, value) in extra) {
            cols += column
            params[column] = value
        }
        val sql = "INSERT INTO $table (${cols.joinToString(", ")}) VALUES (${cols.joinToString(", ") { ":$it" }})"
        jdbc.sql(sql).params(params).update()
    }

    /** Exclusão lógica (regra de ouro 7): marca `deleted_at`; o gatilho avança `version`/`server_seq` para o sync. */
    fun softDelete(table: String, id: UUID, userId: UUID?, device: SourceDevice) {
        jdbc.sql("UPDATE $table SET deleted_at = now(), updated_by = :by, source_device = :device WHERE id = :id AND deleted_at IS NULL")
            .param("by", userId).param("device", device.name).param("id", id).update()
    }

    /**
     * Criação idempotente por `id` do cliente (§1.1): mesmo id e mesmo conteúdo devolve o recurso existente (retorna `true`);
     * conteúdo diferente, registro fora do alcance de quem chama ou excluído → 409 `id-already-used`; inexistente → `false`.
     * Campos opcionais ausentes na requisição não são comparados.
     */
    fun existingForCreate(table: String, id: UUID, specs: List<FieldSpec>, values: Map<String, Any?>, visibleToCaller: () -> Boolean): Boolean {
        val row = load(table, id, specs, includeDeleted = true) ?: return false
        val same = !row.deleted && values.all { (name, value) -> LastWriteWins.sameValue(row.values[name], value) }
        if (!same || !visibleToCaller()) {
            throw ProblemException(ProblemType.ID_ALREADY_USED, "Este identificador já foi usado por outro registro.")
        }
        return true
    }
}
