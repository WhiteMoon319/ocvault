package com.whitemoon319.ocvault.data.sync

import com.whitemoon319.ocvault.data.db.ItemEntity
import com.whitemoon319.ocvault.data.net.SyncOpResult
import com.whitemoon319.ocvault.data.net.SyncRecord
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.*
import org.junit.Test

class InitialViewAckTest {
    private val sent = ItemEntity("owner", "figure", "relationView", payload =
        """{"id":"figure","projectId":"p","name":"盟约","graphPos":{"a":[0.0,0.2]},"createdAt":21,"updatedAt":22}""")
    private val op = sent.toSyncOp(null)
    private fun body(s: String) = Json.parseToJsonElement(s).jsonObject
    private val original = sent.payload.replace(":21", ":11").replace(":22", ":12").replace("0.0,", "0,")
    private val server = SyncRecord(sent.id, sent.kind, 1, 17, payload = body(original), clientUpdatedAt = 12, updatedAt = 14)
    private val reply = SyncOpResult(sent.id, "ok", 1, 17, merged = true, server = server)

    @Test fun duplicateFirstWriteAdoptsTheServerBodyWithoutRequestingGeneralMerge() {
        assertFalse(op.merge)
        assertTrue(op.isInitialViewAck(reply))
        val next = requireNotNull(mergedItem(sent, sent, reply))
        assertEquals(original, next.payload)
        assertEquals(12L, next.clientUpdatedAt)
        assertEquals(1, next.rev)
        assertEquals(17L, next.serverSeq)
        assertFalse(next.dirty)
    }

    @Test fun realDifferencesAreNotDuplicateAcknowledgements() {
        for (different in listOf(original.replace("0.2", "0.20000001"), original.replace("盟约", "密信"),
            original.replace("\"p\"", "\"q\""), original.replace("[0,", "[\"0\","),
            original.replace("\"a\":", "\"b\":"), original.replace("\"updatedAt\":12", "\"updatedAt\":false"),
            original.replace("\"updatedAt\"", "\"other\""))) {
            assertFalse(different, op.isInitialViewAck(reply.copy(server = server.copy(payload = body(different)))))
        }
    }

    @Test fun onlyAnIntactMatchingLiveViewAtRevisionOneCanPass() {
        assertFalse(op.copy(baseRev = 1).isInitialViewAck(reply))
        assertFalse(op.copy(deleted = true).isInitialViewAck(reply))
        val missingProject = body(original.replace("\"p\"", "\"\""))
        assertFalse(op.copy(payload = missingProject).isInitialViewAck(reply.copy(server = server.copy(payload = missingProject))))
        assertFalse(op.copy(kind = "oc").isInitialViewAck(reply.copy(server = server.copy(kind = "oc"))))
        for (bad in listOf(reply.copy(id = "other"), reply.copy(rev = 2), reply.copy(serverSeq = 2),
            reply.copy(status = "conflict"), reply.copy(server = null), reply.copy(merged = false),
            reply.copy(server = server.copy(kind = "oc")), reply.copy(server = server.copy(id = "other")),
            reply.copy(server = server.copy(deleted = true)), reply.copy(rev = 2, server = server.copy(rev = 2)),
            reply.copy(serverSeq = 0, server = server.copy(serverSeq = 0)))) {
            assertFalse(op.isInitialViewAck(bad))
        }
    }

    @Test fun laterEditsAndDeletionAreNeverOverwrittenByTheDuplicateResponse() {
        val newer = sent.copy(payload = sent.payload.replace("盟约", "反目"))
        val next = requireNotNull(mergedItem(sent, newer, reply))
        assertEquals(body(newer.payload)["name"], body(next.payload)["name"])
        assertTrue(next.dirty)
        assertNull(mergedItem(sent, sent.copy(deleted = true), reply))
    }
}
