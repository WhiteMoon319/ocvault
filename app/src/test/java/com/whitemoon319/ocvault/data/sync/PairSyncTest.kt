package com.whitemoon319.ocvault.data.sync

import com.whitemoon319.ocvault.data.db.ItemEntity
import com.whitemoon319.ocvault.data.db.ItemVersionEntity
import com.whitemoon319.ocvault.data.repo.replay
import com.whitemoon319.ocvault.data.repo.QuoteRequest
import com.whitemoon319.ocvault.data.repo.Transcript
import com.whitemoon319.ocvault.data.repo.favorites
import com.whitemoon319.ocvault.data.roleplay.*
import com.whitemoon319.ocvault.data.model.*
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Test

class PairSyncTest {
    private val codec = Json { encodeDefaults = true; explicitNulls = false }
    private val start = TimelineEvent("meet", Stamp("", 630, 8, 10), duration = EventDuration(endEventId = "split"))
    private val end = TimelineEvent("split", Stamp("", 630, 9, 1))
    private val axis = Timeline("project26", events = listOf(start, end))
    private val phase = RelationPhase("fallout", "反目", eventId = end.id, fromAddress = "阁下")
    private val bond = Relation("relation26", axis.projectId, "a", "b", startEventId = start.id,
        fromAddress = "殿下", toView = "存疑", phases = listOf(phase))

    @Test fun webDavRoundTripPagesConflictsTrashAndRestore() = runBlocking {
        val files = mutableMapOf<String, Pair<ByteArray, String>>()
        val a = memoryDav(files)
        val b = memoryDav(files)
        fun relation(r: Relation, rev: Int, deleted: Boolean = false) = ItemEntity("local", r.id,
            Kind.Relation.wire, rev = rev, deleted = deleted, payload = codec.encodeToString(r)).toSyncOp(null)
        val timeline = ItemEntity("local", "timeline-${axis.projectId}", Kind.Timeline.wire,
            payload = codec.encodeToString(axis)).toSyncOp(null)
        val ops = listOf(timeline, relation(bond, 0))
        assertTrue(a.push("a", ops).results.all { it.status == "ok" })
        val read = List(2) { b.pull(0, 1).changes.single().also { b.confirmPull() } }.associateBy { it.kind }
        val remote = codec.decodeFromString<Timeline>(read.getValue("timeline").payload.toString())
        val r = codec.decodeFromString<Relation>(read.getValue("relation").payload.toString())
        assertEquals(axis, remote); assertEquals(bond, r)
        val index = BondIndex(remote)
        assertEquals("阁下", index.history(r).at(index.key(end.stamp)!!)!!.fromAddress)
        assertEquals(Progress.Outside, DurationIndex(remote).period(remote.events.first())!!.progress(end.stamp))
        val first = bond.copy(phases = listOf(phase.copy(name = "疏远")))
        assertEquals("ok", a.push("a", listOf(relation(first, 1))).results.single().status)
        val race = r.copy(phases = listOf(phase.copy(name = "和解")))
        assertEquals("conflict", b.push("b", listOf(relation(race, 1))).results.single().status)
        assertEquals("ok", a.push("a", listOf(relation(first, 2, true))).results.single().status)
        assertTrue(b.pull(1, 100).changes.single().deleted)
        b.confirmPull()
        assertEquals("ok", a.push("a", listOf(relation(first, 3))).results.single().status)
        val restored = b.pull(2, 100).changes.single()
        assertFalse(restored.deleted)
        assertEquals(first, codec.decodeFromString<Relation>(restored.payload.toString()))
    }

    @Test fun movedOrMissingSourcesRejectAStaleEditorButIgnoreUnrelatedChanges() {
        assertTrue(bond.sourcesUnchanged(axis, axis.copy(events = axis.events + TimelineEvent(stamp = start.stamp))))
        assertFalse(bond.sourcesUnchanged(axis, axis.copy(events = listOf(start))))
        assertFalse(bond.sourcesUnchanged(axis, axis.copy(events = listOf(start, end.copy(stamp = end.stamp.copy(day = 2))))))
        assertFalse(bond.sourcesUnchanged(axis, axis.copy(projectId = "x")))
        assertFalse(bond.sourcesUnchanged(axis, axis.copy(eras = listOf(Era("other")))))
    }

    @Test fun conflictDoesNotSplitTimelineEventAndDuration() {
        val old = codec.encodeToString(axis.copy(events = listOf(start.copy(duration = null), end)))
        val next = codec.encodeToString(axis)
        assertEquals(listOf("/eras"), ConflictMerge.choices(next, old).map { it.key })
        assertEquals(axis, codec.decodeFromString<Timeline>(ConflictMerge.merge(next, old, setOf("/eras"))))
    }

