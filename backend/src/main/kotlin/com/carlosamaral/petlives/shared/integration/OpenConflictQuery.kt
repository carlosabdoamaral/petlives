package com.carlosamaral.petlives.shared.integration

import com.carlosamaral.petlives.shared.security.CurrentUser
import java.util.UUID

/** Conflito de campo aberto de um cadastro (`AnimalDetail.openConflicts`, contratos §3). */
data class OpenFieldConflict(val field: String, val conflictId: UUID)

/**
 * Consulta de conflitos de sincronização abertos, com a visibilidade de S1 (ADMIN todos; VET os próprios dentro do escopo).
 * Implementa o módulo sync; identity (`counters.openSyncConflicts`) e registry (`openConflicts`) chamam via
 * `ObjectProvider` e funcionam sem implementação presente.
 */
interface OpenConflictQuery {
    /** Total de conflitos `OPEN` visíveis ao usuário (0 para OBSERVER e TUTOR). */
    fun openCount(user: CurrentUser): Int

    /** Conflitos `FIELD` abertos do animal visíveis ao usuário. */
    fun openFieldConflicts(user: CurrentUser, entity: String, entityId: UUID): List<OpenFieldConflict>
}
