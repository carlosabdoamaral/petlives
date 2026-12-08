package com.carlosamaral.petlives.sync.domain

import com.carlosamaral.petlives.shared.domain.Profile
import com.carlosamaral.petlives.shared.integration.SyncChangeRow
import java.security.MessageDigest
import tools.jackson.databind.JsonNode
import tools.jackson.databind.ObjectMapper

/** ADR-012: só linhas de transações que já não estão em andamento. */
const val SAFE_TXID = "pg_snapshot_xmin(pg_current_snapshot())"

/** `SyncEntity` do push (contratos §9.2). */
object SyncEntities {
    val push: Set<String> = linkedSetOf(
        "animal", "tutor", "animal_identifier", "coat_history", "encounter", "measurement", "anamnesis", "vaccination",
        "reproductive_event", "feeding_plan", "feeding_execution", "environment_assessment",
    )

    /** O perfil TUTOR só envia estas entidades (contratos §9, Y2). */
    val tutorPush: Set<String> = setOf("feeding_execution", "animal", "animal_identifier")

    /** Tabela de cada entidade do push (nome da entidade = nome da tabela). */
    val tables: Map<String, String> = push.associateWith { it } + mapOf("sync_conflict" to "sync_conflict")

    /** Entidades clínicas append-only: nunca excluídas. */
    val clinical: Set<String> = setOf(
        "encounter", "measurement", "anamnesis", "vaccination", "reproductive_event", "feeding_plan", "feeding_execution", "environment_assessment",
    )

    private val pullAll: Set<String> = push + setOf("company", "address", "alert", "feeding_plan_version", "feeding_plan_item", "sync_conflict")

    /** `PullEntity` permitidas por perfil (contratos §9.3). */
    fun pullFor(profile: Profile): Set<String> = when (profile) {
        Profile.VET -> pullAll
        Profile.OBSERVER -> pullAll - setOf("tutor", "sync_conflict")
        Profile.TUTOR -> setOf(
            "company", "address", "animal", "animal_identifier", "coat_history", "encounter", "measurement", "anamnesis", "vaccination",
            "reproductive_event", "feeding_plan", "feeding_plan_version", "feeding_plan_item", "feeding_execution", "tutor",
        )
        Profile.ADMIN -> emptySet()
    }
}

/** Hash SHA-256 da requisição de uma operação, com chaves ordenadas (a ordem das chaves do JSON não muda o hash). */
object RequestHasher {
    fun canonical(node: JsonNode, mapper: ObjectMapper): String = StringBuilder().also { write(node, mapper, it) }.toString()

    private fun write(node: JsonNode, mapper: ObjectMapper, out: StringBuilder) {
        when {
            node.isObject -> {
                out.append('{')
                node.properties().sortedBy { it.key }.forEachIndexed { i, entry ->
                    if (i > 0) out.append(',')
                    out.append(mapper.writeValueAsString(entry.key)).append(':')
                    write(entry.value, mapper, out)
                }
                out.append('}')
            }
            node.isArray -> {
                out.append('[')
                node.forEachIndexed { i, item ->
                    if (i > 0) out.append(',')
                    write(item, mapper, out)
                }
                out.append(']')
            }
            else -> out.append(mapper.writeValueAsString(node))
        }
    }

    /** Hash da operação sem a chave de idempotência (o resto do corpo é o que a chave "assina"). */
    fun hash(operation: JsonNode, mapper: ObjectMapper): String {
        val copy = (operation.deepCopy() as tools.jackson.databind.node.ObjectNode)
        copy.remove("idempotencyKey")
        val bytes = MessageDigest.getInstance("SHA-256").digest(canonical(copy, mapper).toByteArray(Charsets.UTF_8))
        return bytes.joinToString("") { "%02x".format(it) }
    }
}

data class MergeResult(val rows: List<SyncChangeRow>, val hasMore: Boolean)

/**
 * Junta as linhas das fontes de pull em ordem de `server_seq` e corta em `limit`. Nunca corta no meio de um grupo de
 * linhas com o mesmo `server_seq` (tombstones de saída de escopo compartilham o `server_seq` do vínculo removido):
 * o cursor é numérico e perderia o resto do grupo.
 */
object PullMerger {
    fun merge(sources: List<List<SyncChangeRow>>, limit: Int): MergeResult {
        val sorted = sources.flatten().sortedWith(compareBy({ it.serverSeq }, { it.entity }, { it.id }))
        if (sorted.size <= limit) return MergeResult(sorted, false)
        var end = limit
        val lastSeq = sorted[end - 1].serverSeq
        while (end < sorted.size && sorted[end].serverSeq == lastSeq) end++
        return MergeResult(sorted.subList(0, end), end < sorted.size)
    }
}

/** Rótulos pt-BR dos campos de cadastro nos conflitos (S1). */
object FieldLabels {
    private val labels = mapOf(
        "name" to "Nome", "speciesId" to "Espécie", "breedKind" to "Tipo de raça", "breedId" to "Raça", "sex" to "Sexo",
        "birthDate" to "Data de nascimento", "birthDateEstimated" to "Nascimento estimado", "coatColorId" to "Cor da pelagem",
        "coatPattern" to "Padrão da pelagem", "hairType" to "Tipo de pelo", "markingsDescription" to "Marcações", "tutorId" to "Tutor",
        "addressId" to "Endereço", "motherId" to "Mãe", "fatherId" to "Pai", "motherExternalName" to "Mãe (externa)",
        "motherExternalRegistry" to "Registro da mãe", "fatherExternalName" to "Pai (externo)", "fatherExternalRegistry" to "Registro do pai",
        "status" to "Situação", "phone" to "Telefone", "email" to "E-mail", "companyId" to "Empresa",
    )

    fun of(field: String?): String? = field?.let { labels[it] ?: it }
}

/** Valor qualquer como árvore JSON; `null` vira `NullNode` (nunca `null` do Kotlin). */
fun ObjectMapper.toJson(value: Any?): JsonNode = if (value == null) nullNode() else valueToTree(value)
