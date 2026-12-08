package com.carlosamaral.petlives.sync.domain

import com.carlosamaral.petlives.shared.domain.Profile
import com.carlosamaral.petlives.shared.integration.SyncChangeRow
import com.carlosamaral.petlives.shared.integration.SyncOp
import java.util.UUID
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import tools.jackson.databind.ObjectMapper

class SyncRulesTest {
    private val mapper = ObjectMapper()

    private fun row(entity: String, seq: Long, id: UUID = UUID.randomUUID()) = SyncChangeRow(entity, id, SyncOp.UPSERT, seq, 1, null)

    @Test
    fun `hash ignora a ordem das chaves e a chave de idempotencia`() {
        val a = mapper.readTree("""{"idempotencyKey":"k1","entity":"animal","payload":{"b":1,"a":2},"op":"UPSERT"}""")
        val b = mapper.readTree("""{"op":"UPSERT","payload":{"a":2,"b":1},"entity":"animal","idempotencyKey":"k2"}""")
        assertEquals(RequestHasher.hash(a, mapper), RequestHasher.hash(b, mapper))
    }

    @Test
    fun `hash muda quando o conteudo muda`() {
        val a = mapper.readTree("""{"entity":"animal","payload":{"name":"Rex"}}""")
        val b = mapper.readTree("""{"entity":"animal","payload":{"name":"Rex II"}}""")
        assertNotEquals(RequestHasher.hash(a, mapper), RequestHasher.hash(b, mapper))
        assertEquals(64, RequestHasher.hash(a, mapper).length)
    }

    @Test
    fun `merge ordena por server_seq e corta no limite`() {
        val r = PullMerger.merge(listOf(listOf(row("animal", 5), row("animal", 9)), listOf(row("company", 2), row("address", 7))), 3)
        assertEquals(listOf(2L, 5L, 7L), r.rows.map { it.serverSeq })
        assertTrue(r.hasMore)
    }

    @Test
    fun `merge sem sobra nao tem hasMore`() {
        val r = PullMerger.merge(listOf(listOf(row("animal", 1)), listOf(row("tutor", 2))), 2)
        assertEquals(2, r.rows.size)
        assertFalse(r.hasMore)
    }

    @Test
    fun `merge nunca divide um grupo de mesmo server_seq`() {
        val r = PullMerger.merge(listOf(listOf(row("animal", 1), row("animal", 4), row("animal_identifier", 4), row("animal", 4)), listOf(row("company", 8))), 2)
        assertEquals(listOf(1L, 4L, 4L, 4L), r.rows.map { it.serverSeq })
        assertTrue(r.hasMore)
    }

    @Test
    fun `observador nao puxa tutor nem conflitos e admin nao puxa nada`() {
        assertFalse("tutor" in SyncEntities.pullFor(Profile.OBSERVER))
        assertFalse("sync_conflict" in SyncEntities.pullFor(Profile.OBSERVER))
        assertTrue("tutor" in SyncEntities.pullFor(Profile.VET))
        assertTrue("sync_conflict" in SyncEntities.pullFor(Profile.VET))
        assertTrue(SyncEntities.pullFor(Profile.ADMIN).isEmpty())
        assertFalse("sync_conflict" in SyncEntities.pullFor(Profile.TUTOR))
    }
}
