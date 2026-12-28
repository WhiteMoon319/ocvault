package com.whitemoon319.ocvault.data.time

import com.whitemoon319.ocvault.data.db.ItemEntity
import com.whitemoon319.ocvault.data.model.*
import com.whitemoon319.ocvault.data.roleplay.*
import com.whitemoon319.ocvault.data.time.MainlineRead.Fault
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Test

class MainlineTest {
    private val day = Stamp(year = 630, month = 8, day = 10)
    private val meet = TimelineEvent("meet", day, "会盟", actorIds = listOf("a", "b"),
        overrides = mapOf("a" to mapOf("role" to "盟使"), "world" to mapOf("title" to "盟都")))
    private val letter = TimelineEvent("letter", day, "收信", actorIds = listOf("a"))
    private val order = DayOrder(day, listOf(listOf(meet.id), listOf(letter.id)))
    private val axis = Timeline("p", events = listOf(letter, meet), pendingEvents = listOf(PendingEvent("draft", "未寄出")),
        dayOrders = listOf(order))
    // Match VaultRepo. Omitting default values can drop timestamps equal to the current millisecond.
    private val codec = Json { encodeDefaults = true; explicitNulls = false }
    private inline fun <reified T> row(id: String, kind: Kind, value: T) =
        ItemEntity("local", id, kind.wire, rev = 5, serverSeq = 7, payload = codec.encodeToString(value))
    private val base = listOf(
        row("p", Kind.Project, Project(id = "p")),
        row("a", Kind.Oc, Oc(id = "a", projectId = "p", name = "甲", role = "书记", birth = day.copy(year = 610))),
        row("b", Kind.Oc, Oc(id = "b", projectId = "p", name = "乙")),
        row("world", Kind.World, WorldEntry("world", "p", title = "旧都", linkedOcIds = listOf("a"))),
        row("bond", Kind.Relation, Relation("bond", "p", "a", "b", startEventId = meet.id)),
        row("n", Kind.Knowledge, KnowledgeNote("n", "p", "a", Perspective("密约", day, eventId = letter.id,
            eventDigest = letter.digest()))),
        row("chapter", Kind.Article, Article("chapter", "p", "会盟记", linkedOcIds = listOf("a"), eventId = meet.id)),
    )
    private fun stored(value: Timeline = axis) = row("timeline-p", Kind.Timeline, value)
    private fun read(item: ItemEntity = stored(), conflicts: Set<String> = emptySet()) =
        readMainline("local", "p", base + item, conflicts)
    private fun faults(value: MainlineRead) = (value as MainlineRead.Blocked).issues.map { it.fault }
    private val main = HistoryRef.main("p")

    @Test fun meetingKeepsOldIdsWorldChaptersAndKnowledgeAtEveryBoundary() {
        val rows = base + stored()
        val source = readMainline("local", "p", rows, emptySet()) as MainlineRead.Ready
        assertEquals(DateVersion(5, 7, 0, 0), source.version)
        assertEquals(axis, source.axis)
        val points = listOf(SliceAnchor(day, true), SliceAnchor(day), SliceAnchor(day, true, "meet"),
            SliceAnchor(day, false, "meet"), SliceAnchor(day, true, "letter"), SliceAnchor(day, false, "letter"))
        for (person in listOf("a", "b")) {
            val old = (readArchive("p", person, rows, emptySet()) as ArchiveRead.Ready).archive
            for (point in points) assertEquals(old.resolve(point), source.resolve(person, TimeAnchor.legacy("p", point)))
        }
        fun at(who: String, id: String) = (source.resolve(who, TimeAnchor(main, day, occurrenceId = id)) as SliceResult.Ready).value
        val signed = at("a", "meet")
        assertEquals("盟使", signed.role)
        assertEquals("盟都", signed.worlds.single().title)
        assertEquals(listOf("会盟记"), signed.articleTitles)
        assertEquals("bond", signed.relations.single().id)
        assertTrue(signed.known.isEmpty())
        assertEquals("密约", at("a", "letter").known.single().text)
        assertTrue(at("b", "letter").known.isEmpty())
    }

