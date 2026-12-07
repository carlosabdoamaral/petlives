package com.carlosamaral.petlives.dataexport.domain

import java.math.BigDecimal
import java.math.RoundingMode
import tools.jackson.databind.JsonNode
import tools.jackson.databind.ObjectMapper
import tools.jackson.databind.node.ObjectNode

/**
 * Regras de pseudonimização da exportação para dados (RF-B09, ADR-007, skill lgpd-privacy-by-design). Sem Spring, sem banco.
 *
 * - ids de tutor e de usuário só saem como HMAC-SHA256 com o salt do ambiente;
 * - nenhum campo de contato (nome, telefone, e-mail), nenhum nome de pessoa e nenhum texto livre (observação, motivo, instruções);
 * - endereço sem CEP/rua/número e com coordenadas em 2 casas decimais;
 * - `field_versions` e `server_txid` não saem (carregam ids de usuário e metadados do sync).
 */
data class ExportTable(
    val table: String,
    val drop: Set<String> = emptySet(),
    /** Colunas além das globais que levam HMAC (a PK do tutor, p. ex.). */
    val hash: Set<String> = emptySet(),
    val roundCoordinates: Boolean = false,
)

object ExportRules {
    /** Colunas que referenciam usuário ou tutor em qualquer tabela. */
    val HASHED_EVERYWHERE = setOf(
        "created_by", "updated_by", "validated_by", "anonymized_by", "tutor_id", "vet_id", "author_id", "resolved_by",
        "acknowledged_by", "dismissed_by", "user_id", "client_user_id", "server_user_id",
    )

    /** Colunas que nunca saem. */
    val DROPPED_EVERYWHERE = setOf(
        "server_txid", "field_versions", "email", "phone", "password_hash", "note", "notes", "dismiss_note", "resolution_note", "correction_reason",
        // Texto digitado e nomes de pessoas (revisão de segurança, achado 1). A trava `ExportColumnGuardIntegrationTest` exige que
        // toda coluna de texto de tabela exportada esteja aqui, no `drop` da tabela ou justificada na lista de permitidas.
        "technician_name", "sire_external_name", "sire_external_registry", "reason", "free_text", "instructions", "change_reason",
        "not_done_reason", "overall_note", "markings_description",
    )

    /** Ordem de exportação. Tabelas que ainda não existem no banco (módulos clínicos fora do merge) são ignoradas. */
    val tables: List<ExportTable> = listOf(
        ExportTable("company", drop = setOf("legal_name", "trade_name", "document_type", "document_number", "contact_email", "contact_phone")),
        ExportTable("address", drop = setOf("name", "street", "number", "complement", "postal_code", "district"), roundCoordinates = true),
        ExportTable("tutor", drop = setOf("name"), hash = setOf("id")),
        ExportTable("animal", drop = setOf("name", "mother_external_name", "mother_external_registry", "father_external_name", "father_external_registry", "coat_pattern")),
        ExportTable("animal_identifier"),
        ExportTable("coat_history", drop = setOf("coat_pattern")),
        ExportTable("encounter"),
        ExportTable("measurement"),
        // `answers` (JSONB com respostas digitadas) sai inteiro: não há como separar escolha fechada de texto digitado.
        ExportTable("anamnesis", drop = setOf("answers")),
        ExportTable("vaccination"),
        ExportTable("reproductive_event"),
        ExportTable("feeding_plan"),
        ExportTable("feeding_plan_version"),
        ExportTable("feeding_plan_item"),
        ExportTable("feeding_execution"),
        ExportTable("environment_assessment"),
        ExportTable("environment_assessment_item"),
        ExportTable("alert"),
    )

    /** Aplica as regras a uma linha (`to_jsonb`) e devolve uma linha nova. */
    fun transform(spec: ExportTable, row: JsonNode, mapper: ObjectMapper, hasher: (String) -> String): ObjectNode {
        val out = mapper.createObjectNode()
        for ((name, value) in row.properties()) {
            if (name in DROPPED_EVERYWHERE || name in spec.drop) continue
            when {
                (name in HASHED_EVERYWHERE || name in spec.hash) && value.isString -> out.put(name, hasher(value.stringValue()))
                spec.roundCoordinates && (name == "latitude" || name == "longitude") && value.isNumber ->
                    out.put(name, value.decimalValue().setScale(2, RoundingMode.HALF_UP))
                else -> out.set(name, value)
            }
        }
        return out
    }
}
