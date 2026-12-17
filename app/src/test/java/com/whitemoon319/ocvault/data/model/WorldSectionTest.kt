package com.whitemoon319.ocvault.data.model

import com.whitemoon319.ocvault.data.roleplay.*
import com.whitemoon319.ocvault.data.sync.ConflictMerge
import com.whitemoon319.ocvault.data.sync.DiffKind
import com.whitemoon319.ocvault.data.sync.PayloadDelta
import com.whitemoon319.ocvault.data.sync.PayloadDiff
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Test

class WorldSectionTest {
    private val storage = Json { encodeDefaults = true; explicitNulls = false; ignoreUnknownKeys = true }
    private val country = WorldEntry("nation", "p", title = "旧国", content = "海边",
        sections = listOf(WorldSection("pol", "政治", "议会"), WorldSection("eco", "经济", "盐业")))
    private val at = Stamp(year = 105)
    private val economy = country.sections.last()
    private val change = TimelineEvent(stamp = at, overrides = mapOf("nation" to mapOf(economy.key to "新货币")))
    private val timeline = Timeline("p", events = listOf(change))

    @Test fun oldTextRemainsUnsplitAndTemplateIsAdditive() {
        val old = Json.decodeFromString<WorldEntry>("""{"id":"nation","projectId":"p","content":"## 旧文"}""")
        assertTrue(old.sections.isEmpty())
        val next = old.addSections(listOf("政治", " 经济 ", "", "政治")).addSections(listOf("经济"))
        assertEquals("## 旧文", next.content)
        assertEquals(listOf("政治", "经济"), next.sections.map { it.title })
        assertEquals(2, next.sections.map { it.id }.distinct().size)
        assertEquals(next, storage.decodeFromString<WorldEntry>(storage.encodeToString(next)))
    }

    @Test fun renameAndReorderDoNotMoveHistoryToAnotherSection() {
        val renamed = country.editSection(economy.copy(title = "财税")).moveSection(economy.id, -1)
        val result = timeline.worldsAt(listOf(renamed), SliceAnchor(at)).single()
        assertEquals(WorldSection("eco", "财税", "新货币"), result.sections.first())
        assertEquals(country.sections.first(), result.sections.last())
        assertTrue(timeline.sectionInUse(country.id, economy.key))
        assertFalse(timeline.sectionInUse(country.id, country.sections.first().key))
        assertEquals(result, result.moveSection(economy.id, -1))
        assertEquals(result, result.editSection(economy.copy(title = "政治")))
    }

    @Test fun changesAndExplicitEmptyBodiesRemainLocalToTheirMoment() {
        val edited = country.editSection(economy.copy(body = "新货币"))
        val diff = TimelineMath.overlayDiff(country, emptyMap(), edited)
        assertEquals(mapOf(economy.key to "新货币"), diff)
        val cleared = country.editSection(economy.copy(body = ""))
        val empty = TimelineMath.overlayDiff(country, diff, cleared)
        assertEquals("", empty[economy.key])
        val future = TimelineMath.replaceMoment(timeline, country.id, Stamp(year = 110), empty)
        assertEquals("盐业", future.worldsAt(listOf(country), SliceAnchor(at, true)).single().sections.last().body)
        assertEquals("新货币", future.worldsAt(listOf(country), SliceAnchor(at)).single().sections.last().body)
        assertEquals("", future.worldsAt(listOf(country), SliceAnchor(Stamp(year = 110))).single().sections.last().body)
        assertTrue(TimelineMath.overlayDiff(country, diff, edited).isEmpty())
    }

    @Test fun projectionRejectsWrongProjectExpiredAndUnknownDates() {
        val entries = listOf(country.copy(projectId = "other"), country.copy(ended = at),
            country.copy(founded = Stamp(year = 120)), country.copy(founded = Stamp(eraId = "gone", year = 1)))
        assertTrue(timeline.worldsAt(entries, SliceAnchor(at)).isEmpty())
        assertTrue(timeline.worldsAt(listOf(country), SliceAnchor(Stamp())).isEmpty())
        assertEquals(country, timeline.worldsAt(listOf(country), null).single())
    }

    @Test fun editorMergesUnrelatedChangesAndRejectsConflictingContentOrDeletion() {
        val external = country.editSection(economy.copy(body = "新货币"))
        assertEquals(external.copy(parentId = "root"),
            external.mergeWorldDraft(country, country.copy(parentId = "root")))
        val other = country.editSection(country.sections.first().copy(body = "王朝"))
        assertEquals("王朝", external.mergeWorldDraft(country, other)!!.sections.first().body)
        assertNull(external.mergeWorldDraft(country, country.editSection(economy.copy(body = "铜钱"))))
        assertNull(external.mergeWorldDraft(country, country.copy(sections = emptyList())))
        assertNull(country.copy(sections = emptyList()).mergeWorldDraft(country, external))
        assertNull(country.mergeWorldDraft(country, country.copy(projectId = "other")))
    }

    @Test fun versionDiffAndConflictMergeKeepIdsAndLongContentTogether() {
        val long = country.editSection(country.sections.first().copy(body = "长文".repeat(300)))
        val next = long.editSection(economy.copy(body = "新货币"))
        val a = storage.encodeToString(long)
        val b = storage.encodeToString(next)
        assertTrue(PayloadDiff.diff(a, b).any { it.kind == DiffKind.Added && it.value == "新货币" && "经济" in it.label })
        assertEquals(listOf("/sections"), ConflictMerge.choices(a, b).map { it.key })
        assertEquals(long, Json.decodeFromString<WorldEntry>(ConflictMerge.merge(a, b, setOf("/sections"))))
        val flat = PayloadDelta.flat(a)
        val patch = PayloadDelta.diff(flat, PayloadDelta.flat(b))
        assertEquals(next, Json.decodeFromString<WorldEntry>(PayloadDelta.rebuild(a, PayloadDelta.apply(flat, patch))))
    }

    @Test fun matchingAndAuthorTextIncludeOnlyWrittenSections() {
        val next = country.addSections(listOf("未写过的秘密"))
        assertEquals(economy, next.matchingSection("经济"))
        assertEquals(economy, next.matchingSection("盐业"))
        assertEquals("海边\n\n【政治】\n议会\n\n【经济】\n盐业", next.describedText())
    }

    @Test fun preSectionVersionAnchorRebuildsAnArrayOnTheFirstEditAndAfterRemovingAllSections() {
        val old = """{"id":"nation","projectId":"p","content":"海边"}"""
        val full = storage.encodeToString(country)
        val rebuilt = PayloadDelta.rebuild(old, PayloadDelta.flat(full))
        assertEquals(country, storage.decodeFromString<WorldEntry>(rebuilt))
        val empty = country.copy(sections = emptyList())
        val removed = PayloadDelta.rebuild(full, PayloadDelta.flat(storage.encodeToString(empty)))
        assertEquals(empty, storage.decodeFromString<WorldEntry>(removed))
    }
}
