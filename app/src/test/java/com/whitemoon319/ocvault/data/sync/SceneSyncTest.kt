package com.whitemoon319.ocvault.data.sync

import com.whitemoon319.ocvault.data.db.ItemEntity
import com.whitemoon319.ocvault.data.model.*
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Test

class SceneSyncTest {
    private val json = Json { encodeDefaults = true; explicitNulls = false }
    private val draft = PendingEvent("pending27", "未定")
    private val axis = Timeline("project27", pendingEvents = listOf(draft))
    private val date = Stamp(Timeline.DEFAULT_ERA_ID, 630L, 8, 15)
    private val done = PendingEdit(axis, draft, draft, date).apply(axis)!!
    private val chapters = listOf(ChapterScene(title = "一", eventId = draft.id), ChapterScene(title = "二", note = "作者札记"))
    private val a = Article("article27", "project27", "初稿", "原文", scenes = chapters)

    @Test fun conflictChoicesNeverSpliceOrDuplicateScenesAndCalendarTransitions() {
        val old = json.encodeToString(axis)
        val recent = json.encodeToString(done)
        val local = json.decodeFromString<Timeline>(ConflictMerge.merge(recent, old, setOf("/eras")))
        assertTrue(local.pendingEvents.isEmpty()); assertEquals(done.events, local.events)
        val remote = json.decodeFromString<Timeline>(ConflictMerge.merge(recent, old, emptySet()))
        assertTrue(remote.events.isEmpty()); assertEquals(axis.pendingEvents, remote.pendingEvents)
        val reorder = json.encodeToString(a.copy(scenes = a.scenes.reversed()))
        val proof = json.encodeToString(a.copy(body = "定稿", scenes = listOf(chapters.last())))
        val keys = ConflictMerge.choices(reorder, proof).map { it.key }
        assertTrue("/scenes" in keys); assertFalse(keys.any { it.startsWith("/scenes/") })
        val merged = json.decodeFromString<Article>(ConflictMerge.merge(reorder, proof, setOf("/scenes")))
        assertEquals(a.scenes.reversed(), merged.scenes); assertEquals("定稿", merged.body)
        assertTrue(json.decodeFromString<Article>(ConflictMerge.merge(reorder,
            """{"id":"article27","body":"旧版本"}""", emptySet())).scenes.isEmpty())
    }

    @Test fun twoMemoryDavClientsRoundTripPromotionAndRejectStaleOfflineDating() = runBlocking {
        val files = mutableMapOf<String, Pair<ByteArray, String>>()
        val one = memoryDav(files); val two = memoryDav(files)
        fun op(value: Timeline, rev: Int) = ItemEntity("local", "timeline-project27", Kind.Timeline.wire, rev = rev,
            payload = json.encodeToString(value)).toSyncOp(if (rev == 0) null else json.encodeToString(axis))
        val article = ItemEntity("local", a.id, Kind.Article.wire, payload = json.encodeToString(a)).toSyncOp(null)
        assertTrue(one.push("one", listOf(op(axis, 0), article)).results.all { it.status == "ok" })
        val remote = two.pull(0, 100).changes.associateBy { it.kind }; two.confirmPull()
        val read = json.decodeFromString<Article>(remote.getValue("article").payload.toString())
        assertEquals(a, read); assertEquals(axis, json.decodeFromString<Timeline>(remote.getValue("timeline").payload.toString()))
        assertNull(op(done, 1).basePayload)
        assertEquals("ok", one.push("one", listOf(op(done, 1))).results.single().status)
        val other = PendingEdit(axis, draft, draft, date.copy(day = 16)).apply(axis)!!
        assertEquals("conflict", two.push("two", listOf(op(other, 1))).results.single().status)
        val result = json.decodeFromString<Timeline>(two.pull(0, 100).changes.single { it.kind == "timeline" }.payload.toString())
        two.confirmPull()
        assertEquals(done, result); assertEquals(date, SceneIndex(result).event(read.scenes.first().eventId)?.stamp)
        assertEquals(listOf(read), ChapterTimeline(result).byEvent(listOf(read))[draft.id])
    }
}
