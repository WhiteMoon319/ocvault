package com.whitemoon319.ocvault.data.roleplay

import com.whitemoon319.ocvault.data.ai.payload
import com.whitemoon319.ocvault.data.model.*
import org.junit.Assert.*
import org.junit.Test
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/** The event IDs deliberately sort in the opposite order. */
class EventMomentTest {
    private val day = Stamp("base", 630, 8, 10)
    private val meeting = TimelineEvent(id = "meet", stamp = day, title = "两国会盟",
        actorIds = listOf("a", "b"), overrides = mapOf("a" to mapOf("role" to "盟使")))
    private val letter = TimelineEvent(id = "letter", stamp = day, title = "密信送达", actorIds = listOf("a"))
    private val events = listOf(meeting, letter)
    private val axis = Timeline("p", listOf(Era("base", "公元", 1), Era("other", "旧纪元", 625)), events)
    private val a = Oc(id = "a", projectId = "p", name = "甲", role = "书记", birth = Stamp("base", 610, 8, 10))
    private val b = Oc(id = "b", projectId = "p", name = "乙")
    private val bond = Relation("bond", "p", "a", "b", startEventId = meeting.id)
    private val secret = Perspective("甲收到密约", day, eventId = letter.id, eventDigest = letter.digest())
    private val archive = CharacterArchive(Project(id = "p"), a, mapOf("a" to a, "b" to b), axis,
        listOf(bond), emptyList(), emptyList(), emptyList(), listOf(KnowledgeNote("n", "p", "a", secret)), false)

    private val order = listOf(listOf("meet"), listOf("letter"))
    private val story = archive.copy(timeline = DayIndex(axis).preview(day, order)!!)
    private val before = SliceAnchor(day, true, "meet")
    private val middle = SliceAnchor(day, false, "meet")
    private val end = SliceAnchor(day, false, "letter")
    private fun CharacterArchive.at(point: SliceAnchor) = (resolve(point) as SliceResult.Ready).value

    @Test fun treatyThenLetterWithBirthdayAndOnlyOneRecipient() {
        assertEquals(archive.at(SliceAnchor(day, true)), story.at(before))
        val now = story.at(middle)
        assertEquals(now, story.at(end.copy(before = true)))
        assertEquals("盟使", now.role)
        assertNull(now.age)
        assertEquals(listOf(bond.id), now.relations.map { it.id })
        assertEquals(listOf(meeting.id), now.experiences.map { it.id })
        assertTrue(now.known.isEmpty())
        assertEquals(20, story.at(end).age)
        assertEquals(listOf(secret.text), story.at(end).known.map { it.text })
        assertTrue(story.copy(subject = b).at(end).known.isEmpty())
    }

    @Test fun unresolvedOrMovedIdBlocksPreciseLookupWithoutChangingWholeDay() {
        assertEquals(SliceAnchor(day), Json.decodeFromString<SliceAnchor>("""{"stamp":${Json.encodeToString(day)}}"""))
        for (source in listOf(archive, story.copy(timeline = story.timeline.copy(events = listOf(letter))),
            story.copy(timeline = story.timeline.copy(events = listOf(meeting.copy(stamp = day.copy(day = 11)), letter))))) {
            assertTrue(source.resolve(middle) is SliceResult.Blocked)
            assertNull(source.casting(middle))
            assertTrue(source.knownAt(middle).isEmpty())
            assertNull(source.compareMoments(middle, end, emptyList()))
            assertEquals(listOf(secret.text), source.at(SliceAnchor(day)).known.map { it.text })
        }
        assertNull(story.copy(incomplete = true).casting(middle))
        assertNull(SliceClock(axis.eras, middle).cutoff)
    }

    @Test fun simultaneousCannotSplitTheMeetingAndLetter() {
        val same = archive.copy(timeline = DayIndex(axis).preview(day, listOf(order.flatten()))!!)
        assertEquals(same.at(end), same.at(middle))
        assertEquals(same.at(before), same.at(end.copy(before = true)))
        assertEquals(listOf(secret.text), same.at(middle).known.map { it.text })
        assertEquals(20, same.at(middle).age)
    }

