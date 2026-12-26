package com.whitemoon319.ocvault.data.roleplay

import com.whitemoon319.ocvault.data.model.*
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.*
import org.junit.Assert.*
import org.junit.Test

class EventOpeningTest {
    private val day = Stamp(Timeline.DEFAULT_ERA_ID, 630, 8, 10)
    private val rows = listOf("z-event", "a-event", "b-event").map { TimelineEvent(it, day, title = "幕后安排") }
    private val project = Project(id = "p")
    private val a = Oc(id = "a", projectId = "p", name = "甲", role = "使者")
    private val b = Oc(id = "b", projectId = "p", name = "乙")
    private val raw = Timeline("p", events = rows)
    private val groups = listOf(listOf("z-event"), listOf("a-event", "b-event"))
    private val axis = DayOrderChange(raw, day, groups).apply(raw)!!
    private val anchor = SliceAnchor(day, false, "z-event")
    private val archive = CharacterArchive(project, a, mapOf("a" to a, "b" to b), axis,
        emptyList(), emptyList(), emptyList(), emptyList(), emptyList(), false)
    private val cast = archive.casting(anchor)!!
    private val frozen = cast.freeze(cast.defaults, "")
    private val room = GroupRoom("room", "p", "会面", anchor, axis.eras.single(),
        listOf(cast.groupMember(cast.defaults), archive.copy(subject = b).casting(anchor)!!.groupMember(emptyList())),
        setOf("a", "b"), "旁白", 1L, eventId = anchor.eventId, orderDigest = cast.orderDigest)

    @Test fun unchangedOptionsCannotAuthorizeADifferentGroupingOrSide() {
        val reversed = DayOrderChange(axis, day, groups.reversed()).apply(axis)!!
        val changed = archive.copy(timeline = reversed).casting(anchor)!!
        assertEquals(cast.options, changed.options)
        assertNotNull(cast.orderDigest)
        assertNotEquals(cast.orderDigest, changed.orderDigest)
        assertFalse(changed.accepts(frozen))
        assertTrue(changed.reselect(frozen).isEmpty())
        assertTrue(frozen.compareWith(changed).sourcesChanged)
        assertTrue(room.moved(reversed))
        assertFalse(room.moved(axis))
        assertFalse(cast.accepts(frozen.copy(orderDigest = null)))
        assertFalse(cast.accepts(frozen.copy(anchor = anchor.copy(before = true))))
        assertTrue(room.copy(anchor = anchor.copy(before = true)).moved(axis))
    }

    @Test fun simultaneousMemberAndStorageOrderDoNotInvalidateTheBoundary() {
        val swapped = DayOrderChange(axis, day, groups.map { it.reversed() }).apply(axis)!!.copy(events = rows.reversed())
        val again = archive.copy(timeline = swapped).casting(anchor)!!
        assertTrue(again.accepts(frozen))
        assertEquals(cast.defaults, again.reselect(frozen))
        assertFalse(room.moved(swapped))
        val codec = Json { encodeDefaults = true }
        assertEquals(room, codec.decodeFromString<GroupRoom>(codec.encodeToString(room)))
        assertEquals(frozen, codec.decodeFromString<RoleplaySession>(codec.encodeToString(frozen)))
    }

    @Test fun removalMoveAndMissingMemberBlockTheOpeningAndKeepTheSnapshotReadable() {
        val removed = DayOrderChange(axis, day, null).apply(axis)!!
        val moved = axis.copy(events = rows.map { if (it.id != anchor.eventId) it else it.copy(stamp = day.copy(day = 11)) })
        val partial = axis.copy(events = rows.dropLast(1))
        for (next in listOf(removed, moved, partial, axis.copy(events = rows.drop(1)))) {
            assertNull(archive.copy(timeline = next).casting(anchor))
            assertTrue(room.moved(next))
            assertTrue(room.valid())
            assertTrue(frozen.supported())
        }
        assertFalse(frozen.copy(anchor = anchor.copy(eventId = " ")).supported())
        assertFalse(frozen.copy(anchor = anchor.copy(stamp = day.copy(day = 0))).supported())
        assertFalse(frozen.copy(anchor = SliceAnchor(day)).supported())
        assertFalse(room.copy(eventId = "another").valid())
        assertTrue(room.copy(eventId = null).moved(removed))
    }

    @Test fun promptsDistinguishTheEventGroupWithoutSendingIdsOrAuthorData() {
        val prompt = GroupThread(room, emptyList()).request("a")
        val context = Json.parseToJsonElement(prompt.system.lineSequence().last()).jsonObject
        assertEquals("eventGroup", context.getValue("boundary").jsonPrimitive.content)
        assertFalse(context.getValue("before").jsonPrimitive.boolean)
        assertNull(prompt.tools)
        for (text in listOf(prompt.system, RoleplayPrompt.system(frozen))) {
            assertFalse("幕后安排" in text)
            assertFalse(rows.any { it.id in text })
            assertFalse(requireNotNull(cast.orderDigest) in text)
        }
        val old = room.copy(anchor = SliceAnchor(day), orderDigest = null)
        assertTrue(old.valid())
        assertFalse(old.moved(raw))
        assertFalse("eventGroup" in GroupThread(old, emptyList()).request("a").system)
    }

    @Test fun unresolvedSameDayWritesStayVisibleToTheAuthorButCannotSupplyTheOpening() {
        fun write(row: TimelineEvent, id: String, key: String, value: String) =
            row.copy(overrides = mapOf(id to mapOf(key to value)))
        for (field in listOf("role", "name")) {
            val changes = listOf(write(rows[0], "a", field, "早"), write(rows[1], "a", field, "晚"), rows[2])
            val source = archive.copy(timeline = raw.copy(events = changes))
            val after = SliceAnchor(day)
            assertTrue(source.resolve(after) is SliceResult.Ready)
            val guarded = source.casting(after)
            if (field == "name") assertNull(guarded)
            else assertTrue(guarded!!.options.none { it.kind == TraitKind.Role })
            assertNotNull(source.casting(after.copy(before = true)))
            val known = source.copy(timeline = axis.copy(events = changes))
            val final = known.casting(after)!!
            if (field == "name") assertEquals("晚", final.name)
            else assertEquals("晚", final.options.single { it.kind == TraitKind.Role }.label)
            val later = day.copy(day = 11)
            val next = write(TimelineEvent("next", later), "a", field, "明日")
            val fixed = source.copy(timeline = raw.copy(events = changes + next)).casting(SliceAnchor(later))!!
            if (field == "name") assertEquals("明日", fixed.name)
            else assertEquals("明日", fixed.options.single { it.kind == TraitKind.Role }.label)
        }
    }

    @Test fun ambiguousPeerNamesDoNotBecomePartnersOrRelationLabels() {
        val events = rows.map { it.copy(overrides = mapOf("b" to mapOf("name" to it.id))) }
        val source = archive.copy(timeline = raw.copy(events = events), relations = listOf(Relation("pair", "p", "a", "b")))
        val current = source.casting(SliceAnchor(day))!!
        assertTrue(current.contacts.isEmpty())
        assertTrue(current.options.none { it.kind == TraitKind.Relation })
        assertTrue(current.options.any { it.kind == TraitKind.Role })
    }
}
