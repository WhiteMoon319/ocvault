package com.whitemoon319.ocvault.data.repo

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.whitemoon319.ocvault.data.db.*
import com.whitemoon319.ocvault.data.model.*
import com.whitemoon319.ocvault.data.net.SyncRecord
import com.whitemoon319.ocvault.data.roleplay.*
import com.whitemoon319.ocvault.data.sync.ConflictMerge
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.*
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

/** Exercise conflict previews and relation tombstones against a fresh database per test. */
@RunWith(AndroidJUnit4::class)
class ConflictAndRestoreRoomTest {
    private val day = Stamp(Timeline.DEFAULT_ERA_ID, 630, 8, 10)
    private val axis = Timeline("p", events = listOf(TimelineEvent("meeting", day, "会盟", listOf("a", "b"))))
    private val r = Relation("r", "p", "a", "b", type = "盟友", startEventId = "meeting", until = day.copy(month = 9))
    private fun exercise(block: suspend VaultRepo.(AppDb) -> Unit) = runBlocking {
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        val db = Room.inMemoryDatabaseBuilder(ctx, AppDb::class.java).build()
        try {
            val repo = VaultRepo(db, "author")
            repo.saveProject(Project("p", "企划")); repo.saveTimeline(axis)
            repo.saveOc(Oc("a", "p", "甲")); repo.saveOc(Oc("b", "p", "乙"))
            assertTrue(repo.createRelation(r))
            repo.block(db)
        } finally { db.close() }
    }
    private suspend fun VaultRepo.open(db: AppDb, id: String, server: String): ConflictEntity {
        val old = requireNotNull(rawItem(id))
        syncStore.recordConflict(old, SyncRecord(id, old.kind, 7, 11, payload = Json.parseToJsonElement(server).jsonObject))
        return requireNotNull(db.conflicts().openFor(id))
    }
    private fun trash(reason: String) = exercise { db ->
        if (reason == "project") deleteProject("p") else assertTrue(deleteRelation(requireNotNull(getRelation("r"))))
        when (reason) {
            // Seed legacy dangling references directly. Current user edits reject these states.
            "missing" -> db.items().tombstone(uid, "b", nowMs())
            "moved" -> {
                saveProject(Project("q"))
                val moved = requireNotNull(getOc("b")).copy(projectId = "q")
                db.items().upsert(requireNotNull(rawItem("b")).copy(payload = Json.encodeToString(moved)))
            }
            "conflict" -> open(db, "r", Json.encodeToString(r.copy(type = "远端")))
            "endpointConflict" -> open(db, "b", Json.encodeToString(Oc("b", "p", "远端乙")))
            "timeline" -> open(db, "timeline-p", Json.encodeToString(axis.copy(events = emptyList())))
            "event" -> saveTimeline(axis.copy(events = emptyList()))
            "reversed" -> saveTimeline(axis.copy(events = listOf(axis.events.single().copy(stamp = day.copy(month = 10)))))
            "sameActor" -> db.items().upsert(requireNotNull(rawItem("r")).copy(payload = Json.encodeToString(r.copy(toId = "a"))))
            "projectConflict" -> open(db, "p", Json.encodeToString(Project("p", "远端")))
        }
        val old = requireNotNull(rawItem("r")); assertTrue(old.deleted)
        val id = observeTrash().first().single { it.id == "r" }.id
        assertFalse(restoreItem(id)); assertEquals(old, rawItem(id)); assertNull(getRelation(id))
    }
    @Test fun absentActor() = trash("missing")
    @Test fun movedActor() = trash("moved")
    @Test fun deletedProject() = trash("project")
    @Test fun conflictedRelation() = trash("conflict")
    @Test fun conflictedActor() = trash("endpointConflict")
    @Test fun conflictedProject() = trash("projectConflict")
    @Test fun conflictedTimeline() = trash("timeline")
    @Test fun lostEvent() = trash("event")
    @Test fun reversedInterval() = trash("reversed")
    @Test fun endpointsMustBeDistinct() = trash("sameActor")
    @Test fun normalRestore() = exercise {
        assertTrue(deleteRelation(requireNotNull(getRelation("r"))))
        val row = requireNotNull(rawItem("r"))
        assertFalse(restoreItem("r", row.updatedAt - 1)); assertTrue(restoreItem("r", row.updatedAt))
        val restored = requireNotNull(rawItem("r")); assertTrue(restored.dirty); assertFalse(restored.deleted)
        assertEquals(row.payload, restored.payload); assertEquals(row.rev, restored.rev)
    }
    private fun changedAfterConflict(choice: String) = exercise { db ->
        val a = requireNotNull(getOc("a"))
        val c = open(db, "a", Json.encodeToString(a.copy(name = "远端甲")))
        val edit = "冲突之后的新批注"
        if (choice == "delete") db.items().tombstone(uid, "a", nowMs()) else { saveOc(a.copy(subtitle = edit)); assertEquals(edit, getOc("a")?.subtitle) }
        val before = requireNotNull(rawItem("a"))
        fun merge(snapshot: ConflictEntity) = ConflictMerge.merge(snapshot.localPayload, snapshot.serverPayload, setOf("/subtitle"))
        suspend fun applyChoice(snapshot: ConflictEntity): Boolean = when (choice) {
            "fields" -> resolveConflictWith(snapshot, merge(snapshot))
            "local" -> resolveConflict(snapshot, true)
            "remote" -> resolveConflict(snapshot, false)
            else -> keepBothConflicts(snapshot)
        }
        assertFalse(applyChoice(c))
        assertEquals(before, rawItem("a"))
        assertEquals(c, db.conflicts().openFor("a"))
        val fresh = observeOpenConflicts().first().single().snapshot
        assertEquals(before.payload, fresh.localPayload)
        assertEquals(before.deleted, fresh.localDeleted)
        assertEquals(c.serverPayload, fresh.serverPayload)
        if (choice == "delete") {
            assertFalse(applyChoice(fresh))
            assertFalse(resolveConflictWith(fresh, merge(fresh)))
            assertTrue(resolveConflict(fresh, true))
            assertTrue(requireNotNull(rawItem("a")).deleted)
        } else {
            assertTrue(applyChoice(fresh))
            if (choice != "remote") assertTrue(observeOcs("p").first().any { it.subtitle == edit })
            if (choice != "local") assertEquals("远端甲", getOc("a")?.name)
            if (choice == "both") assertEquals(3, observeOcs("p").first().size)
        }
        assertFalse(db.conflicts().hasOpen("a"))
        assertFalse(applyChoice(fresh))
    }
    @Test fun editThenBoth() = changedAfterConflict("both")
    @Test fun editThenFields() = changedAfterConflict("fields")
    @Test fun editThenLocal() = changedAfterConflict("local")
    @Test fun editThenServer() = changedAfterConflict("remote")
    @Test fun deleteThenBoth() = changedAfterConflict("delete")