    @Test fun aCitationFromYesterdayCannotPinDateOnlyKnowledgeToThisMorning() {
        val past = day.copy(day = 9)
        val old = TimelineEvent("yesterday", past)
        val facts = listOf(Perspective("明日公开", day.copy(day = 11)), Perspective("不明时辰", day),
            Perspective("仅有旧证", day, eventId = old.id, eventDigest = old.digest()),
            Perspective("当日遗忘", past, day), Perspective("昨日已知", past))
        val source = story.copy(timeline = story.timeline.copy(events = events + old),
            knowledge = facts.mapIndexed { i, f -> KnowledgeNote("n$i", "p", "a", f) })
        assertEquals(setOf("当日遗忘", "昨日已知"), source.at(before).known.map { it.text }.toSet())
        assertEquals(listOf("昨日已知"), source.at(middle).known.map { it.text })
        assertEquals(setOf("不明时辰", "仅有旧证", "昨日已知"), source.at(end).known.map { it.text }.toSet())
        val changes = source.compareMoments(before, middle, emptyList())!!
        assertTrue(changes.uncertain)
        assertFalse(changes.rows.any { it.kind == TraceKind.Forgotten })
        assertTrue(source.compareMoments(before, end, emptyList())!!.rows.any { it.kind == TraceKind.Forgotten })
    }

    @Test fun noPrematureRelationshipPhaseOrImpliedDateOnlyEnding() {
        val phase = RelationPhase(name = "决裂", eventId = "letter", fromAddress = "阁下")
        val source = story.copy(relations = listOf(bond.copy(fromAddress = "殿下", phases = listOf(phase))))
        assertEquals("殿下", source.at(middle).relations.single().address)
        assertEquals("阁下", source.at(end).relations.single().address)
        val uncertain = story.copy(relations = listOf(bond.copy(startEventId = null, until = day)))
        assertTrue(uncertain.at(middle).relations.isEmpty())
        assertFalse(uncertain.compareMoments(before, middle, emptyList())!!.rows.any { it.kind == TraceKind.Bond })
    }

    @Test fun eventAndKnowledgeChangesKeepTheirSources() {
        val trace = story.compareMoments(before, middle, emptyList())!!
        for (kind in listOf(TraceKind.Role, TraceKind.Bond, TraceKind.Experience)) {
            assertEquals(listOf("meet"), trace.rows.single { it.kind == kind }.events)
        }
        assertFalse(trace.rows.any { it.kind == TraceKind.Learned })
        val next = story.compareMoments(middle, end, emptyList())!!
        val learned = next.rows.single { it.kind == TraceKind.Learned }
        assertEquals(listOf("letter"), learned.events)
        assertEquals("n", learned.noteId)
        assertEquals(secret.text, learned.to)
        val stale = story.copy(timeline = story.timeline.copy(events = listOf(meeting, letter.copy(title = "改写"))))
            .compareMoments(before, end, emptyList())!!
        assertEquals("n", stale.stale.single().id)
        assertFalse(stale.rows.any { it.kind == TraceKind.Learned })
    }

    @Test fun bothProvidersAndGroupRequestsUseOnlyTheSpeakersAuthorizedSlice() {
        for (anchor in listOf(before, middle, end)) {
            val casts = listOf(a, b).map { story.copy(subject = it).casting(anchor)!! }
            val room = GroupRoom("meeting28", "p", "会盟", anchor, axis.eras.first(),
                casts.map { it.groupMember(it.options.indices.toList()) }, setOf("a", "b"), "旁白", 1)
            val group = GroupThread(room, emptyList())
            for (cast in casts) {
                val session = cast.freeze(cast.options.indices.toList(), "")
                for (model in listOf(null, "custom")) {
                    val one = RoleplayPrompt.build(session, emptyList(), "你好").payload(model)
                    val many = group.request(cast.ocId).payload(model)
                    for (text in listOf(one, many).map { it.toString() }) {
                        assertEquals(anchor == end && cast.ocId == "a", secret.text in text)
                        if (anchor != end || cast.ocId == "b") assertFalse(letter.title in text)
                        assertFalse("\"letter\"" in text)
                    }
                }
            }
        }
    }

