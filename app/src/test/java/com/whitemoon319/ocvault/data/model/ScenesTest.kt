package com.whitemoon319.ocvault.data.model

import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Test

class ScenesTest {
    private val meet = TimelineEvent("meet", Stamp("base", 630, 8, 10), "会盟", listOf("a", "b"))
    private val split = TimelineEvent("split", Stamp("base", 630, 9, 1), "决裂", listOf("a", "b"))
    private val axis = Timeline("p", listOf(Era("base"), Era("other", "北朔", 625)), listOf(meet, split))
    private val order = EventOrder(meet.id, split.id)
    private val draft = PendingEvent("letter", "收到密信", order)
    private val planned = PendingEdit(axis, null, draft).apply(axis, 10)!!
    private val date = Stamp("other", 6, 8, 12)
    private val promote = PendingEdit(planned, draft, draft, date)
    private val card = ChapterScene("post", title = "归来", viewpointId = "a", eventId = "letter")
    private val flashback = ChapterScene("past", title = "回忆", eventId = meet.id)
    private val first = Article("one", "p", "上", "未动正文", workId = "w", eventId = meet.id, scenes = listOf(card, flashback))
    private val second = first.copy(id = "two", title = "下", order = 1, scenes = listOf(card.copy(id = "again")))
    private val codec = Json { encodeDefaults = true; explicitNulls = false }

    @Test fun oldManuscriptsAndTimelinesNeedNoInventedDateOrScene() {
        val a = Json.decodeFromString<Article>("""{"id":"old","body":"原稿"}""")
        val t = Json.decodeFromString<Timeline>("""{"projectId":"p"}""")
        assertEquals("原稿", a.body); assertTrue(a.scenes.isEmpty()); assertTrue(t.pendingEvents.isEmpty())
        assertFalse(Json.decodeFromString<WorkClue>("""{"title":"旧线索"}""").intentionalReverse)
    }

    @Test fun undatedTitleAloneHasNoEffectiveEventOrFallbackToChapter() {
        val only = draft.copy(order = EventOrder())
        val changed = PendingEdit(axis, null, only).apply(axis)!!
        assertEquals(axis.events, changed.events)
        assertEquals(axis.eras, changed.eras)
        assertNull(SceneIndex(changed).reading(card, listOf("a"), emptyList(), emptyList()))
        assertNull(ChapterTimeline(changed).byEvent(listOf(first))[draft.id])
        assertEquals(meet.stamp, ChapterTimeline(changed).moment(first))
        assertNull(PendingEdit(axis, null, only.copy(title = " ")).apply(axis))
        assertNull(PendingEdit(axis, null, draft, date).apply(axis))
        assertNull(changed.replaceWorkEvent(null, split.copy(id = only.id)))
    }

    @Test fun twoChaptersResolveTheSameIdOnOneConfirmedWriteAndRetryDoesNothing() {
        val result = promote.apply(planned, 11)!!
        assertEquals(3, result.events.size); assertTrue(result.pendingEvents.isEmpty())
        val event = result.events.single { it.id == draft.id }
        assertEquals(date, event.stamp); assertEquals(order, event.orderBounds); assertTrue(event.actorIds.isEmpty())
        assertNull(promote.apply(result)); assertNull(PendingEdit(result, draft, draft, date).apply(result))
        val articles = listOf(first, second, second.copy(id = "foreign", projectId = "q"))
        val index = ChapterTimeline(codec.decodeFromString<Timeline>(codec.encodeToString(result)))
        assertEquals(listOf(first, second), index.byEvent(articles)[draft.id])
        assertEquals(listOf(first, second), index.byEvent(articles)[meet.id])
        assertEquals(meet.stamp, index.moment(first)); assertEquals(first, codec.decodeFromString<Article>(codec.encodeToString(first)))
    }

    @Test fun staleDateTitleProjectAndMissingOrAmbiguousBoundsFailClosed() {
        assertNull(promote.apply(planned.copy(projectId = "q")))
        assertNull(promote.apply(planned.copy(events = listOf(meet, split.copy(stamp = date)))))
        assertNull(promote.apply(planned.copy(pendingEvents = listOf(draft.copy(title = "别的事")))))
        assertNull(promote.copy(next = draft.copy(title = "换名")).apply(planned))
        assertNull(PendingEdit(planned, null, draft).apply(planned))
        assertNull(PendingEdit(planned, draft, draft.copy(id = "swap")).apply(planned))
        assertNull(SceneIndex(planned.copy(pendingEvents = listOf(draft, draft))).draft(draft.id))
        val clash = SceneIndex(planned.copy(events = planned.events + meet.copy(id = draft.id)))
        assertFalse(clash.has(draft.id))
        assertEquals(OrderIssue.Missing, SceneIndex(axis.copy(events = listOf(meet, meet, split))).problem(order))
        assertEquals(OrderIssue.Missing, SceneIndex(axis.copy(events = listOf(meet))).problem(order))
        assertEquals(OrderIssue.Missing, SceneIndex(axis).problem(EventOrder("gone")))
    }

