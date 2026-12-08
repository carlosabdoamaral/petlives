package com.carlosamaral.petlives.shared.domain

import java.math.BigDecimal
import java.time.Instant
import java.util.UUID

/** Versão de um campo de cadastro (ADR-009): `v` = `version` da linha na última escrita do campo. */
data class FieldVersion(val v: Long, val at: Instant, val by: UUID?)

data class FieldConflict(val field: String, val serverValue: Any?, val clientValue: Any?, val serverFieldVersion: Long)

/**
 * @property applied campos que devem ser gravados (valor novo e diferente, sem conflito)
 * @property unchanged campos cujo valor novo já é o do servidor (nada a gravar)
 * @property conflicts campos alterados no servidor depois da versão-base do cliente, com valor diferente
 */
data class LwwResult(val applied: Map<String, Any?>, val unchanged: Set<String>, val conflicts: List<FieldConflict>)

/**
 * Last-write-wins por campo com detecção de conflito (ADR-009, regra de ouro 7). Sem Spring, sem banco.
 *
 * Há conflito quando `field_versions[campo].v > baseVersion` e o valor novo difere do atual. Campo sem
 * entrada em `field_versions` vale `v = 1` (criação). `baseVersion` NÃO é lock otimista: um PATCH desatualizado
 * que toca outros campos é aplicado normalmente.
 */
object LastWriteWins {
    fun resolve(
        serverValues: Map<String, Any?>,
        fieldVersions: Map<String, FieldVersion>,
        baseVersion: Long,
        changes: Map<String, Any?>,
    ): LwwResult {
        val applied = LinkedHashMap<String, Any?>()
        val unchanged = LinkedHashSet<String>()
        val conflicts = ArrayList<FieldConflict>()
        for ((field, newValue) in changes) {
            val current = serverValues[field]
            if (sameValue(current, newValue)) {
                unchanged += field
                continue
            }
            val fieldVersion = fieldVersions[field]?.v ?: 1L
            if (fieldVersion > baseVersion) {
                conflicts += FieldConflict(field, current, newValue, fieldVersion)
            } else {
                applied[field] = newValue
            }
        }
        return LwwResult(applied, unchanged, conflicts)
    }

    /** Novo mapa de versões: cada campo aplicado recebe `{v: novaVersão, at, by}`. */
    fun stamp(
        current: Map<String, FieldVersion>,
        appliedFields: Collection<String>,
        newRowVersion: Long,
        at: Instant,
        by: UUID?,
    ): Map<String, FieldVersion> {
        val result = LinkedHashMap(current)
        for (field in appliedFields) result[field] = FieldVersion(newRowVersion, at, by)
        return result
    }

    /** Igualdade tolerante a tipo numérico (BigDecimal por `compareTo`); `null` só é igual a `null`. */
    fun sameValue(a: Any?, b: Any?): Boolean {
        if (a == null || b == null) return a == null && b == null
        if (a is Number && b is Number) return BigDecimal(a.toString()).compareTo(BigDecimal(b.toString())) == 0
        return a == b
    }
}