    @Test fun changingThePreviewCannotRewriteFrozenOldOrNewSessions() {
        val old = archive.casting(SliceAnchor(day))!!.let { it.freeze(it.defaults, "") }
        val fixed = story.casting(middle)!!.let { it.freeze(it.defaults, "") }
        val changed = story.copy(timeline = DayIndex(axis).preview(day, order.reversed())!!)
        assertEquals(listOf(secret.text), changed.at(middle).known.map { it.text })
        val json = Json { encodeDefaults = true }
        for (session in listOf(old, fixed)) {
            val restored = json.decodeFromString<RoleplaySession>(json.encodeToString(session))
            assertEquals(session, restored)
            assertEquals(session == old, secret.text in RoleplayPrompt.system(restored))
        }
    }

    @Test fun neitherStartNorExpiryOfAPermissionCanBeGuessed() {
        for (rule in listOf(PlayVisibility(from = day), PlayVisibility(until = day), PlayVisibility(hidden = true))) {
            val subject = a.copy(playVisibility = mapOf("role" to rule))
            val cast = story.copy(subject = subject).casting(middle)!!
            assertTrue(cast.options.none { it.kind == TraitKind.Role })
        }
    }

    @Test fun sceneAndCharacterViewFollowTheSameEventWithoutLeakingFutureChapters() {
        val source = story.copy(articles = listOf(
            Article("first", "p", "誓言", stamp = day, eventId = "meet"),
            Article("second", "p", "信件", stamp = day, eventId = "letter"),
            Article("third", "p", "后记", stamp = day)))
        val scene = ChapterScene(eventId = "meet", viewpointId = "a")
        fun read(axis: Timeline, before: Boolean) = SceneIndex(axis).reading(scene, emptyList(), listOf(a, b), listOf(bond), before)!!
        assertEquals("书记", read(story.timeline, true).cast.getValue(a.id).role)
        assertTrue(read(story.timeline, true).relations.isEmpty())
        val reference = read(story.timeline, false)
        assertEquals(middle, reference.anchor)
        assertEquals(source.at(middle).role, reference.cast.getValue(a.id).role)
        assertEquals(bond.id, reference.relations.single().id)
        assertEquals(listOf("meet"), reference.events.map { it.id })
        assertEquals(listOf("誓言"), source.at(middle).articleTitles)
        assertEquals(3, source.at(end).articleTitles.size)
        assertEquals(SliceAnchor(day), read(axis, false).anchor)
        assertEquals(2, read(axis, false).events.size)
    }

    @Test fun worldProjectionDoesNotSortAnAlreadyFilteredSubsetById() {
        val world = WorldEntry("w", "p", title = "故国", linkedOcIds = listOf("a", "b"))
        val meet = meeting.copy(overrides = meeting.overrides + ("w" to mapOf("title" to "盟国")))
        val mail = letter.copy(overrides = mapOf("w" to mapOf("title" to "新国")))
        val late = TimelineEvent("dusk", day)
        val full = axis.copy(events = listOf(mail, late, meet), dayOrders = listOf(DayOrder(day, order + listOf(listOf("dusk")))))
        val note = WorldNote("world-note", "p", "w", "w", NoteKind.Fact, "信件", "信中地名", eventId = "letter", confirmed = true)
        val doc = Article("d", "p", "密信正文", eventId = "letter", linkedWorldIds = listOf("w"))
        val index = WorldIndex(world, listOf(world), listOf(a,b), listOf(doc), full, listOf(note))
        val source = archive.copy(timeline = full, worlds = listOf(world), worldData = listOf(world), worldNotes = listOf(note))
        for ((point, name) in listOf(before to "故国", middle to "盟国", end to "新国")) {
            val snap = WorldSnapshot(index, point)
            assertEquals(name, snap.entries.getValue("w").title)
            assertEquals(name, full.worldsAt(listOf(world), point).single().title)
            assertEquals(name, source.at(point).worlds.single().title)
            assertEquals(point == end, snap.docs.isNotEmpty())
            assertEquals(point == end, snap.notes.isNotEmpty())
            val scoped = source.casting(point, "w")!!
            assertTrue(name in scoped.options.toString())
            assertEquals(point == end, note.text in scoped.options.toString())
        }
    }

