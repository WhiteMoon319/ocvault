package com.whitemoon319.ocvault.data.model

import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Test

class EventEditTest {
    private val day = Stamp(Timeline.DEFAULT_ERA_ID, 630, 8, 10)
    private val oc = Oc(id = "a", projectId = "p", role = "配角")
    private val world = WorldEntry(id = "w", projectId = "p", content = "闭港")
    private fun axis(first: String = "z", last: String = "a", reverse: Boolean = false,
        end: String = "配角", content: String = "闭港"): Timeline {
        fun row(id: String, role: String, body: String) = TimelineEvent(id, day, "同名",
            overrides = mapOf(oc.id to mapOf("role" to role, "_free" to id), world.id to mapOf("content" to body)))
        val rows = listOf(row(first, "主角", "开港"), row(last, end, content))
        return Timeline("p", events = if (reverse) rows.reversed() else rows,
            dayOrders = listOf(DayOrder(day, listOf(listOf(first), listOf(last)))))
    }
    private fun Timeline.open(who: String, id: String) = requireNotNull(EventEdit.open(this, who, day, id))
    private val codec = Json { encodeDefaults = true }
    private fun Timeline.reload() = codec.decodeFromString<Timeline>(codec.encodeToString(this))
    private fun Timeline.row(id: String) = events.single { it.id == id }

    @Test fun untouchedHistorySurvivesRoundTripAcrossIdsAndListOrders() {
        for ((first, last) in listOf("z" to "a", "a" to "z")) for (reverse in listOf(true, false)) {
            for (end in listOf("配角", "反派", "书记", "使节")) {
                val who = if (end in listOf("书记", "使节")) oc.copy(role = "书记") else oc
                val t = axis(first, last, reverse, end)
                val edit = t.open(who.id, last)
                val saved = edit.edit(who, edit.project(who).copy(subtitle = "在任"))!!.reload()
                assertEquals(t.row(first), saved.row(first))
                assertEquals("主角", saved.open(who.id, first).project(who).role)
                assertEquals(mapOf("role" to end, "_free" to last, "subtitle" to "在任"), saved.row(last).overrides[who.id])
                assertEquals(t.dayOrders, saved.dayOrders)
            }
            for (body in listOf("闭港", "限航")) {
                val t = axis(first, last, reverse, content = body)
                val edit = t.open(world.id, last)
                val saved = edit.edit(world, edit.project(world).copy(category = "港城"))!!.reload()
                assertEquals(t.row(first), saved.row(first))
                assertEquals("开港", saved.open(world.id, first).project(world).content)
                assertEquals(mapOf("content" to body, "category" to "港城"), saved.row(last).overrides[world.id])
            }
        }
    }

    @Test fun sameTitleEditAndClearStayOnSelectedIdEvenWithoutOrder() {
        for (t in listOf(axis(), axis().copy(dayOrders = emptyList()))) for (id in listOf("a", "z")) {
            val other = if (id == "a") "z" else "a"
            val edit = t.open(oc.id, id)
            assertEquals(t.dayOrders.isEmpty(), edit.unordered)
            val next = edit.edit(oc, edit.project(oc).copy(role = "反派"))!!.reload()
            assertEquals("反派", next.row(id).overrides[oc.id]?.get("role"))
            assertEquals(t.row(other), next.row(other))
            for (target in listOf(oc.id, world.id)) {
                val cleared = next.open(target, id).clear()!!.reload()
                assertEquals(next.row(id).overrides - target, cleared.row(id).overrides)
                assertEquals(t.row(other), cleared.row(other))
                assertEquals(t.dayOrders, cleared.dayOrders)
                assertEquals(2, cleared.events.size)
            }
        }
    }

    @Test fun autosavesAndUndoUseInitialSourcesIncludingRedundantExplicitValues() {
        val t = axis(end = "主角")
        val edit = t.open(oc.id, "a")
        val shown = edit.project(oc)
        val first = edit.edit(oc, shown.copy(role = "反派"))!!
        val second = edit.submitted(first).edit(oc, shown.copy(role = "", subtitle = "甲"))!!
        assertEquals("", second.row("a").overrides[oc.id]?.get("role"))
        val undo = edit.submitted(second).edit(oc, shown)!!
        assertEquals(t.events.map { it.overrides }, undo.events.map { it.overrides })
        assertEquals(undo, edit.submitted(undo).edit(oc, shown))
    }

    @Test fun simultaneousConflictCannotSilentlyInvalidateGroups() {
        val t = axis(end = "主角", content = "开港").let { a -> a.copy(
            events = a.events.map { it.copy(overrides = it.overrides + (oc.id to mapOf("role" to "主角"))) },
            dayOrders = listOf(DayOrder(day, listOf(listOf("a", "z"))))) }
        val edit = t.open(oc.id, "z")
        assertTrue(edit.simultaneous)
        assertNull(edit.edit(oc, edit.project(oc).copy(role = "反派")))
        val changed = edit.edit(oc, edit.project(oc).copy(subtitle = "在任"))!!
        assertEquals(t.row("a"), changed.row("a"))
        assertEquals(t.dayOrders.single().groups, DayIndex(changed).groups(day))
        assertNull(EventEdit.open(t, oc.id, day, null))
    }

    @Test fun missingMovedDuplicateAndForeignSourcesCannotRedirectAWriting() {
        val t = axis()
        assertNull(EventEdit.open(t, oc.id, day, "missing"))
        assertNull(EventEdit.open(t, oc.id, day.copy(day = 11), "a"))
        assertNull(EventEdit.open(t.copy(events = t.events + t.row("a")), oc.id, day, "a"))
        assertNull(t.open(oc.id, "a").edit(oc, oc.copy(id = "b")))
        assertNull(t.open(world.id, "a").edit(world.copy(projectId = "b"), world))
    }

    @Test fun newIndependentSourceDoesNotAttachToExistingWorld() {
        val old = TimelineEvent("old", day, overrides = mapOf("other" to mapOf("content" to "旧")))
        val t = Timeline("p", events = listOf(old))
        val edit = EventEdit.open(t, world.id, day, null)!!
        assertEquals(t, edit.edit(world, world))
        val first = edit.edit(world, world.copy(content = ""))!!
        val last = edit.submitted(first).edit(world, world.copy(content = "", category = "城"))!!
        assertEquals(old, last.events.first())
        assertEquals(2, last.events.size)
        assertEquals(mapOf("content" to "", "category" to "城"), last.row(edit.event.id).overrides[world.id])
    }
}