    private fun restored(before: String, after: String): String {
        val old = PayloadDelta.flat(before)
        val now = PayloadDelta.flat(after)
        val chain = listOf(
            ItemVersionEntity("local", "id", 1, anchor = true, template = before, data = PayloadDelta.encodeAnchor(old)),
            ItemVersionEntity("local", "id", 2, data = PayloadDelta.encodePatch(PayloadDelta.diff(old, now))),
        )
        return requireNotNull(replay(chain, 2)).second
    }

    @Test fun prePhaseHistoryAnchorRestoresARealArray() {
        val old = """{"id":"relation26","projectId":"project26","fromId":"a","toId":"b","types":[]}"""
        val target = bond.copy(phases = listOf(phase, phase.copy(id = "later", name = "和解", eventId = null,
            since = Stamp(year = 631), toAddress = "将军")))
        val raw = restored(old, codec.encodeToString(target))
        assertEquals(target, codec.decodeFromString<Relation>(raw))
        assertEquals(bond, codec.decodeFromString<Relation>(restored(raw, codec.encodeToString(bond))))
    }

    @Test fun clearingDurationEndIsDifferentFromClearingDurationDuringReplay() {
        fun raw(duration: EventDuration?) = codec.encodeToString(axis.copy(events = listOf(start.copy(duration = duration), end)))
        val ongoing = raw(EventDuration())
        val single = raw(null)
        for (before in listOf(raw(start.duration), raw(EventDuration(end.stamp)), single)) {
            val timeline = codec.decodeFromString<Timeline>(restored(before, ongoing))
            assertEquals(EventDuration(), timeline.events.first().duration)
            assertEquals(Progress.Active, DurationIndex(timeline).period(timeline.events.first())!!.progress(end.stamp))
        }
        assertNull(codec.decodeFromString<Timeline>(restored(ongoing, single)).events.first().duration)
        assertNull(codec.decodeFromString<Timeline>(restored(raw(start.duration), single)).events.first().duration)
    }

    @Test fun calendarAndEventEditsNeverOfferIndependentServerMerge() {
        val raw = codec.encodeToString(axis)
        val item = ItemEntity("local", "timeline-${axis.projectId}", Kind.Timeline.wire, rev = 1, payload = raw)
        val moved = axis.copy(eras = listOf(Era("other", "新历", 625)))
        val shorter = axis.copy(events = listOf(start.copy(duration = null), end))
        for (edited in listOf(moved, shorter)) {
            val op = item.copy(payload = codec.encodeToString(edited)).toSyncOp(raw)
            assertFalse(op.merge); assertNull(op.basePayload)
            assertEquals(edited, codec.decodeFromString<Timeline>(op.payload.toString()))
        }
    }

    @Test fun phaseAndEndpointConflictsStayTogetherButProseCanStillMerge() {
        val raw = codec.encodeToString(bond)
        fun op(r: Relation) = ItemEntity("local", r.id, Kind.Relation.wire, rev = 2,
            payload = codec.encodeToString(r)).toSyncOp(raw)
        val earlier = bond.copy(phases = listOf(phase.copy(eventId = null, since = start.stamp.copy(day = 12))))
        val ended = bond.copy(phases = emptyList(), endEventId = end.id)
        assertTrue(op(bond.copy(note = "旁注")).merge)
        for (r in listOf(earlier, ended, bond.copy(startEventId = null), bond.copy(phases = emptyList()))) {
            assertFalse(op(r).merge); assertNull(op(r).basePayload)
        }
        val local = codec.encodeToString(earlier)
        val remote = codec.encodeToString(ended)
        assertEquals("/phases", ConflictMerge.choices(local, remote).single().key)
        assertEquals(earlier, codec.decodeFromString<Relation>(ConflictMerge.merge(local, remote, setOf("/phases"))))
        assertEquals(ended, codec.decodeFromString<Relation>(ConflictMerge.merge(local, remote, emptySet())))
    }