    @Test fun deferredSearchDoesNotBypassTheSelectedGroup() {
        for (who in listOf(a, b)) for (point in listOf(before, middle, end)) {
            val cast = story.copy(subject = who).casting(point)!!
            val details = cast.options.indices.filter { cast.options[it].sliceTool != null }
            val search = SliceSearch(cast.freeze(details, "", onDemand = details))
            val learned = who == a && point == end
            assertEquals(learned, SliceTool.Knowledge in search.available)
            val old = KnowledgeNote("old", "p", who.id, Perspective("都城在北", day.copy(day = 9)))
            val extra = story.copy(subject = who, knowledge = story.knowledge + old).casting(point)!!
            val allowed = extra.options.indices.filter { extra.options[it].sliceTool == SliceTool.Knowledge }
            val lookup = SliceSearch(extra.freeze(allowed, "", onDemand = allowed))
            assertTrue(lookup.find(SliceTool.Knowledge, "都城").isNotEmpty())
            assertEquals(learned, lookup.find(SliceTool.Knowledge, "密约").isNotEmpty())
        }
    }

    @Test fun rulerCitationDoesNotMoveAManualTenureToTheMorning() {
        val country = WorldEntry("realm", "p", title = "周")
        val term = ReignPeriod("使节", day, office = true, rulerId = a.id, sourceId = meeting.id)
        val tables = listOf(CountryReigns("p", country.id, periods = listOf(term)))
        val source = story.copy(worldData = listOf(country))
        val pending = source.compareMoments(before, middle, tables)!!.rows.single { it.termId == term.id }
        assertEquals(TraceKind.Pending, pending.kind)
        val change = source.compareMoments(before, end, tables)!!.rows.single { it.kind == TraceKind.Office }
        assertEquals(country.id, change.countryId)
        assertEquals(term.id, change.termId)
        assertEquals(listOf(meeting.id), change.events)
    }

    @Test fun addedUpdatedAndDeletedFieldsRetainTheCorrectSource() {
        fun edit(e: TimelineEvent, key: String, value: String) = e.copy(overrides = mapOf("a" to mapOf(key to value)))
        val first = edit(meeting, "+印信", "木印")
        val second = edit(letter, "f:ov-印信", "金印")
        val third = edit(TimelineEvent("leave", day), "-ov-印信", "")
        val full = axis.copy(events = listOf(second, third, first), dayOrders = listOf(DayOrder(day, order + listOf(listOf("leave")))))
        val source = story.copy(timeline = full)
        fun field(start: SliceAnchor, stop: SliceAnchor) = source.compareMoments(start, stop, emptyList())!!.rows.single { it.kind == TraceKind.Field }
        assertEquals(listOf("meet"), field(before, middle).events)
        assertEquals("木印", field(middle, end).from)
        assertEquals("金印", field(middle, end).to)
        assertEquals(listOf("letter"), field(middle, end).events)
        assertEquals(listOf("leave"), field(end, end.copy(eventId = "leave")).events)
        assertNull(field(end, end.copy(eventId = "leave")).to)
    }

    @Test fun aBondMayBeginAndEndOnOneDayOnlyAtSeparateConfirmedEvents() {
        val temporary = bond.copy(endEventId = letter.id)
        val source = story.copy(relations = listOf(temporary))
        assertEquals(BondIssue.Reversed, BondIndex(axis).history(temporary).issue)
        assertTrue(source.at(before).relations.isEmpty())
        assertEquals(temporary.id, source.at(middle).relations.single().id)
        assertTrue(source.at(end).relations.isEmpty())
        val together = DayIndex(axis).preview(day, listOf(order.flatten()))!!
        assertEquals(BondIssue.Reversed, BondIndex(together).history(temporary).issue)
        assertEquals(BondIssue.Reversed, BondIndex(DayIndex(axis).preview(day, order.reversed())!!).history(temporary).issue)
    }

