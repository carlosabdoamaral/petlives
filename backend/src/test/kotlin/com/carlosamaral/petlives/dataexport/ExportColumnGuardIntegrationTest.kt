package com.carlosamaral.petlives.dataexport

import com.carlosamaral.petlives.dataexport.domain.ExportRules
import com.carlosamaral.petlives.support.AbstractIntegrationTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * Trava de LGPD da exportação (revisão de segurança, achado 1): toda coluna de texto livre em potencial de uma tabela
 * exportada (`text`, `varchar(>=100)` ou sem limite, `json`/`jsonb`, arrays de texto) precisa estar na lista de removidas
 * (`DROPPED_EVERYWHERE` ou `drop` da tabela), ser pseudonimizada ou constar na lista de permitidas abaixo COM justificativa.
 * Coluna nova com texto que ninguém classificou derruba este teste: é o ponto em que se decide se ela pode sair.
 */
class ExportColumnGuardIntegrationTest : AbstractIntegrationTest() {

    /** `tabela.coluna` -> por que é seguro exportar. Só códigos, enums e dados estruturados sem texto digitado. */
    private val allowed: Map<String, String> = mapOf(
        "address.city" to "município do endereço: dado geográfico sem rua, número nem CEP (a coordenada já sai em 2 casas); base da análise regional",
        "vaccination.manufacturer" to "fabricante da vacina: nome de empresa do catálogo comercial, não de pessoa",
        "measurement.details" to "JSONB com chaves de lista fechada e valores de lista fechada ou numéricos (ClinicalRules.validateFormat); o texto livre fica em `note`",
        "alert.context" to "JSONB montado pelo motor: códigos de grandeza, contexto, método, datas e nomes de catálogo (vacina, alimento); sem animal, tutor nem observação",
        "alert.summary" to "frase montada por AlertText só com rótulos fixos, números e nome do evento de catálogo; nunca nome de animal ou pessoa",
        "alert.dedup_key" to "chave técnica: código da regra e UUIDs (de registro, não de pessoa)",
    )

    private data class Col(val table: String, val column: String, val type: String, val maxLength: Int?, val udt: String)

    private fun columnsOf(table: String): List<Col> =
        jdbc.sql(
            "SELECT column_name, data_type, character_maximum_length, udt_name FROM information_schema.columns " +
                "WHERE table_schema = current_schema() AND table_name = :t ORDER BY ordinal_position",
        ).param("t", table).query { rs, _ ->
            Col(table, rs.getString("column_name"), rs.getString("data_type"), rs.getInt("character_maximum_length").takeIf { !rs.wasNull() }, rs.getString("udt_name"))
        }.list()

    private fun Col.mayHoldFreeText(): Boolean = when (type) {
        "text", "json", "jsonb" -> true
        "character varying" -> maxLength == null || maxLength >= 100
        "ARRAY" -> udt == "_text" || udt == "_varchar"
        else -> false
    }

    @Test
    fun `toda coluna de texto potencial de tabela exportada esta removida, pseudonimizada ou permitida com justificativa`() {
        val unclassified = ArrayList<String>()
        val missingTables = ArrayList<String>()
        val usedAllowEntries = HashSet<String>()
        for (spec in ExportRules.tables) {
            val columns = columnsOf(spec.table)
            if (columns.isEmpty()) { missingTables += spec.table; continue }
            for (col in columns.filter { it.mayHoldFreeText() }) {
                val handled = col.column in ExportRules.DROPPED_EVERYWHERE || col.column in spec.drop ||
                    col.column in ExportRules.HASHED_EVERYWHERE || col.column in spec.hash
                if (handled) continue
                val key = "${col.table}.${col.column}"
                if (key in allowed) usedAllowEntries += key else unclassified += "$key (${col.type}${col.maxLength?.let { "($it)" } ?: ""})"
            }
        }
        assertTrue(missingTables.isEmpty(), "tabelas exportadas que não existem no banco: $missingTables")
        assertEquals(emptyList<String>(), unclassified, "colunas de texto sem classificação (remova na ExportRules ou justifique na lista de permitidas)")
        // Lista de permitidas sem lixo: toda entrada precisa apontar para uma coluna que existe e é de texto potencial.
        assertEquals(emptySet<String>(), allowed.keys - usedAllowEntries, "entradas da lista de permitidas que não correspondem a coluna exportada")
    }

    @Test
    fun `colunas de texto livre conhecidas saem da exportacao`() {
        val dropped = listOf(
            "reproductive_event" to listOf("technician_name", "sire_external_name", "sire_external_registry"),
            "encounter" to listOf("reason"),
            "anamnesis" to listOf("free_text", "answers"),
            "feeding_plan_version" to listOf("instructions", "change_reason"),
            "feeding_execution" to listOf("not_done_reason"),
            "environment_assessment" to listOf("overall_note"),
            "animal" to listOf("markings_description", "coat_pattern"),
            "coat_history" to listOf("markings_description", "coat_pattern"),
            "address" to listOf("district"),
        )
        for ((table, cols) in dropped) {
            val spec = ExportRules.tables.first { it.table == table }
            cols.forEach { c -> assertTrue(c in ExportRules.DROPPED_EVERYWHERE || c in spec.drop, "$table.$c deveria ser removida") }
        }
    }
}