    @Test fun typeSettingsUseOneChoiceIncludingOldMirrorsAndLegacyFavourites() {
        val old = Settings(relTypes = listOf("同盟"), relationGraphViews = mapOf("p" to RelationGraphView(listOf("同盟"))))
        val plan = requireNotNull(TypeCatalog("p", old, emptyList(), emptyList()).plan(TypeEdit.Rename(setOf("同盟"), "盟友")))
        val renamed = plan.applyTo(old)
        val remote = old.copy(reminderHour = 2, relationTypeStyles = mapOf("p" to mapOf("同盟" to RelationTypeStyle("red"))))
        val left = codec.encodeToString(renamed)
        val right = codec.encodeToString(remote)
        val item = ItemEntity("local", "settings", "setting", rev = 1, payload = left)
        assertFalse(item.toSyncOp(codec.encodeToString(old)).merge)
        assertFalse(item.copy(payload = right).toSyncOp(codec.encodeToString(old)).merge)
        assertTrue(item.copy(payload = codec.encodeToString(old.copy(reminderHour = 10))).toSyncOp(codec.encodeToString(old)).merge)
        val key = "/relationTypeBooks"
        assertEquals(setOf(key, "/reminderHour"), ConflictMerge.choices(left, right).map { it.key }.toSet())
        assertEquals(renamed.copy(reminderHour = 2), codec.decodeFromString<Settings>(ConflictMerge.merge(left, right, setOf(key))))
        assertEquals(remote, codec.decodeFromString<Settings>(ConflictMerge.merge(left, right, setOf("/relationTypeStyles"))))
    }

    @Test fun singleLabelAndPhaseCannotBeSplitOnConcurrentRename() {
        val renamed = bond.withTypes(listOf("故人")).copy(phases = listOf(phase.copy(name = "故人")))
        val remote = bond.copy(endEventId = "other")
        val a = codec.encodeToString(renamed)
        val b = codec.encodeToString(remote)
        assertEquals(listOf("/phases"), ConflictMerge.choices(a, b).map { it.key })
        assertEquals(renamed, codec.decodeFromString<Relation>(ConflictMerge.merge(a, b, setOf("/phases"))))
        assertEquals(remote, codec.decodeFromString<Relation>(ConflictMerge.merge(a, b, setOf("/type"))))
        val row = ItemEntity("local", bond.id, "relation", rev = 1, payload = codec.encodeToString(bond.withTypes(listOf("改名"))))
        assertFalse(row.toSyncOp(codec.encodeToString(bond)).merge)
        assertNull(row.toSyncOp(codec.encodeToString(bond)).basePayload)
    }

    @Test fun oldAnchorReplaysNewCatalogAndLegacySingleTypeAsArrays() {
        val old = """{"id":"legacy","type":"曾用名"}"""
        val next = bond.withTypes(listOf("新名", "盟友"))
        assertEquals(next, codec.decodeFromString<Relation>(restored(old, codec.encodeToString(next))))
        val s = Settings(relTypes = listOf("盟友"))
        val books = mapOf("1" to listOf(RelationTypeEntry("盟友", true), RelationTypeEntry("密约")))
        val first = s.copy(relationTypeBooks = books)
        val second = s.copy(relationTypeBooks = books + ("new" to listOf(RelationTypeEntry("守信"))))
        val anchor = """{"relTypes":["盟友"]}"""
        assertEquals(first, codec.decodeFromString<Settings>(restored(anchor, codec.encodeToString(first))))
        assertEquals(second, codec.decodeFromString<Settings>(restored(codec.encodeToString(first), codec.encodeToString(second))))
    }

    @Test fun webDavRoundTripsMigratedBookRelationAndIndependentFilter() = runBlocking {
        val files = mutableMapOf<String, Pair<ByteArray, String>>()
        val a = memoryDav(files); val b = memoryDav(files)
        val pid = bond.projectId
        val s = Settings(relTypes = listOf("反目"), relationGraphViews = mapOf(pid to RelationGraphView(listOf("反目"))))
        val v = RelationView("topic26", pid, "旧图", listOf("反目", "宿敌"), worldId = "world")
        val plan = requireNotNull(TypeCatalog(pid, s, listOf(bond), listOf(v)).plan(TypeEdit.Rename(setOf("反目"), "宿敌")))
        val rows = listOf(ItemEntity("local", "settings", "setting", payload = codec.encodeToString(plan.applyTo(s))),
            ItemEntity("local", bond.id, "relation", payload = codec.encodeToString(plan.change(bond))),
            ItemEntity("local", v.id, "relationView", payload = codec.encodeToString(plan.change(v))))
        assertTrue(a.push("a", rows.map { it.toSyncOp(null) }).results.all { it.status == "ok" })
        val read = List(3) { b.pull(0, 1).changes.single().also { b.confirmPull() } }.associateBy { it.kind }
        val synced = codec.decodeFromString<Settings>(read.getValue("setting").payload.toString())
        val relation = codec.decodeFromString<Relation>(read.getValue("relation").payload.toString())
        val topic = codec.decodeFromString<RelationView>(read.getValue("relationView").payload.toString())
        assertEquals(listOf("宿敌"), synced.defaultRelationGraphView(pid).typeFilter)
        assertEquals(listOf("宿敌"), topic.typeFilter)
        assertEquals(phase.copy(name = "宿敌"), relation.phases.single())
        assertEquals(setOf("反目"), TypeCatalog(pid, synced, listOf(relation), listOf(topic)).archived)
    }
    private val session = RoleplaySession("chat26", axis.projectId, "a", SliceAnchor(start.stamp),
        Timeline.DEFAULT_ERA, Persona("甲", null, emptyList(), ""), 1, template = 3,
        identity = Identity(IdentityMode.Character, contact = Contact("b", "乙", null)))
    private val turn = RoleplayTurn("turn26", axis.projectId, session.id, 1, 2, "密信", "原话", TurnState.Complete, true)
    private val source = Transcript(session, listOf(turn), false).favorites(bond).single().source
    private val slot = ChangeSlot(ChangeKind.Phase, phase.id)
    private val target = requireNotNull(QuoteRequest(bond, slot, axis).target)
    private val cited = requireNotNull(bond.addLink(target, "a", source))

