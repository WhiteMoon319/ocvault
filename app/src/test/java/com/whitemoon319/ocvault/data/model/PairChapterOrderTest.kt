package com.whitemoon319.ocvault.data.model

import org.junit.Assert.assertEquals
import org.junit.Test

class PairChapterOrderTest {
    private val day = Stamp(Timeline.DEFAULT_ERA_ID, 630, 8, 10)
    private val meeting = TimelineEvent("meeting", day, "会盟", listOf("a", "b"))
    private val letter = TimelineEvent("letter", day, "密信", listOf("a"))
    private val axis = Timeline("p", events = listOf(meeting, letter))
    private val single = Article("one", "p", linkedOcIds = listOf("a"), stamp = day)
    private val shared = single.copy(id = "two", linkedOcIds = listOf("a", "b"))
    private fun included(vararg chapters: Article) =
        PairChronicle(axis, "a", "b", emptyList(), chapters.toList()).entries
            .flatMap { it.chapters }.map { it.id }

    @Test fun dateAloneNeedsBothPeopleAndSharedEventIsIndependentOfOrder() {
        assertEquals(listOf("two"), included(single, shared))
        assertEquals(emptyList<String>(), included(single.atEvent(letter)))
        assertEquals(listOf("one"), included(single.atEvent(meeting)))
        assertEquals(included(single.atEvent(meeting), shared.atEvent(meeting)),
            included(shared.atEvent(meeting), single.atEvent(meeting)))
    }
    @Test fun eventOnlyIntroducedByAChapterMustNotDependOnArticleOrder() {
        val x = single.atEvent(letter)
        val y = shared.atEvent(letter)
        assertEquals(listOf("one", "two"), included(x, y))
        assertEquals(included(x, y), included(y, x))
        assertEquals(emptyList<String>(), included(x, y.copy(projectId = "other")))
        assertEquals(listOf("two"), included(single.atEvent(letter.copy(id = "different")), y))
    }
}