    @Test fun unresolvedDayKeepsWholeDayAndNeverWidensAnEventQuery() {
        val source = read(stored(axis.copy(dayOrders = emptyList()))) as MainlineRead.Ready
        for (id in listOf("meet", "letter", "draft", "gone", ""))
            assertTrue(source.resolve("a", TimeAnchor(main, day, occurrenceId = id)) is SliceResult.Blocked)
        assertEquals(19, (source.resolve("a", TimeAnchor(main, day, true)) as SliceResult.Ready).value.age)
        assertEquals(20, (source.resolve("a", TimeAnchor(main, day)) as SliceResult.Ready).value.age)
    }

    @Test fun wrongHistoryAndConflictedPersonCannotReadTheMainline() {
        val ready = read(conflicts = setOf("b")) as MainlineRead.Ready
        for (wrong in listOf(main.copy(projectId = "other"), main.copy(trackId = "fork"), main.copy(runId = "two")))
            assertNull(ready.resolve("a", TimeAnchor(wrong, day)))
        assertNull(ready.resolve("b", TimeAnchor(main, day)))
        assertTrue(ready.resolve("a", TimeAnchor(main, day.copy(day = 11), occurrenceId = "meet")) is SliceResult.Blocked)
        assertTrue(ready.resolve("a", TimeAnchor(main, day.copy(eraId = "gone"))) is SliceResult.Blocked)
    }

    @Test fun onlyAbsentRowYieldsStableDefaultAndOtherAccountsAreInvisible() {
        val empty = readMainline("local", "p", base, emptySet()) as MainlineRead.Ready
        assertEquals(Timeline("p", updatedAt = 0), empty.axis)
        assertNull(empty.version)
        val foreign = read(stored().copy(ownerUid = "third")) as MainlineRead.Ready
        assertEquals(empty.history, foreign.history)
        assertEquals(empty.axis, foreign.axis)
        assertEquals(Fault.ProjectUnavailable, faults(readMainline("third", "p", base, emptySet())).single())
        assertEquals(Fault.Conflict, faults(readMainline("local", "p", base, setOf("timeline-p"))).single())
    }

    @Test fun invalidAndDeletedRowsAreNeverRecreated() {
        assertEquals(Fault.Deleted, faults(read(stored().copy(deleted = true))).single())
        assertEquals(Fault.WrongRecord, faults(read(stored().copy(kind = Kind.Oc.wire))).single())
        assertEquals(Fault.WrongRecord, faults(read(stored(axis.copy(projectId = "other")))).single())
        assertEquals(Fault.Corrupt, faults(read(stored().copy(payload = "{"))).single())
        assertEquals(Fault.Conflict, faults(read(conflicts = setOf("p"))).single())
        assertEquals(Fault.Conflict, faults(read(conflicts = setOf("timeline-p"))).single())
        assertTrue(Fault.NoEras in faults(read(stored(axis.copy(eras = emptyList())))))
    }

    @Test fun diagnosticsIncludeRepeatedIdsBadErasDatesAndStaleOrder() {
        val invalid = axis.copy(eras = axis.eras + axis.eras, pendingEvents = listOf(PendingEvent("meet")),
            events = listOf(meet, letter.copy(stamp = day.copy(eraId = "missing")),
                TimelineEvent("bad", day.copy(month = 0))))
        val issues = (read(stored(invalid)) as MainlineRead.Blocked).issues
        assertEquals(setOf(Timeline.DEFAULT_ERA_ID, "meet"), issues.filter { it.fault == Fault.DuplicateId }.map { it.id }.toSet())
        assertTrue(MainlineRead.Issue(Fault.UnknownEra, "letter", "missing") in issues)
        assertTrue(issues.any { it.id == "bad" && it.fault == Fault.InvalidDate })
        assertTrue(issues.any { it.fault == Fault.InvalidOrder })
    }

    @Test fun oldPayloadWithoutTimestampsOrExplicitEraIsStableAndKeepsYearPrecision() {
        val raw = """{"projectId":"p","events":[{"id":"year","stamp":{"year":630}}]}"""
        val row = stored().copy(payload = raw, clientUpdatedAt = 42)
        val ready = read(row) as MainlineRead.Ready
        assertEquals(ready.axis, (read(row) as MainlineRead.Ready).axis)
        assertEquals(Stamp(year = 630), ready.axis.events.single().stamp)
        assertEquals(42L, ready.axis.updatedAt)
        val noId = row.copy(payload = raw.replace("\"id\":\"year\",", ""))
        assertEquals(Fault.MissingId, faults(read(noId)).single())
    }
}
