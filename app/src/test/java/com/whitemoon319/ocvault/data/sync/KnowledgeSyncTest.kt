package com.whitemoon319.ocvault.data.sync

import com.whitemoon319.ocvault.data.db.ItemEntity
import com.whitemoon319.ocvault.data.model.Oc
import com.whitemoon319.ocvault.data.model.PlayVisibility
import com.whitemoon319.ocvault.data.model.Stamp
import com.whitemoon319.ocvault.data.net.SyncStatResponse
import com.whitemoon319.ocvault.data.model.Timeline
import com.whitemoon319.ocvault.data.roleplay.*
import com.whitemoon319.ocvault.data.webdav.*
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Test

class KnowledgeSyncTest {
    @Test fun visibilityKeysSurviveVersionRebuildAndDoNotCollideWithEscapedIds() {
        val detail = Detail(TraitKind.Field, "经历", sourceId = "one/two")
        val keys = listOf(detail, detail.copy(sourceId = "one%2Ftwo"),
            Detail(TraitKind.Relation, "同伴", sourceId = "r")).map { it.ruleKey }
        assertTrue(keys.none { '/' in it })
        assertEquals(3, keys.distinct().size)
        val original = Oc(id = "actor_001", projectId = "p")
        val changed = original.copy(playVisibility = keys.associateWith {
            PlayVisibility(from = Stamp(year = 4), until = Stamp(year = 8), partnerId = "b")
        })
        val codec = Json { encodeDefaults = true }
        fun roundTrip(start: Oc, end: Oc) {
            val base = codec.encodeToString(start)
            val flat = PayloadDelta.flat(base)
            val patch = PayloadDelta.diff(flat, PayloadDelta.flat(codec.encodeToString(end)))
            val restored = PayloadDelta.rebuild(base, PayloadDelta.apply(flat, patch))
            assertEquals(end, codec.decodeFromString<Oc>(restored))
        }
        roundTrip(original, changed)
        roundTrip(changed, original)
        roundTrip(changed, changed.copy(playVisibility = changed.playVisibility - keys.first()))
    }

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
                // Every successful PUT creates a new version, including delete and restore.
                val tag = ((files[path]?.second?.toInt() ?: 0) + 1).toString()
                files[path] = bytes to tag
                return tag
            }
        }
        fun device(): WebDavTransport {
            val tags = mutableMapOf<String, String>()
            return WebDavTransport(client, { tags[it].orEmpty() }, { k, v -> tags[k] = v })
        }
        val pager = device()
        val binary = listOf("worldFile", "worldPart")
        for (kind in binary) {
            assertFalse(SyncStatResponse(kinds = listOf(kind)).canPush(kind))
            assertTrue(pager.capabilities().canPush(kind))
            assertFalse(ConflictMerge.allowsFieldMerge(kind))
        }
        val sender = device()
        sender.push("a", (1..5).map { ItemEntity("local", "world_000$it", "world", payload = "{}").toSyncOp(null) })
        val firstPage = pager.pull(0, 2)
        assertTrue(firstPage.hasMore)
        assertEquals(firstPage.changes, pager.pull(0, 2).changes)
        pager.confirmPull()
        val secondPage = pager.pull(1, 2)
        pager.confirmPull()
        val lastPage = pager.pull(2, 2)
        pager.confirmPull()
        assertFalse(lastPage.hasMore)
        assertEquals(5, (firstPage.changes + secondPage.changes + lastPage.changes).map { it.id }.distinct().size)
        assertTrue(pager.pull(3, 2).changes.isEmpty())
        pager.confirmPull()
        assertEquals(5, pager.pull(0, 10).changes.size)
        files.clear()
        val first = device()
        val second = device()
        val worldNote = com.whitemoon319.ocvault.data.model.WorldNote(
            id = "worldNote_001", projectId = "p", rootId = "world_001", ownerId = "world_001",
            kind = com.whitemoon319.ocvault.data.model.NoteKind.Rule, label = "通行", text = "宵禁")
        val noteCodec = Json { encodeDefaults = true }
        val noteRow = ItemEntity("local", worldNote.id, "worldNote", payload = noteCodec.encodeToString(worldNote))
        assertTrue(first.capabilities().canPush(noteRow.kind))
        first.push("a", listOf(noteRow.toSyncOp(null)))
        assertTrue("worldNote/${worldNote.id}.json" in files)
        assertEquals(worldNote, noteCodec.decodeFromString<com.whitemoon319.ocvault.data.model.WorldNote>(
            second.pull(0, 100).changes.single().payload.toString()))
        second.confirmPull()
        assertEquals("conflict", second.push("b", listOf(noteRow.toSyncOp(null))).results.single().status)
        first.push("a", listOf(noteRow.copy(rev = 1, deleted = true).toSyncOp(null)))
        assertTrue(second.pull(1, 100).changes.single().deleted)
        second.confirmPull()
        files.clear()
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
        val codec = Json { encodeDefaults = true }
        val session = RoleplaySession("session_01", "p", "a", SliceAnchor(Stamp(year = 4), true),
            Timeline.DEFAULT_ERA, Persona("甲", null, listOf(Detail(TraitKind.Fact, "初识")), "初雪"), 1,
            template = 4, memoryTools = true, identity = Identity(IdentityMode.Character, contact = Contact("b", "乙", 20)),
            lookup = listOf(Detail(TraitKind.World, "故地", "风雪", "w")),
            supplement = "故地重逢", sourceDigest = "sources")
        val turn = RoleplayTurn("turn_0001", "p", session.id, 1, 2, "你好")
        val other = turn.copy(id = "turn_0002", reply = "早安", state = TurnState.Complete)
        fun record(t: RoleplayTurn) = row.copy(id = t.id, kind = "roleplayTurn", payload = codec.encodeToString(t))
        val records = listOf(row.copy(id = session.id, kind = "roleplaySession", payload = codec.encodeToString(session)),
            record(turn), record(other))
        assertTrue(records.all { first.capabilities().canPush(it.kind) })
        first.push("a", records.map { it.toSyncOp(null) })
        val synced = second.pull(2, 100).changes
        assertEquals(records.map { it.id }.toSet(), synced.map { it.id }.toSet())
        fun body(id: String) = synced.single { it.id == id }.payload.toString()
        assertEquals(session, codec.decodeFromString<RoleplaySession>(body(session.id)))
        assertEquals(turn, codec.decodeFromString<RoleplayTurn>(body(turn.id)))
        assertEquals(other, codec.decodeFromString<RoleplayTurn>(body(other.id)))
        second.confirmPull()
        val done = turn.copy(reply = "你好呀", state = TurnState.Complete)
        first.push("a", listOf(record(done).copy(rev = 1).toSyncOp(null)))
        val updated = second.pull(3, 100).changes.single()
        assertEquals(done, codec.decodeFromString<RoleplayTurn>(updated.payload.toString()))
        val stale = record(turn.copy(state = TurnState.Stopped)).copy(rev = 1)
        assertEquals("conflict", second.push("b", listOf(stale.toSyncOp(null))).results.single().status)
        second.confirmPull()
        val remembered = session.copy(memory = SessionMemory("曾同行", "桥边见", "更加亲近"))
            .organized("桥边重逢", true)
        val edited = records.first().copy(rev = 1, payload = codec.encodeToString(remembered))
        assertEquals("ok", first.push("a", listOf(edited.toSyncOp(null))).results.single().status)
        val restored = second.pull(4, 100).changes.single()
        assertEquals(remembered, codec.decodeFromString<RoleplaySession>(restored.payload.toString()))
        val otherNotes = edited.copy(payload = codec.encodeToString(session.copy(memory = SessionMemory("另一条"))))
        assertEquals("conflict", second.push("b", listOf(otherNotes.toSyncOp(null))).results.single().status)
        second.confirmPull()
        val deleted = record(done).copy(rev = 2, deleted = true)
        assertEquals("ok", first.push("a", listOf(deleted.toSyncOp(null))).results.single().status)
        val removal = second.pull(5, 100).changes.single()
        assertEquals(done.id, removal.id)
        assertTrue(removal.deleted)
        second.confirmPull()
        assertEquals("ok", first.push("a", listOf(record(done).copy(rev = 3).toSyncOp(null))).results.single().status)
        val recovered = second.pull(6, 100).changes.single()
        assertFalse(recovered.deleted)
        assertEquals(done, codec.decodeFromString<RoleplayTurn>(recovered.payload.toString()))
        second.confirmPull()

        val oc = Oc(id = "actor_001", projectId = "p", playVisibility = mapOf(
            "World:w" to PlayVisibility(from = Stamp(year = 4), until = Stamp(year = 8), partnerId = "b"),
            "knowledge:k" to PlayVisibility(hidden = true)))
        val profile = row.copy(id = oc.id, kind = "oc", payload = codec.encodeToString(oc))
        assertEquals("ok", first.push("a", listOf(profile.toSyncOp(null))).results.single().status)
        val fetched = second.pull(7, 100).changes.single()
        assertEquals(oc, codec.decodeFromString<Oc>(fetched.payload.toString()))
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