    @Test fun dateConstraintsRequireAWholeDayBetweenTwoKnownIntervalsAcrossEras() {
        val index = SceneIndex(axis)
        assertNull(index.problem(order, date)); assertNull(index.problem(order, date.copy(day = 31)))
        assertEquals(OrderIssue.NoGap, index.problem(EventOrder("split", "meet")))
        assertEquals(OrderIssue.NoGap, index.problem(EventOrder("meet", "meet")))
        assertEquals(OrderIssue.NoGap, SceneIndex(axis.copy(events = listOf(meet, split.copy(stamp = date.copy(day = 11))))).problem(order))
        assertEquals(OrderIssue.NoGap, SceneIndex(axis.copy(events = listOf(meet.copy(stamp = meet.stamp.copy(day = 0)), split))).problem(order))
        for (d in listOf(date.copy(day = 10), meet.stamp, split.stamp, date.copy(year = 7)))
            assertEquals(OrderIssue.Outside, index.problem(order, d))
        for (d in listOf(date.copy(year = 0), date.copy(day = 0), date.copy(eraId = "missing"), date.copy(eraId = ""),
            date.copy(month = 13), date.copy(day = 32), date.copy(year = Long.MAX_VALUE))) {
            assertEquals(OrderIssue.InvalidDate, index.problem(order, d)); assertNull(promote.copy(date = d).apply(planned))
        }
    }

    @Test fun deletingDraftLeavesAnExplicitBrokenLinkThatCannotFallBackByName() {
        val cleared = PendingEdit(planned, draft, null).apply(planned)!!
        val same = cleared.copy(events = cleared.events + TimelineEvent(title = draft.title, stamp = date))
        assertNull(SceneIndex(same).event(card.eventId))
        assertEquals(ManuscriptIssue.MissingEvent, manuscriptCheck(StoryWork("w", "书"), listOf(first), same,
            setOf("a", "b"), emptySet(), emptyList(), emptySet()).single().issue)
    }

    @Test fun flashbacksKeepHistoricalNamesAndAddressesAndDoNotTransferTextOrEventDates() {
        val people = listOf(Oc("a", "p", "甲"), Oc("b", "p", "乙"), Oc("outside", "q", "丙"))
        val bond = Relation("r", "p", "a", "b", type = "盟友", startEventId = "meet", fromAddress = "殿下",
            phases = listOf(RelationPhase(name = "反目", eventId = "split", fromAddress = "阁下")))
        val updated = axis.copy(events = listOf(meet, split.copy(overrides = mapOf("b" to mapOf("name" to "新名")))))
        val later = card.copy(eventId = "split")
        val index = SceneIndex(updated)
        fun read(c: ChapterScene) = index.reading(c, emptyList(), people, listOf(bond, bond.copy(projectId = "q")))!!
        assertEquals("阁下", read(later).relations.single().fromAddress); assertEquals("新名", read(later).cast["b"]?.name)
        assertEquals("殿下", read(flashback).relations.single().fromAddress); assertEquals("乙", read(flashback).cast["b"]?.name)
        assertNull(read(later).cast["outside"])
        val chapter = first.copy(scenes = listOf(later, flashback), eventId = null)
        val moved = chapter.copy(scenes = chapter.scenes.moveScene(later.id, 1))
        assertEquals(listOf(flashback, later), moved.scenes); assertEquals(first.body, moved.body)
        assertEquals(chapter.scenes, chapter.scenes.moveScene("other", 0)); assertEquals(chapter.scenes, chapter.scenes.moveScene(later.id, 99))
        val warning = manuscriptCheck(StoryWork("w", "书"), listOf(chapter), updated, setOf("a", "b"), emptySet(), listOf(bond), emptySet()).single()
        assertEquals(ManuscriptIssue.Address, warning.issue); assertEquals("a" to "b", warning.pair)
        assertEquals(listOf(meet.stamp, split.stamp), updated.events.map { it.stamp })
    }

    @Test fun aDatedEventKeepsBoundsUntilTheyAreExplicitlyChangedOrCleared() {
        val result = promote.apply(planned)!!
        val e = result.events.last()
        assertNull(result.replaceWorkEvent(e, e.copy(stamp = meet.stamp)))
        assertNull(result.replaceWorkEvent(e, e.copy(orderBounds = EventOrder(e.id))))
        val missing = result.copy(events = result.events - meet)
        assertNull(missing.replaceWorkEvent(e, e.copy(title = "复核")))
        assertNotNull(missing.replaceWorkEvent(e, e.copy(orderBounds = EventOrder(beforeId = split.id))))
        assertNotNull(missing.replaceWorkEvent(e, e.copy(orderBounds = null)))
        val ambiguous = axis.copy(eras = axis.eras + axis.eras.first())
        assertEquals(OrderIssue.Missing, SceneIndex(ambiguous).problem(order))
    }

