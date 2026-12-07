package com.carlosamaral.petlives.registry.timeline.domain

import com.carlosamaral.petlives.shared.domain.AuthorRef
import com.carlosamaral.petlives.shared.domain.Authorship
import com.carlosamaral.petlives.shared.domain.Profile
import com.carlosamaral.petlives.shared.domain.SourceDevice
import java.time.Instant
import java.util.UUID
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import tools.jackson.databind.node.JsonNodeFactory

class VersionChainsTest {
    private data class V(val id: UUID, val prev: UUID?, val reason: String?, val who: String, val value: Int)

    private val nodes = JsonNodeFactory.instance
    private val access = VersionAccess<V>(
        id = { it.id }, previousId = { it.prev }, correctionReason = { it.reason },
        authorship = { Authorship(AuthorRef(UUID.nameUUIDFromBytes(it.who.toByteArray()), it.who, Profile.VET), Instant.EPOCH, Instant.EPOCH, Instant.EPOCH, SourceDevice.WEB_PORTAL, false) },
        data = { nodes.objectNode().put("value", it.value) },
    )

    @Test
    fun `cadeia vai da versao mais recente para a original e cada elo leva o motivo e o autor da correcao seguinte`() {
        val a = V(UUID.randomUUID(), null, null, "Helena", 231)
        val b = V(UUID.randomUUID(), a.id, "troca de dígitos", "Marcos", 321)
        val c = V(UUID.randomUUID(), b.id, "segunda revisão", "Ana", 322)
        val byId = listOf(a, b, c).associateBy { it.id }
        val chain = VersionChains.previousVersions(c, byId, access)
        assertEquals(listOf(b.id, a.id), chain.map { it.id })
        assertEquals("segunda revisão", chain[0].correctionReason)
        assertEquals("Ana", chain[0].correctedBy.name)
        assertEquals("troca de dígitos", chain[1].correctionReason)
        assertEquals("Marcos", chain[1].correctedBy.name)
        assertEquals("Helena", chain[1].author.name)
        assertEquals(231, chain[1].data.get("value").intValue())
    }

    @Test
    fun `registro sem correcao nao tem versoes anteriores e elo ausente encerra a cadeia`() {
        val a = V(UUID.randomUUID(), null, null, "Helena", 1)
        assertTrue(VersionChains.previousVersions(a, mapOf(a.id to a), access).isEmpty())
        val orphan = V(UUID.randomUUID(), UUID.randomUUID(), "x", "Marcos", 2)
        assertTrue(VersionChains.previousVersions(orphan, mapOf(orphan.id to orphan), access).isEmpty())
    }
}