    @Test fun preLinkAnchorReplaysCitationSideAndWithdrawal() {
        val legacy = """{"id":"relation26","projectId":"project26","fromId":"a","toId":"b"}"""
        val both = requireNotNull(cited.addLink(target, "b", source))
        val first = restored(legacy, codec.encodeToString(both))
        assertEquals(both, codec.decodeFromString<Relation>(first))
        val one = restored(first, codec.encodeToString(cited))
        assertEquals(cited, codec.decodeFromString<Relation>(one))
        assertEquals(bond, codec.decodeFromString<Relation>(restored(one, codec.encodeToString(bond))))
    }

    @Test fun linksEndpointsAndChangesStayTogetherInConflicts() {
        val linked = codec.encodeToString(cited)
        val base = codec.encodeToString(bond)
        val row = ItemEntity("local", bond.id, "relation", rev = 1, payload = linked)
        assertFalse(row.toSyncOp(base).merge)
        assertFalse(row.copy(payload = base).toSyncOp(linked).merge)
        val other = codec.encodeToString(bond.copy(toId = "c", phases = emptyList()))
        assertEquals(listOf("/phases"), ConflictMerge.choices(linked, other).map { it.key })
        assertEquals(cited, codec.decodeFromString<Relation>(ConflictMerge.merge(linked, other, setOf("/phases"))))
        assertEquals(bond.copy(toId = "c", phases = emptyList()), codec.decodeFromString<Relation>(
            ConflictMerge.merge(linked, other, setOf("/dialogueLinks/0/source/lineId"))))
        assertFalse(ConflictMerge.allowsFieldMerge(Kind.RoleplayTurn.wire))
    }

    @Test fun pagedWebDavLinkBeforeOriginalAndUnstarWithoutRewritingRelation() = runBlocking {
        val files = mutableMapOf<String, Pair<ByteArray, String>>()
        val a = memoryDav(files); val b = memoryDav(files)
        val rows = listOf(ItemEntity("local", bond.id, "relation", payload = codec.encodeToString(cited)),
            ItemEntity("local", session.id, "roleplaySession", payload = codec.encodeToString(session)),
            ItemEntity("local", turn.id, "roleplayTurn", payload = codec.encodeToString(turn)))
        for (row in rows) assertEquals("ok", a.push("a", listOf(row.toSyncOp(null))).results.single().status)
        val read = List(3) { b.pull(0, 1).changes.single().also { b.confirmPull() } }.associateBy { it.kind }
        val received = codec.decodeFromString<Relation>(read.getValue("relation").payload.toString())
        assertFalse(turn.reply in read.getValue("relation").payload.toString())
        val chat = codec.decodeFromString<RoleplaySession>(read.getValue("roleplaySession").payload.toString())
        val empty = Transcript(chat, emptyList(), false)
        assertTrue(empty.favorites(received).isEmpty())
        val full = empty.copy(turns = listOf(codec.decodeFromString(read.getValue("roleplayTurn").payload.toString())))
        assertEquals(received.dialogueLinks.single().source, full.favorites(received).single().source)
        val unstar = rows.last().copy(rev = 1, payload = codec.encodeToString(turn.asDialogue())).toSyncOp(rows.last().payload)
        assertFalse(unstar.merge)
        assertEquals("ok", a.push("a", listOf(unstar)).results.single().status)
        val changed = b.pull(3, 10).changes.single()
        assertEquals("roleplayTurn", changed.kind)
        assertTrue(empty.copy(turns = listOf(codec.decodeFromString(changed.payload.toString()))).favorites(received).isEmpty())
        assertEquals(cited, received)
        assertEquals(bond, received.withoutLink(received.dialogueLinks.single()))
    }
}
