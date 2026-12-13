package com.whitemoon319.ocvault.data.sync

import com.whitemoon319.ocvault.data.db.ItemEntity
import com.whitemoon319.ocvault.data.model.Stamp
import com.whitemoon319.ocvault.data.net.SyncStatResponse
import com.whitemoon319.ocvault.data.roleplay.KnowledgeNote
import com.whitemoon319.ocvault.data.roleplay.Perspective
import com.whitemoon319.ocvault.data.webdav.*
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Test

class KnowledgeSyncTest {
    @Test fun oldServersCanStillAcceptTheRestOfTheBatch() {
        val old = Json.decodeFromString<SyncStatResponse>("""{"protocols":[1,2]}""")
        assertTrue(old.canPush("oc"))
        assertFalse(old.canPush("knowledge"))
        assertTrue(old.copy(kinds = listOf("knowledge")).canPush("knowledge"))
        assertFalse(SyncReport(deferred = 1).ok)
        val kinds = listOf("roleplaySession", "roleplayTurn")
        for (kind in kinds) {
            assertFalse(old.canPush(kind))
            assertFalse(old.copy(kinds = listOf(kind)).canPush(kind))
            assertTrue(old.copy(kinds = kinds).canPush(kind))
            assertFalse(ConflictMerge.allowsCopy(kind))
            assertFalse(ConflictMerge.allowsFieldMerge(kind))
            assertFalse(ItemEntity("local", "turn_0001", kind, rev = 1).toSyncOp("{}").merge)
        }
    }

    @Test fun webDavRoundTripConflictAndDeletion() = runBlocking {
        val files = mutableMapOf<String, Pair<ByteArray, String>>()
        val client = object : DavFiles {
            override suspend fun list(path: String) = files.filterKeys { it.startsWith("$path/") }
                .map { (name, file) -> DavEntry(name, file.second, 1L, file.first.size.toLong(), false) }
            override suspend fun get(path: String) = files[path]?.first
            override suspend fun getVersioned(path: String) = files[path]
            override suspend fun put(path: String, bytes: ByteArray, ifMatch: String?, createOnly: Boolean): String {
                assertEquals(createOnly, path !in files)
                assertEquals(files[path]?.second, ifMatch)
                val tag = if (createOnly) "1" else "2"
                files[path] = bytes to tag
                return tag
            }
        }
        fun device(): WebDavTransport {
            val tags = mutableMapOf<String, String>()
            return WebDavTransport(client, { tags[it].orEmpty() }, { k, v -> tags[k] = v })
        }
        val first = device()
        val second = device()
        val note = KnowledgeNote("knowledge_0001", "p", "a", Perspective("我知道", Stamp(year = 6)))
        val row = ItemEntity("local", note.id, "knowledge", payload = Json.encodeToString(note))
        assertTrue(first.capabilities().canPush(row.kind))
        first.push("a", listOf(row.toSyncOp(null)))
        assertTrue("knowledge/${note.id}.json" in files)
        val pulled = second.pull(0, 100).changes.single()
        assertEquals(note, Json.decodeFromString<KnowledgeNote>(pulled.payload.toString()))
        second.confirmPull()
        assertTrue(second.pull(1, 100).changes.isEmpty())
        assertEquals("conflict", second.push("b", listOf(row.toSyncOp(null))).results.single().status)
        first.push("a", listOf(row.copy(rev = 1, deleted = true).toSyncOp(null)))
        assertTrue(second.pull(1, 100).changes.single().deleted)
        second.confirmPull()
        val session = row.copy(id = "session_01", kind = "roleplaySession",
            payload = """{"projectId":"p","ocId":"a","anchor":{"before":true}}""")
        val turn = row.copy(id = "turn_0001", kind = "roleplayTurn",
            payload = """{"sessionId":"session_01","input":"你好","reply":"早安"}""")
        val turns = listOf(session, turn, turn.copy(id = "turn_0002"))
        assertTrue(turns.all { first.capabilities().canPush(it.kind) })
        first.push("a", turns.map { it.toSyncOp(null) })
        val synced = second.pull(2, 100).changes
        assertEquals(turns.map { it.id }.toSet(), synced.map { it.id }.toSet())
        assertTrue(synced.any { "早安" in it.payload.toString() })
    }

    @Test fun existingFilesRequireStrongEtags() = runBlocking {
        for (tag in listOf(null, "", "W/\"old\"")) {
            val client = object : DavFiles {
                override suspend fun list(path: String) = emptyList<DavEntry>()
                override suspend fun get(path: String) = error("unexpected GET")
                override suspend fun getVersioned(path: String) =
                    """{"id":"a","kind":"knowledge","rev":1}""".toByteArray() to tag
                override suspend fun put(path: String, bytes: ByteArray, ifMatch: String?, createOnly: Boolean) =
                    error("unsafe PUT")
            }
            val dav = WebDavTransport(client, { "" }, { _, _ -> })
            val row = ItemEntity("local", "a", "knowledge", rev = 1)
            val result = runCatching { dav.push("a", listOf(row.toSyncOp(null))) }
            assertTrue(result.exceptionOrNull() is DavException)
        }
    }

    @Test fun fixedIdsCannotBeCopied() {
        for (kind in listOf("timeline", "writingLog", "setting", "questionQueue"))
            assertFalse(ConflictMerge.allowsCopy(kind))
        assertTrue(ConflictMerge.allowsCopy("knowledge"))
        assertTrue(ConflictMerge.allowsCopy("article"))
    }
}
