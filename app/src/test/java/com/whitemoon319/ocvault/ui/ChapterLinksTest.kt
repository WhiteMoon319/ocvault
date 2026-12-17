package com.whitemoon319.ocvault.ui

import com.whitemoon319.ocvault.data.model.*
import com.whitemoon319.ocvault.data.repo.changeVolume
import com.whitemoon319.ocvault.data.repo.reorderedArticles
import com.whitemoon319.ocvault.ui.article.dropIndex
import com.whitemoon319.ocvault.ui.article.ExportSelection
import com.whitemoon319.ocvault.ui.article.ArticleMentions
import com.whitemoon319.ocvault.ui.article.matchesChapter
import com.whitemoon319.ocvault.ui.article.distinctLabels
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Test

class ChapterLinksTest {
    private val whenAt = Stamp(year = 18, month = 2)
    private val landing = TimelineEvent("land", whenAt, "靠岸", actorIds = listOf("du"))
    private val meeting = TimelineEvent("meet", whenAt, "会面", actorIds = listOf("lin", "du"))
    private val timeline = Timeline("p", events = listOf(landing, meeting))
    private val work = StoryWork("w", "潮汐", volumes = listOf(Volume("上")))
    private val other = work.copy(id = "x", title = "归来")
    private val project = Project(id = "p", works = listOf(work, other))
    private val first = Article("1", "p", body = "信", workId = work.id, book = "上",
        chapterOutline = "埋线", linkedOcIds = listOf("du")).atEvent(landing)
    private val second = first.copy(id = "2", linkedOcIds = listOf("lin"), order = 1).atEvent(meeting)

    @Test fun chapterAndDirectorySurviveSnapshotRoundTrip() {
        // 与 VaultRepo 一样写出默认值，避免同一毫秒生成的时间戳在解码时被重新计算。
        val storage = Json { encodeDefaults = true }
        assertEquals(project, storage.decodeFromString<Project>(storage.encodeToString(project)))
        assertEquals(first, storage.decodeFromString<Article>(storage.encodeToString(first)))
        assertEquals(second, storage.decodeFromString<Article>(storage.encodeToString(second)))
    }

    @Test fun oldGroupsStayUnassignedAndLegacyDatesRemainVisible() {
        val old = Json.decodeFromString<Article>("""{"id":"old","projectId":"p","book":"上","stamp":{"year":18,"month":2},"linkedOcIds":["lin"]}""")
        val p = Json.decodeFromString<Project>("""{"id":"p","volumes":[{"name":"旧卷"}]}""")
        assertNull(old.workId)
        assertNull(old.eventId)
        assertEquals(listOf("lin"), old.linkedOcIds)
        assertEquals(listOf("旧卷", "上"), p.directory(null, listOf(old, first)).map { it.name })
        assertEquals(listOf(old), ChapterTimeline(timeline).byEvent(listOf(old))["land"])
        assertEquals(listOf(old), ChapterTimeline(timeline).byEvent(listOf(old))["meet"])
    }

    @Test fun sameDayIsNotSameEventAndLinksAreIndependent() {
        val linked = ChapterTimeline(timeline).byEvent(listOf(first, second, first.copy(projectId = "foreign")))
        assertEquals(listOf(first), linked["land"])
        assertEquals(listOf(second), linked["meet"])
        assertEquals(listOf("lin"), second.atEvent(landing).linkedOcIds)
        assertEquals(listOf("du"), first.atEvent(null).linkedOcIds)
        assertNull(first.atEvent(null).stamp)
        assertNull(first.atEvent(null).eventId)
        assertNull(ChapterTimeline(timeline).event(first.copy(projectId = "other")))
    }

    @Test fun movedEventFollowsIdAndDeletedEventNeverRebindsByDate() {
        val later = landing.copy(stamp = Stamp(year = 21))
        val moved = ChapterTimeline(timeline.copy(events = listOf(later, meeting)))
        assertEquals(later.stamp, moved.moment(first))
        val missing = ChapterTimeline(timeline.copy(events = listOf(meeting)))
        assertNull(missing.moment(first))
        assertTrue(missing.byEvent(listOf(first))["meet"]!!.isEmpty())
        assertEquals(first, missing.byEvent(listOf(first.atEvent(meeting)))["meet"]!!.single().atEvent(landing))
    }