    @Test fun laterRemoteChangeAlsoInvalidatesTheDisplayedDecision() = exercise { db ->
        val c = open(db, "a", Json.encodeToString(Oc("a", "p", "初稿")))
        val updated = SyncRecord("a", c.kind, 8, 12, payload = Json.encodeToJsonElement(Oc("a", "p", "终稿")).jsonObject)
        syncStore.applyRemote(updated)
        assertFalse(resolveConflict(c, false))
        val fresh = observeOpenConflicts().first().single().snapshot
        assertEquals(8, fresh.serverRev)
        assertTrue(resolveConflict(fresh, false))
        assertEquals("终稿", getOc("a")?.name)
    }

    @Test fun identicalOldSnapshotsCannotAutoCloseAfterDeletion() = exercise { db ->
        val c = open(db, "a", requireNotNull(rawItem("a")).payload)
        db.items().tombstone(uid, "a", nowMs())
        assertEquals(0, syncStore.purgeIdenticalConflicts())
        assertEquals(c, db.conflicts().openFor("a"))
        assertTrue(observeOpenConflicts().first().single().snapshot.localDeleted)
    }

    @Test fun revisionOnlyChangeRequiresNewPreview() = exercise { db ->
        open(db, "a", Json.encodeToString(Oc("a", "p", "远端甲")))
        val old = observeOpenConflicts().first().single()
        val changed = requireNotNull(rawItem("a")).copy(rev = old.localRev + 1)
        db.items().upsert(changed)
        assertFalse(keepBothConflicts(old.snapshot, old.localRev))
        assertFalse(resolveConflict(old.snapshot, false, old.localRev))
        assertFalse(resolveConflictWith(old.snapshot, old.snapshot.serverPayload, old.localRev))
        assertEquals(changed, rawItem("a"))
        val fresh = observeOpenConflicts().first().single()
        assertEquals(old.snapshot, fresh.snapshot)
        assertEquals(changed.rev, fresh.localRev)
        assertTrue(resolveConflict(fresh.snapshot, true, fresh.localRev))
    }