    @Test fun twoStagesUseConfirmedOrderAndCannotShareAGroup() {
        val first = RelationPhase(name = "盟友", eventId = meeting.id, fromAddress = "殿下")
        val last = RelationPhase(name = "反目", eventId = letter.id, fromAddress = "阁下")
        val stages = bond.copy(phases = listOf(last, first))
        val source = story.copy(relations = listOf(stages))
        assertEquals("殿下", source.at(middle).relations.single().address)
        assertEquals("阁下", source.at(end).relations.single().address)
        assertEquals(BondIssue.Collision, BondIndex(axis).history(stages).issue)
        val chronicle = PairChronicle(story.timeline, "a", "b", listOf(stages), emptyList())
        assertEquals(order.flatten(), chronicle.entries.map { it.event?.id })
    }

    @Test fun projectedActorNamesAndBirthdayAgesMatchTheSelectedGroup() {
        val renamed = meeting.copy(overrides = mapOf("a" to mapOf("name" to "甲使")))
        val index = DayIndex(story.timeline.copy(events = listOf(renamed, letter)))
        assertEquals(listOf("甲使", "乙"), index.actorLabels(renamed, story.cast, index.sorted()))
        assertEquals(listOf("甲使（20）"), index.actorLabels(letter, story.cast, index.sorted()))
    }

    @Test fun disputedFieldsHaveSourcesAndNeverBecomePlayableByDisplayOrder() {
        val conflict = letter.copy(overrides = mapOf("a" to mapOf("role" to "县令")))
        val source = archive.copy(timeline = axis.copy(events = listOf(meeting, conflict)))
        val dayEnd = SliceAnchor(day)
        val trace = source.compareMoments(dayEnd.copy(before = true), dayEnd, emptyList())!!
        val role = trace.rows.single { it.slot == "role" }
        assertTrue(role.disputed)
        assertEquals(setOf(meeting.id, letter.id), role.events.toSet())
        assertFalse(source.casting(dayEnd)!!.options.any { it.kind == TraitKind.Role })
        val resolved = source.copy(timeline = DayIndex(source.timeline).preview(day, order)!!)
        assertTrue(resolved.casting(dayEnd)!!.options.any { it.label == "县令" })
        assertTrue(resolved.compareMoments(before, end, emptyList())!!.rows.none { it.disputed })
    }

    @Test fun withdrawalReorderAndRemovalAreDifferentReasonsForRecasting() {
        val cast = story.casting(middle)!!
        val session = cast.freeze(listOf(cast.options.indexOfFirst { it.kind == TraitKind.Role }), "")
        val hidden = story.copy(subject = a.copy(playVisibility = mapOf("role" to PlayVisibility(hidden = true))))
        val revoked = session.review(hidden)
        assertFalse(revoked.boundaryChanged)
        assertFalse(revoked.current!!.accepts(session))
        val reordered = story.copy(timeline = DayIndex(axis).preview(day, order.reversed())!!)
        assertTrue(session.review(reordered).boundaryChanged)
        assertTrue(session.review(archive).boundaryChanged)
        assertNull(session.review(archive).current)
        assertTrue(cast.accepts(session))
    }

    @Test fun stalePreciseRoomCannotContinueEvenIfThreadIsReady() {
        val cast = story.casting(middle)!!
        val room = GroupRoom("old", "p", "会盟", middle, cast.era,
            listOf(cast.groupMember(emptySet()), story.copy(subject = b).casting(middle)!!.groupMember(emptySet())),
            setOf("a", "b"), "作者", 1L, eventId = meeting.id, orderDigest = cast.orderDigest)
        assertTrue(GroupThread(room, emptyList()).ready)
        assertTrue(room.canContinue(story.timeline))
        assertFalse(room.canContinue(axis))
        assertFalse(room.canContinue(DayIndex(axis).preview(day, order.reversed())!!))
        assertTrue(room.copy(anchor = SliceAnchor(day), orderDigest = null).canContinue(axis))
    }
}
