package com.whitemoon319.ocvault.data.sync

import com.whitemoon319.ocvault.data.db.ItemEntity
import com.whitemoon319.ocvault.data.net.SyncOpResult
import com.whitemoon319.ocvault.data.net.SyncPushRequest
import com.whitemoon319.ocvault.data.net.SyncStatResponse
import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Test

class SyncProtocolTest {
    private val base = """{"name":"A","role":"a","updatedAt":10}"""
    private val sent = ItemEntity("local", "record_01", "oc", rev = 1,
        payload = """{"name":"B","role":"a","updatedAt":20}""", clientUpdatedAt = 20)

    // oc-service 47e293b: 第 2 版改 role，客户端基于第 1 版改 name。
    private val reply = Json.decodeFromString<SyncOpResult>(
        """{"id":"record_01","status":"ok","rev":3,"serverSeq":3,"merged":true,"server":{"id":"record_01","kind":"oc","rev":3,"serverSeq":3,"deleted":false,"payload":{"name":"B","role":"b","updatedAt":10},"clientUpdatedAt":20,"updatedAt":1797084340072}}"""
    )

    @Test fun legacyDoesNotSendExtensions() {
        val stat = Json.decodeFromString<SyncStatResponse>("""{"records":4,"serverSeq":7}""")
        val req = SyncPushRequest("test", listOf(sent.toSyncOp(null)), stat.pushProtocol())
        val body = Json.encodeToString(SyncPushRequest.serializer(), req)
        assertFalse("protocol" in body || "merge" in body || "basePayload" in body)
        assertEquals(sent.payload, req.ops.single().payload.toString())
    }

    @Test fun v2UsesExactBaseAndSeparatesEditTime() {
        val stat = Json.decodeFromString<SyncStatResponse>("""{"protocols":[1,2],"maxPushOps":100}""")
        val op = sent.toSyncOp(base)
        val req = SyncPushRequest("test", listOf(op), stat.pushProtocol())
        val body = Json.encodeToString(SyncPushRequest.serializer(), req)
        assertEquals(2, req.protocol)
        assertEquals(100, stat.maxPushOps)
        assertTrue(op.merge)
        assertEquals(base, op.basePayload.toString())
        assertEquals("10", op.payload["updatedAt"].toString())
        assertEquals(20L, op.clientUpdatedAt)
        assertTrue(body.contains(""""protocol":2"""))
        assertTrue(body.contains(""""merge":true"""))
        assertTrue(op.encodedBytes() > sent.toSyncOp(null).encodedBytes())
    }

    @Test fun newDeleteAndMissingBaseStayWhole() {
        assertFalse(sent.copy(rev = 0).toSyncOp(base).merge)
        assertNull(sent.copy(deleted = true).toSyncOp(base).basePayload)
        assertFalse(sent.toSyncOp("broken").merge)
        assertFalse(sent.toSyncOp(null).merge)
    }

    @Test fun mergedReplyReplacesOptimisticCopy() {
        val written = requireNotNull(mergedItem(sent, sent, reply))
        assertEquals(reply.server!!.payload.toString(), written.payload)
        assertEquals(3, written.rev)
        assertEquals(3L, written.serverSeq)
        assertEquals(1797084340072L, written.updatedAt)
        assertFalse(written.dirty)
    }

    @Test fun inFlightEditsKeepBothRemoteAndLocalChanges() {
        val newer = sent.copy(payload = """{"name":"C","role":"a","updatedAt":30}""", clientUpdatedAt = 30)
        val written = requireNotNull(mergedItem(sent, newer, reply))
        assertEquals("""{"name":"C","role":"b","updatedAt":30}""", written.payload)
        assertEquals(3, written.rev)
        assertTrue(written.dirty)
        assertEquals(30L, written.clientUpdatedAt)
    }

    @Test fun overlappingEditsAndConcurrentDeletesNeedReview() {
        val newer = sent.copy(payload = """{"name":"B","role":"c"}""")
        assertNull(mergedItem(sent, newer, reply))
        assertNull(mergedItem(sent, sent.copy(deleted = true), reply))
    }

    @Test fun relationViewNeverSendsMergeBase() {
        val view = sent.copy(kind = "relationView", payload = """{"id":"record_01","name":"战局","updatedAt":10}""")
        val op = view.toSyncOp("""{"id":"record_01","name":"旧","updatedAt":10}""")
        assertFalse(op.merge)
        assertNull(op.basePayload)
        assertEquals("record_01", op.id)
    }

    @Test fun relationViewWaitsUntilServerDeclaresKind() {
        val old = Json.decodeFromString<SyncStatResponse>("""{"records":4,"serverSeq":7,"kinds":["oc","relation"]}""")
        val newer = Json.decodeFromString<SyncStatResponse>("""{"records":4,"serverSeq":7,"kinds":["oc","relation","relationView"]}""")
        assertFalse(old.canPush("relationView"))
        assertTrue(newer.canPush("relationView"))
        assertTrue(old.canPush("relation"))
    }

    @Test(expected = IllegalArgumentException::class)
    fun missingMergedServerCannotAcknowledge() {
        mergedItem(sent, sent, reply.copy(server = null))
    }

    @Test(expected = IllegalArgumentException::class)
    fun inconsistentRevisionCannotAcknowledge() {
        mergedItem(sent, sent, reply.copy(rev = 4))
    }
    @Test fun relationTimeAndChapterGroupsCannotMixDuringReplayOrManualSelection() {
        for ((kind, local, remote) in listOf(
            Triple("relation", """{"since":{"year":618}}""", """{"startEventId":"event"}"""),
            Triple("relation", """{"until":{"year":650}}""", """{"endEventId":"event"}"""),
            Triple("relation", """{"types":["A"]}""", """{"type":"B"}"""),
            Triple("relation", """{"dialogueLinks":[{"sideId":"a"}]}""", """{"phases":[{"id":"break"}]}"""),
            Triple("relation", """{"dialogueLinks":[]}""", """{"toId":"other"}"""),
            Triple("relation", """{"types":["A"]}""", """{"phases":[{"name":"B"}]}"""),
            Triple("setting", """{"relationTypeBooks":{"x":[{"name":"A"}]}}""", """{"relationGraphViews":{"x":{"typeFilter":["B"]}}}"""),
            Triple("timeline", """{"eras":[{"id":"base"}]}""", """{"events":[{"id":"meet"}]}"""),
            Triple("relation", """{"phases":[{"id":"break"}]}""", """{"until":{"year":630}}"""),
            Triple("article", """{"stamp":{"year":625}}""", """{"eventId":"event"}"""),
            Triple("article", """{"order":7}""", """{"book":"B"}"""),
        )) {
            val snapshot = sent.copy(kind = kind, payload = "{}")
            val server = requireNotNull(reply.server).copy(kind = kind, payload = Json.decodeFromString(remote))
            assertNull(mergedItem(snapshot, snapshot.copy(payload = local), reply.copy(server = server)))
            val choice = ConflictMerge.choices(local, remote).single()
            assertEquals(Json.parseToJsonElement(local), Json.parseToJsonElement(ConflictMerge.merge(local, remote, setOf(choice.key))))
        }
    }
}
