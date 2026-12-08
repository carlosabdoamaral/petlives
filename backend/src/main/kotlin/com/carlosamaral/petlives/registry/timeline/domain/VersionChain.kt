package com.carlosamaral.petlives.registry.timeline.domain

import com.carlosamaral.petlives.shared.domain.AuthorRef
import com.carlosamaral.petlives.shared.domain.Authorship
import com.carlosamaral.petlives.shared.domain.SourceDevice
import java.time.Instant
import java.util.UUID
import tools.jackson.databind.JsonNode

/** `VersionSnapshot` (contratos §7.3): versão original preservada de um registro corrigido. */
data class VersionSnapshot(
    val id: UUID,
    val data: JsonNode,
    val author: AuthorRef,
    val eventAt: Instant,
    val recordedAt: Instant,
    val sourceDevice: SourceDevice,
    /** Motivo da correção que substituiu esta versão. */
    val correctionReason: String?,
    /** Autor da versão seguinte (a que a substituiu). */
    val correctedBy: AuthorRef,
)

/** Como ler uma versão de qualquer tipo de registro clínico; a cadeia só depende destas funções. */
class VersionAccess<T>(
    val id: (T) -> UUID,
    val previousId: (T) -> UUID?,
    val correctionReason: (T) -> String?,
    val authorship: (T) -> Authorship,
    /** Campos de valor da versão (sem envelope de autoria e vínculos). */
    val data: (T) -> JsonNode,
)

object VersionChains {
    /**
     * Versões anteriores de [current], da mais recente para a original (a ordem de `previousVersions`). [byId] precisa
     * conter as versões ancestrais; um elo ausente encerra a cadeia. Cada snapshot leva o motivo e o autor da correção
     * que o substituiu.
     */
    fun <T> previousVersions(current: T, byId: Map<UUID, T>, access: VersionAccess<T>): List<VersionSnapshot> {
        val out = ArrayList<VersionSnapshot>()
        val seen = HashSet<UUID>()
        var newer = current
        var older = access.previousId(newer)?.let { byId[it] }
        while (older != null && seen.add(access.id(older))) {
            val written = access.authorship(older)
            out += VersionSnapshot(
                access.id(older), access.data(older), written.author, written.eventAt, written.recordedAt, written.sourceDevice,
                access.correctionReason(newer), access.authorship(newer).author,
            )
            newer = older
            older = access.previousId(newer)?.let { byId[it] }
        }
        return out
    }
}