    @Test fun sameVolumeNameIsScopedToOneWork() {
        val unrelated = first.copy(id = "3", workId = other.id, book = "下")
        val list = listOf(first, second, unrelated, first.copy(id = "4", workId = null, book = "下"))
        assertEquals(listOf("上"), project.directory(work.id, list).map { it.name })
        assertEquals(listOf("上", "下"), project.directory(other.id, list).map { it.name })
        assertFalse(unrelated.copy(book = "上").inVolume(project.id, work.id, "上"))
        val next = project.changeVolume("上", "序", work.id)
        assertEquals("序", next.work(work.id)!!.volumes.single().name)
        assertEquals(other, next.work(other.id))
        assertEquals("潮汐 › 上", first.pathIn(project))
        assertEquals("上", first.pathIn(project.copy(id = "other")))
    }

    @Test fun reorderingOneWorkDoesNotTouchSiblingOrChangeLinks() {
        val sibling = first.copy(id = "3", workId = other.id)
        val updates = reorderedArticles(listOf(first, second, sibling), listOf("2", "3", "1"))
        assertEquals(listOf(second.copy(order = 0), first.copy(order = 1)), updates)
    }

    @Test fun chronologicalViewFiltersByIdAndLeavesReadingOrderAlone() {
        val earlier = meeting.copy(stamp = Stamp(year = 16))
        val links = ChapterTimeline(timeline.copy(events = listOf(landing, earlier)))
        val untimed = first.copy(id = "3", linkedOcIds = listOf("lin")).atEvent(null)
        val source = listOf(untimed, first, second)
        assertEquals(listOf(second, first, untimed), links.chronology(source))
        assertEquals(listOf(second, untimed), links.chronology(source, "lin"))
        assertEquals(listOf(first), links.chronology(source, "du"))
        assertEquals(listOf(untimed, first, second), source)
    }

    @Test fun editOutlineKeepsCurrentVolumeList() {
        val changed = project.withWork(work.copy(outline = "先离开再相遇", volumes = emptyList()))
        assertEquals(work.volumes, changed.work("w")!!.volumes)
        assertEquals(project, project.withWork(other.copy(title = "潮汐")))
    }

    @Test fun explicitCastNeedsNoMentionAndCanBeRemovedWithoutChangingProse() {
        val du = Oc(id = "du", projectId = "p", name = "沈渡")
        val lin = Oc(id = "lin", projectId = "p", name = "林照夜")
        val refs = ArticleMentions(listOf(du, lin), "p")
        val both = refs.confirmLinks(first, first.copy(linkedOcIds = listOf("lin", "du")))
        assertEquals("信", both.body)
        assertEquals(listOf("lin", "du"), refs.resolve(both).linkedOcIds)
        val one = refs.confirmLinks(both, both.copy(linkedOcIds = listOf("lin")))
        assertEquals("信", one.body)
        assertEquals(first.eventId, one.eventId)
        assertEquals(listOf("lin"), one.linkedOcIds)
        val marked = first.copy(body = "@沈渡 接过信")
        assertEquals("沈渡 接过信", refs.confirmLinks(marked, marked.copy(linkedOcIds = emptyList())).body)
    }

    @Test fun searchFindsLinkedPeopleEventsAndOutlinesWithoutPuttingThemInBody() {
        val links = ChapterTimeline(timeline)
        val names = mapOf("lin" to "林照夜", "du" to "沈渡")
        assertTrue(second.matchesChapter("林照夜", names, links))
        assertFalse(first.matchesChapter("林照夜", names, links))
        assertTrue(first.matchesChapter("靠岸", names, links))
        assertFalse(second.matchesChapter("靠岸", names, links))
        assertTrue(first.matchesChapter("埋线", names, links))
    }

