package com.whitemoon319.ocvault.data.repo

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.whitemoon319.ocvault.data.db.AppDb
import com.whitemoon319.ocvault.data.db.ItemEntity
import com.whitemoon319.ocvault.data.roleplay.*
import kotlinx.coroutines.flow.first
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import com.whitemoon319.ocvault.data.model.*
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class RelationRoomTest {
    @Test fun stalePageCannotOverwriteNewStageOrReviveTombstone() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val db = Room.inMemoryDatabaseBuilder(context, AppDb::class.java).build()
        try {
            val repo = VaultRepo(db, "owner-a")
            val project = Project(name = "会盟")
            val e = TimelineEvent(title = "会盟", stamp = Stamp("", 630, 8, 10), duration = EventDuration())
            val axis = Timeline(project.id, events = listOf(e))
            repo.saveProject(project); repo.saveTimeline(axis)
            repo.saveOc(Oc("a", project.id, name = "甲")); repo.saveOc(Oc("b", project.id, name = "乙"))
            val relation = Relation(projectId = project.id, fromId = "a", toId = "b")
            assertFalse(repo.createRelation(relation.copy(toId = "missing")))
            assertFalse(repo.createRelation(relation.copy(toId = "a")))
            assertTrue(repo.createRelation(relation))
            assertFalse(repo.createRelation(relation))
            val old = requireNotNull(repo.getRelation(relation.id))
            assertNull(VaultRepo(db, "owner-b").getRelation(old.id))
            val new = old.copy(phases = listOf(RelationPhase(name = "盟友", eventId = e.id, toAddress = "殿下")))
            val saved = requireNotNull(repo.updateRelation(old, new, axis))
            assertNull(repo.updateRelation(old, old.copy(note = "stale"), axis))
            assertEquals(new.phases, repo.getRelation(old.id)?.phases)
            val moved = axis.copy(events = listOf(e.copy(stamp = e.stamp.copy(day = 12))))
            repo.saveTimeline(moved)
            assertNull(repo.updateRelation(saved, saved.copy(note = "stale"), axis))
            assertFalse(repo.deleteRelation(old))
            assertTrue(repo.deleteRelation(saved))
            assertNull(repo.updateRelation(saved, saved.copy(note = "removed"), moved))
            assertNull(repo.getRelation(old.id))
            assertTrue(repo.restoreItem(old.id))
            assertEquals(new.phases, repo.getRelation(old.id)?.phases)
            assertEquals(moved.events, repo.loadTimeline(project.id).events)
        } finally { db.close() }
    }

    @Test fun eventAndRelationPreviewAreCheckedInsideTheSameTransaction() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val db = Room.inMemoryDatabaseBuilder(context, AppDb::class.java).build()
        try {
            val repo = VaultRepo(db, "author")
            val project = Project(name = "盟约")
            val pid = project.id
            val meet = TimelineEvent("meet", Stamp("", 630, 8, 10))
            val end = TimelineEvent("break", Stamp("", 630, 9, 1))
            val axis = Timeline(pid, events = listOf(meet, end))
            repo.saveProject(project); repo.saveTimeline(axis)
            repo.saveOc(Oc("a", pid)); repo.saveOc(Oc("b", pid))
            val r = Relation("r", pid, "a", "b", startEventId = meet.id, endEventId = end.id)
            val empty = EventLinks.forEvent(pid, end.id, emptyList(), emptyList())
            assertTrue(repo.createRelation(r))
            val live = requireNotNull(repo.getRelation(r.id))
            val preview = EventLinks.forEvent(pid, end.id, listOf(live), emptyList())
            assertNull(repo.saveWorkEvent(axis, end, null, null, empty))
            assertNull(repo.saveWorkEvent(axis, end, end.copy(stamp = meet.stamp), null, preview))
            assertEquals(axis, repo.loadTimeline(pid))
            val edit = requireNotNull(repo.updateRelation(live, live.copy(fromAddress = "殿下"), axis))
            assertNull(repo.saveWorkEvent(axis, end, null, null, preview))
            val refreshed = EventLinks.forEvent(pid, end.id, listOf(edit), emptyList())
            val shifted = requireNotNull(repo.saveWorkEvent(axis, end, end.copy(stamp = end.stamp.copy(day = 2)), null, refreshed))
            assertNull(repo.saveWorkEvent(axis, meet, meet.copy(title = "旧"), null, empty))
            val payload = requireNotNull(repo.rawItem(r.id)).payload
            assertNull(repo.restoreRelationVersion(edit, 1, payload, axis))
            val restored = requireNotNull(repo.restoreRelationVersion(edit, 1, payload, shifted))
            assertEquals("", restored.fromAddress)
            assertNull(repo.restoreRelationVersion(edit, 2, payload, shifted))
            // Simulate a missing endpoint from an older client.
            db.items().tombstone(repo.uid, "b", nowMs())
            assertNull(repo.updateRelation(restored, restored.copy(note = "旧"), shifted))
            assertFalse(repo.createRelation(r.copy(id = "r2")))
            assertTrue(repo.deleteRelation(restored))
        } finally { db.close() }
    }

    @Test fun eraSaveRechecksRelationsAddedAfterPreviewBeforeMigratingAnything() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val db = Room.inMemoryDatabaseBuilder(context, AppDb::class.java).build()
        try {
            val repo = VaultRepo(db, "author")
            val project = Project(name = "会盟")
            val pid = project.id
            val axis = Timeline(pid, listOf(Era("base"), Era("other", "旧历", 625)))
            repo.saveProject(project); repo.saveTimeline(axis)
            val a = Oc("a", pid, birth = Stamp("other", 1))
            repo.saveOc(a); repo.saveOc(Oc("b", pid))
            val edit = requireNotNull(EraChange.edit(axis, axis.eras.first().copy(startAbsolute = 2)))
            val remove = requireNotNull(EraChange.remove(axis, "other"))
            assertTrue(remove.problems(emptyList()).empty)
            val r = Relation("r", pid, "a", "b", since = Stamp("base", 630, 8, 10), until = Stamp("other", 6, 9, 1))
            assertTrue(repo.createRelation(r))
            assertNull(repo.saveEra(edit))
            assertNull(repo.saveEra(remove))
            assertEquals(axis, repo.loadTimeline(pid))
            assertEquals(a.birth, repo.getOc(a.id)?.birth)
            assertTrue(repo.deleteRelation(requireNotNull(repo.getRelation(r.id))))
            assertNotNull(repo.saveEra(remove))
            assertEquals("base", repo.getOc(a.id)?.birth?.eraId)
            assertNull(repo.saveEra(edit))
        } finally { db.close() }
    }

    @Test fun typeMigrationRevalidatesRowsThenWritesOnlyTheShownProject() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val db = Room.inMemoryDatabaseBuilder(context, AppDb::class.java).build()
        try {
            val repo = VaultRepo(db, "author")
            val pid = "project-a"
            repo.saveProject(Project(pid)); repo.saveProject(Project("project-b"))
            repo.saveOc(Oc("a", pid)); repo.saveOc(Oc("b", pid))
            val s = Settings(ownerUid = "author", relTypes = listOf("盟友"),
                relationGraphViews = mapOf(pid to RelationGraphView(listOf("盟友"))))
            repo.saveSettings(s)
            val phase = RelationPhase(name = "盟友", since = Stamp(year = 630), toAddress = "阁下")
            val r = Relation("bond", pid, "a", "b", type = "盟友", phases = listOf(phase))
            val topic = RelationView("topic", pid, "会盟", listOf("盟友", "朋友"), worldId = "w")
            repo.saveRelation(r); repo.saveRelationView(topic)
            repo.saveRelation(r.copy(id = "other", projectId = "project-b"))
            val foreign = repo.rawItem("other")
            val original = requireNotNull(repo.getRelation(r.id))
            val view = requireNotNull(repo.getRelationView(topic.id))
            val edit = TypeEdit.Rename(setOf("盟友"), "朋友")
            val shown = requireNotNull(TypeCatalog(pid, s, listOf(original), listOf(view)).plan(edit))
            assertEquals(2, shown.viewCount)
            val extra = r.copy(id = "new")
            repo.saveRelation(extra)
            assertFalse(repo.saveTypePlan(shown))
            assertEquals(original, repo.getRelation(r.id)); assertEquals(view, repo.getRelationView(topic.id))
            assertEquals(s, repo.loadSettings())
            repo.delete(extra.id)
            repo.saveRelationView(view.copy(worldId = "elsewhere"))
            assertFalse(repo.saveTypePlan(shown))
            assertEquals(original, repo.getRelation(r.id))
            val latest = requireNotNull(repo.getRelationView(topic.id))
            val ready = requireNotNull(TypeCatalog(pid, s, listOf(original), listOf(latest)).plan(edit))
            repo.saveSettings(s.copy(reminderHour = 7)); assertFalse(repo.saveTypePlan(ready))
            repo.saveSettings(s)
            db.conflicts().insert(com.whitemoon319.ocvault.data.db.ConflictEntity(
                "conflict-view", topic.id, "relationView", "{}", "{}", 1, 2L, 3L))
            assertFalse(repo.saveTypePlan(ready))
            assertEquals(original, repo.getRelation(r.id)); assertEquals(s, repo.loadSettings())
            db.conflicts().markResolved("conflict-view")
            assertTrue(repo.saveTypePlan(ready)); assertFalse(repo.saveTypePlan(ready))
            assertEquals(ready.applyTo(s), repo.loadSettings())
            val changed = requireNotNull(repo.getRelation(r.id))
            assertEquals(ready.change(original), changed.copy(updatedAt = original.updatedAt))
            assertEquals(ready.change(latest), repo.getRelationView(topic.id)?.copy(updatedAt = latest.updatedAt))
            assertNull(repo.getRelation(extra.id)); assertEquals(foreign, repo.rawItem("other"))
            assertEquals(2, repo.versionStore.versionHistory(r.id).size)
        } finally { db.close() }
    }

    @Test fun typePlanNeverRevivesDeletedSettingsViewsOrRelations() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val db = Room.inMemoryDatabaseBuilder(context, AppDb::class.java).build()
        try {
            val repo = VaultRepo(db, "owner")
            val pid = "project"
            repo.saveProject(Project(pid)); repo.saveOc(Oc("a", pid)); repo.saveOc(Oc("b", pid))
            val s = Settings(ownerUid = "owner", relTypes = listOf("盟友"))
            repo.saveSettings(s)
            repo.saveRelation(Relation("rel", pid, "a", "b", type = "盟友"))
            db.items().upsert(com.whitemoon319.ocvault.data.db.ItemEntity("owner", "view", "relationView",
                payload = """{"id":"view","projectId":"project","name":"盟约","typeFilter":["盟友"]}""",
                clientUpdatedAt = 1234L))
            val r = requireNotNull(repo.getRelation("rel"))
            val v = requireNotNull(repo.getRelationView("view"))
            assertEquals(1234L, v.createdAt)
            assertEquals(v, repo.getRelationView(v.id))
            val rename = TypeEdit.Rename(setOf("盟友"), "盟约")
            val shown = requireNotNull(TypeCatalog(pid, s, listOf(r), listOf(v)).plan(rename))
            repo.delete(v.id); assertFalse(repo.saveTypePlan(shown)); assertNull(repo.getRelationView(v.id))
            val reduced = requireNotNull(TypeCatalog(pid, s, listOf(r), emptyList()).plan(rename))
            repo.delete(r.id); assertFalse(repo.saveTypePlan(reduced)); assertNull(repo.getRelation(r.id))
            assertEquals(s, repo.loadSettings())
            val last = requireNotNull(TypeCatalog(pid, s, emptyList(), emptyList()).plan(rename))
            repo.delete("settings"); assertFalse(repo.saveTypePlan(last))
            assertTrue(requireNotNull(repo.rawItem("settings")).deleted)
        } finally { db.close() }
    }
    @Test fun bookmarkAndLinkTransactionsRejectStaleInputsAndNeverResurrectWithdrawal() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val db = Room.inMemoryDatabaseBuilder(context, AppDb::class.java).build()
        try {
            val repo = VaultRepo(db, "author")
            val pid = "project26"
            val day = Stamp(year = 630, month = 8, day = 10)
            val event = TimelineEvent("meeting", day, "会盟")
            val axis = Timeline(pid, events = listOf(event))
            repo.saveProject(Project(pid)); repo.saveOc(Oc("a", pid)); repo.saveOc(Oc("b", pid))
            repo.saveTimeline(axis)
            val slot = ChangeSlot(ChangeKind.Phase, "stage")
            val stage = RelationPhase("stage", "盟友", eventId = event.id)
            val bond = Relation("relation26", pid, "a", "b", phases = listOf(stage))
            assertTrue(repo.createRelation(bond))
            val original = requireNotNull(repo.getRelation(bond.id))
            val request = QuoteRequest(original, slot, axis)
            val session = RoleplaySession("chat26", pid, "a", SliceAnchor(day), Timeline.DEFAULT_ERA,
                Persona("甲", null, emptyList(), ""), 1, template = 3,
                identity = Identity(IdentityMode.Character, contact = Contact("b", "乙", null)))
            val turn = RoleplayTurn("turn26", pid, session.id, 1, 2, "盟约", "旧誓如初", TurnState.Complete)
            db.items().upsert(ItemEntity(repo.uid, session.id, Kind.RoleplaySession.wire, payload = Json.encodeToString(session)))
            db.items().upsert(ItemEntity(repo.uid, turn.id, Kind.RoleplayTurn.wire, payload = Json.encodeToString(turn)))
            val chat = requireNotNull(repo.roleplay.observe(session.id).first())
            assertTrue(repo.observeQuotes(request).first().favorites!!.isEmpty())
            assertTrue(repo.roleplay.favorite(chat, turn))
            assertFalse(repo.roleplay.favorite(chat, turn))
            val pinned = requireNotNull(repo.roleplay.observe(session.id).first())
            assertEquals(session, pinned.session)
            val q = repo.observeQuotes(request).first().favorites!!.single()
            assertFalse(VaultRepo(db, "other").linkQuote(request, q, "a"))
            assertFalse(repo.linkQuote(request, q.copy(text = "冒名"), "a"))
            assertFalse(repo.linkQuote(request, q, "c"))
            repo.saveTimeline(axis.copy(events = listOf(event.copy(stamp = day.copy(day = 12)))))
            assertFalse(repo.linkQuote(request, q, "a"))
            repo.saveTimeline(axis)
            assertTrue(repo.roleplay.favorite(pinned, pinned.turns.single()))
            assertFalse(repo.linkQuote(request, q, "a"))
            assertTrue(repo.roleplay.favorite(chat, turn))
            assertTrue(repo.linkQuote(request, q, "a"))
            assertFalse(repo.linkQuote(request, q, "b"))
            val linked = requireNotNull(repo.getRelation(bond.id))
            val link = linked.dialogueLinks.single()
            assertEquals(q.source, link.source)
            assertFalse(turn.reply in requireNotNull(repo.rawItem(bond.id)).payload)
            assertNull(repo.updateRelation(linked, original, axis))
            val past = repo.versionStore.versionHistory(bond.id).first().seq
            val removed = requireNotNull(repo.updateRelation(linked, linked.copy(phases = emptyList()), axis))
            assertFalse(repo.unlinkQuote(linked, link))
            assertTrue(repo.unlinkQuote(removed, link))
            val after = requireNotNull(repo.getRelation(bond.id))
            assertTrue(after.dialogueLinks.isEmpty())
            val restored = requireNotNull(repo.restoreRelationVersion(after, past, requireNotNull(repo.rawItem(after.id)).payload, axis))
            assertEquals(bond.phases, restored.phases)
            assertTrue(restored.dialogueLinks.isEmpty())
            assertEquals(pinned, repo.roleplay.observe(session.id).first())
        } finally { db.close() }
    }

    @Test fun groupQuoteRequiresLiveRoomCompleteReplayAndNoSourceConflict() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val db = Room.inMemoryDatabaseBuilder(context, AppDb::class.java).build()
        try {
            val repo = VaultRepo(db, "author")
            val pid = "project26"
            val date = Stamp(year = 630, month = 9, day = 1)
            val axis = Timeline(pid)
            repo.saveProject(Project(pid)); repo.saveOc(Oc("a", pid)); repo.saveOc(Oc("b", pid))
            val r = Relation("bond26", pid, "a", "b", until = date)
            assertTrue(repo.createRelation(r))
            val request = QuoteRequest(requireNotNull(repo.getRelation(r.id)), ChangeSlot(ChangeKind.End), axis)
            val room = GroupRoom("room26", pid, "会盟", SliceAnchor(date, true), Timeline.DEFAULT_ERA,
                listOf("a", "b").map { GroupMember(it, it, null, emptyList()) }, setOf("a", "b"), "旁白", 1)
            val line = GroupLine("line26", pid, room.id, 1, 2, GroupAction.Speech, "a", room.initial,
                "阁下请回", TurnState.Complete, favorite = true)
            val row = ItemEntity(repo.uid, line.id, Kind.GroupLine.wire, payload = Json.encodeToString(line))
            db.items().upsert(row)
            assertTrue(repo.observeQuotes(request).first().favorites!!.isEmpty())
            db.items().upsert(ItemEntity(repo.uid, room.id, Kind.GroupRoom.wire, payload = Json.encodeToString(room)))
            val q = repo.observeQuotes(request).first().favorites!!.single()
            db.conflicts().insert(com.whitemoon319.ocvault.data.db.ConflictEntity(
                "source", line.id, "groupLine", "{}", "{}", 1, 2L, 3L))
            assertFalse(repo.linkQuote(request, q, "b"))
            db.conflicts().markResolved("source")
            for (edit in listOf(line.copy(sequence = 2), line.copy(text = "改写"), line.copy(audience = setOf("a")))) {
                db.items().upsert(row.copy(payload = Json.encodeToString(edit)))
                assertFalse(repo.linkQuote(request, q, "b"))
            }
            db.items().upsert(row)
            assertTrue(repo.linkQuote(request, q, "b"))
            val linked = requireNotNull(repo.getRelation(r.id))
            val chat = requireNotNull(repo.groups.observe(pid, room.id).first())
            assertTrue(repo.groups.remove(chat))
            val all = QuoteRequest(linked, null, axis)
            assertTrue(repo.observeQuotes(all).first().favorites!!.isEmpty())
            assertTrue(repo.unlinkQuote(linked, linked.dialogueLinks.single()))
            assertTrue(requireNotNull(repo.rawItem(line.id)).deleted)
            assertTrue(requireNotNull(repo.rawItem(room.id)).deleted)
        } finally { db.close() }
    }
}