    @Test fun sceneOnlyChaptersArePlacedOnceWithoutInventingAMainEvent() {
        val one = first.copy(eventId = null, scenes = listOf(flashback, flashback.copy(id = "another")))
        val two = second.copy(eventId = null, scenes = listOf(flashback))
        val pending = first.copy(id = "pending", eventId = null, scenes = listOf(card))
        val missing = pending.copy(id = "gone", scenes = listOf(card.copy(eventId = "gone")))
        val byDate = pending.copy(id = "old", stamp = meet.stamp)
        val sources = WorkSources(StoryWork("w", "书"), listOf(one, two, pending, missing, byDate), planned)
        assertEquals(listOf(one, two, byDate), sources.chaptersAt(meet.id))
        assertEquals(listOf(pending, missing), sources.unplaced)
        assertNull(ChapterTimeline(planned).moment(one))
        assertEquals(meet.stamp, ChapterTimeline(planned).moment(byDate))
    }

    @Test fun anchorMoveCannotBreakADatedOrPendingOrderAndClearingAllowsReattachment() {
        val dated = promote.apply(planned)!!
        val letter = dated.events.last()
        val crossing = date.copy(day = 13)
        assertEquals(1, dated.invalidatedOrders(meet.id, crossing).size)
        assertNull(dated.replaceWorkEvent(meet, meet.copy(stamp = crossing)))
        assertNotNull(dated.replaceWorkEvent(meet, meet.copy(stamp = date.copy(day = 11))))
        assertNull(planned.replaceWorkEvent(meet, meet.copy(stamp = split.stamp.copy(month = 8, day = 31))))
        val cleared = dated.replaceWorkEvent(letter, letter.copy(orderBounds = null))!!
        val reopened = cleared.events.single { it.id == letter.id }
        assertNotNull(cleared.replaceWorkEvent(reopened, reopened.copy(orderBounds = order)))
        assertNull(cleared.replaceWorkEvent(reopened, reopened.copy(orderBounds = order, stamp = date.copy(day = 0))))
        assertNotNull(cleared.replaceWorkEvent(reopened, reopened.copy(stamp = date.copy(day = 0))))
    }

    @Test fun allFourSourcesReportMissingActorsAndInvalidDatesOrOrderIndependently() {
        val dated = promote.apply(planned)!!
        val letter = dated.events.last().copy(actorIds = listOf("a", "b"))
        val book = StoryWork("w", "书", eventIds = listOf(letter.id), plans = listOf(WorkPlan(title = "纲", eventId = letter.id)))
        val chapter = first.copy(eventId = letter.id, scenes = listOf(card))
        fun inspect(t: Timeline, people: Set<String> = setOf("a", "b")) =
            manuscriptCheck(book, listOf(chapter), t, people, emptySet(), emptyList(), emptySet())
        val valid = dated.copy(events = listOf(meet, split, letter))
        val missing = inspect(valid, setOf("a"))
        assertEquals(4, missing.size)
        assertEquals(setOf("书", "纲", "上", "上 › 归来"), missing.map { it.subject.substringBeforeLast(" › ") }.toSet())
        assertTrue(missing.all { it.issue == ManuscriptIssue.MissingPerson })
        assertTrue(inspect(valid).isEmpty())
        for (invalid in listOf(valid.copy(eras = valid.eras + valid.eras.last()),
            valid.copy(events = listOf(meet.copy(stamp = date.copy(day = 13)), split, letter)))) {
            assertEquals(4, inspect(invalid).size)
            assertTrue(inspect(invalid).all { it.issue == ManuscriptIssue.InvalidOrder })
        }
    }

    @Test fun simultaneousAddressesAreSetsAndOnlyValidDatedAppearancesChangeThem() {
        val phases = listOf(RelationPhase(name = "反目", eventId = split.id, fromAddress = "阁下", toAddress = "大人"))
        val bond = Relation("r1", "p", "a", "b", type = "君臣", fromAddress = "殿下", toAddress = "大人", phases = phases)
        val other = Relation("r2", "p", "a", "b", type = "同门", fromAddress = "师兄")
        val a = first.copy(eventId = null, stamp = meet.stamp, linkedOcIds = listOf("a", "b"), scenes = emptyList())
        val b = a.copy(id = "two", title = "下", stamp = split.stamp)
        fun warnings(chapters: List<Article>, relations: List<Relation> = listOf(bond, other), t: Timeline = axis) =
            manuscriptCheck(StoryWork("w", "书"), chapters, t, setOf("a", "b"), emptySet(), relations, emptySet())
                .filter { it.issue == ManuscriptIssue.Address }
        assertTrue(warnings(listOf(a, b.copy(stamp = a.stamp))).isEmpty())
        val notices = warnings(listOf(a, b))
        assertEquals(notices, warnings(listOf(a, b), listOf(other, bond)))
        assertEquals(notices, warnings(listOf(a.atEvent(meet), b.atEvent(split))))
        assertEquals("a" to "b", notices.single().pair)
        assertTrue(listOf("殿下", "师兄", "阁下").all { it in notices.single().subject })
        for (ambiguous in listOf(b.copy(stamp = null), b.copy(stamp = split.stamp.copy(day = 0)),
            b.copy(eventId = "gone"), b.copy(linkedOcIds = listOf("a")))) {
            assertTrue(warnings(listOf(a, ambiguous)).isEmpty())
        }
        assertTrue(warnings(listOf(a, b), t = axis.copy(eras = axis.eras + axis.eras.first())).isEmpty())
    }
}
