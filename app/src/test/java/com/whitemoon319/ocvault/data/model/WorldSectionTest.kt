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

    @Test fun matchingAndAuthorTextIncludeOnlyWrittenSections() {
        val next = country.addSections(listOf("未写过的秘密"))
        assertEquals(economy, next.matchingSection("经济"))
        assertEquals(economy, next.matchingSection("盐业"))
        assertEquals("海边\n\n【政治】\n议会\n\n【经济】\n盐业", next.describedText())
    }
}