    @Test fun copyReparentsBothSidesOfAllChangesWithoutTouchingOriginal() = exercise { db ->
        val phase = RelationPhase("phase", "故交", since = day.copy(day = 15))
        var local = r.copy(phases = listOf(phase))
        val slots = listOf(ChangeSlot(ChangeKind.Start), ChangeSlot(ChangeKind.Phase, phase.id), ChangeSlot(ChangeKind.End))
        for (slot in slots) for (side in listOf("a", "b")) {
            val target = requireNotNull(QuoteRequest(local, slot, axis).target)
            val source = DialogueSource(false, "chat", "line-${slot.kind}-$side", "digest")
            local = requireNotNull(local.addLink(target, side, source))
        }
        val codec = Json { encodeDefaults = true; explicitNulls = false }
        val payload = codec.encodeToString(local)
        db.items().upsert(requireNotNull(rawItem("r")).copy(payload = payload))
        val server = codec.encodeToString(local.copy(note = "远端"))
        val c = open(db, "r", server)
        assertTrue(keepBothConflicts(c))
        val copy = observeRelations("p").first().single { it.id != "r" }
        assertEquals(local.dialogueLinks.map { it.copy(relationId = copy.id) }, copy.dialogueLinks)
        assertTrue(copy.dialogueLinks.all { QuoteRequest(copy, it.slot, axis).current(it) })
        assertTrue(unlinkQuote(copy, copy.dialogueLinks.first()))
        assertEquals(copy.dialogueLinks.drop(1), getRelation(copy.id)?.dialogueLinks)
        assertEquals(server, rawItem("r")?.payload)
    }

    @Test fun copyOwnsItsDialogueAndForeignReferencesAreRejected() = exercise { db ->
        val s = RoleplaySession("chat", "p", "a", SliceAnchor(day), Timeline.DEFAULT_ERA,
            Persona("甲", null, emptyList(), ""), 1, template = 3,
            identity = Identity(IdentityMode.Character, contact = Contact("b", "乙", null)))
        val t = RoleplayTurn("turn", "p", s.id, 1, 2, "盟约", "旧誓如初", TurnState.Complete, true)
        db.items().upsert(ItemEntity(uid, s.id, Kind.RoleplaySession.wire, payload = Json.encodeToString(s)))
        db.items().upsert(ItemEntity(uid, t.id, Kind.RoleplayTurn.wire, payload = Json.encodeToString(t)))
        val slot = ChangeSlot(ChangeKind.Start)
        val req = QuoteRequest(requireNotNull(getRelation("r")), slot, axis)
        val q = requireNotNull(observeQuotes(req).first().favorites).single()
        assertTrue(linkQuote(req, q, "b"))
        val local = requireNotNull(getRelation("r"))
        assertTrue(QuoteRequest(local, slot, axis).current(local.dialogueLinks.single()))
        val c = open(db, "r", Json.encodeToString(r.copy(type = "远端")))
        assertTrue(keepBothConflicts(c))
        assertFalse(db.conflicts().hasOpen("r"))
        val copy = observeRelations("p").first().single { it.id != "r" }
        val link = copy.dialogueLinks.single()
        assertEquals(local.dialogueLinks.single().copy(relationId = copy.id), link)
        assertTrue(QuoteRequest(copy, slot, axis).current(link))
        assertEquals(0, requireNotNull(rawItem(copy.id)).rev)
        assertFalse(keepBothConflicts(c))

        val damaged = copy.copy(dialogueLinks = listOf(link.copy(relationId = "foreign")))
        db.items().upsert(requireNotNull(rawItem(copy.id)).copy(payload = Json.encodeToString(damaged)))
        val newer = open(db, copy.id, Json.encodeToString(copy))
        assertFalse(keepBothConflicts(newer))
        assertTrue(db.conflicts().hasOpen(copy.id))
        assertEquals(2, observeRelations("p").first().size)
    }
}