    @Test fun eventViewInterleavesLegacyAndExplicitLinksInManuscriptOrder() {
        val explicit = first.atEvent(timeline.events.first { it.id == "land" })
        val legacy = explicit.copy(id = "old", eventId = null)
        val chapters = listOf(legacy, explicit, legacy.copy(id = "last"))
        val links = ChapterTimeline(timeline).byEvent(chapters)
        assertEquals(chapters, links["land"])
        assertEquals(listOf(legacy, chapters.last()), links["meet"])
    }

    @Test fun pickerDistinguishesIdenticalLabelsAndKeepsUniqueLabelsReadable() {
        val entries = listOf("abc" to "同名", "def" to "同名", "x" to "唯一")
        val labels = entries.distinctLabels().toMap()
        assertNotEquals(labels["abc"], labels["def"])
        assertEquals("唯一", labels["x"])
    }

    @Test fun editingPlotCannotRecreateAnEventRemovedDuringSync() {
        val changed = landing.copy(title = "新名")
        assertNull(timeline.copy(events = listOf(meeting)).replaceWorkEvent(landing, changed))
        assertNull(timeline.replaceWorkEvent(landing.copy(title = "旧版"), changed))
        assertNull(timeline.replaceWorkEvent(null, changed))
        val result = timeline.replaceWorkEvent(landing, changed)!!
        assertEquals("新名", result.events.first().title)
        assertEquals(meeting, result.events.last())
    }

    @Test fun deletingEventRequiresOriginalAndKeepsOtherUpdates() {
        val latest = timeline.copy(events = listOf(landing.copy(title = "新"), meeting))
        assertNull(latest.replaceWorkEvent(landing, null))
        assertNull(latest.replaceWorkEvent(null, null))
        val saved = latest.replaceWorkEvent(meeting, null)!!
        assertEquals(latest.events.take(1), saved.events)
        assertNull(saved.replaceWorkEvent(meeting, null))
        assertNull(saved.replaceWorkEvent(meeting, meeting.copy(title = "旧稿")))
    }

    @Test fun workDraftMergesUnrelatedEditsButRejectsSameFieldChanges() {
        val latest = work.copy(ocIds = listOf("du"))
        val draft = work.copy(outline = "海潮")
        assertEquals(latest.copy(outline = "海潮"), latest.applyDraft(work, draft))
        assertNull(latest.copy(outline = "灯塔").applyDraft(work, draft))
        assertNull(other.applyDraft(work, draft))
    }

    @Test fun planAndClueMergesProtectConcurrentChangesAndDeletions() {
        val one = WorkPlan(title = "A")
        val two = WorkPlan(title = "B")
        val clue = WorkClue(title = "C")
        val base = work.copy(plans = listOf(one, two), clues = listOf(clue))
        val latest = base.copy(plans = listOf(one, two.copy(text = "remote")))
        val edited = one.copy(text = "local")
        val draft = base.copy(plans = listOf(edited, two))
        assertEquals(listOf(edited, latest.plans.last()), latest.applyDraft(base, draft)?.plans)
        assertNull(base.copy(plans = listOf(two)).applyDraft(base, draft))
        assertNull(base.copy(clues = listOf(clue.copy(text = "remote"))).applyDraft(base, base.copy(clues = emptyList())))
    }

    @Test fun exportSelectionTracksIdentityContentsAndOrder() {
        val selected = ExportSelection("du", listOf(first))
        assertNotEquals(selected, ExportSelection(null, listOf(first)))
        assertNotEquals(selected, ExportSelection(null, listOf(first, second)))
        assertNotEquals(selected, selected.copy(chapters = listOf(first.copy(body = "新稿"))))
        assertNotEquals(ExportSelection(null, listOf(first, second)), ExportSelection(null, listOf(second, first)))
    }

    @Test fun dragUsesVisibleCentersAcrossUnequalChapterHeights() {
        val rows = listOf(4 to 38f, 5 to 178f, 6 to 318f)
        assertEquals(4, dropIndex(rows, 4, 63f))
        assertEquals(5, dropIndex(rows, 4, 120f))
        assertEquals(4, dropIndex(rows, 6, -280f))
        assertEquals(1, dropIndex(rows, 1, 10f))
    }
}
