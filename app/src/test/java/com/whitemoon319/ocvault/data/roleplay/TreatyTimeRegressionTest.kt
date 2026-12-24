package com.whitemoon319.ocvault.data.roleplay

import com.whitemoon319.ocvault.data.model.*
import org.junit.Assert.*
import org.junit.Test

/** 2.x 会盟样例。仅验证已有的单轴行为，不把整日拿来代替将来的逐事件边界。 */
class TreatyTimeRegressionTest {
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

    @Test fun differentEraNamesDoNotMoveTheMeeting() {
        val other = Stamp("other", 6, 8, 10)
        assertEquals(630L, TimelineMath.absoluteYear(axis.eras, other))
        assertEquals(TimelineMath.orderKey(axis.eras, day), TimelineMath.orderKey(axis.eras, other))
        assertTrue(TimelineMath.relationActiveAt(axis.eras, events, bond, other))
        assertNull(TimelineMath.orderKey(axis.eras, other.copy(eraId = "missing")))
    }

    @Test fun aBirthdayAndTwoEventsRespectTheWholeDayBoundary() {
        val before = (archive.resolve(SliceAnchor(day, before = true)) as SliceResult.Ready).value
        val after = (archive.resolve(SliceAnchor(day)) as SliceResult.Ready).value
        assertEquals(19, before.age)
        assertEquals(20, after.age)
        assertEquals("书记", before.role)
        assertEquals("盟使", after.role)
        assertTrue(before.known.isEmpty() && before.relations.isEmpty() && before.experiences.isEmpty())
        assertEquals(listOf("bond"), after.relations.map { it.id })
        assertEquals(setOf("letter", "meet"), after.experiences.map { it.id }.toSet())
        assertEquals(listOf(secret.text), after.known.map { it.text })
        assertTrue(archive.copy(subject = b).knownAt(SliceAnchor(day)).isEmpty())
    }

    @Test fun movingMeetingFollowsItsIdWhileLetterStaysOnItsDate() {
        val chapter = Article(id = "chapter", projectId = "p", stamp = day, eventId = meeting.id)
        val later = day.copy(day = 12)
        val moved = axis.copy(events = listOf(letter, meeting.copy(stamp = later)))
        assertEquals(later, ChapterTimeline(moved).moment(chapter))
        assertFalse(TimelineMath.relationActiveAt(moved.eras, moved.events, bond, day))
        assertTrue(TimelineMath.relationActiveAt(moved.eras, moved.events, bond, later))
        assertTrue(secret.validFor(moved))
    }

    @Test fun anUnrelatedSameDayEventNeverTakesOverABrokenLink() {
        val chapter = Article(id = "chapter", projectId = "p", stamp = day, eventId = meeting.id)
        val removed = axis.copy(events = listOf(letter))
        assertNull(ChapterTimeline(removed).moment(chapter))
        assertTrue(TimelineMath.relationSpan(axis.eras, removed.events, bond).staleStart)
        assertEquals(day, ChapterTimeline(axis).moment(chapter))
    }

    @Test fun movingOrChangingEvidenceRequiresReviewAndKeepsFrozenSelection() {
        val frozen = archive.knownAt(SliceAnchor(day))
        assertEquals(1, frozen.size)
        for (changed in listOf(letter.copy(stamp = day.copy(day = 12)), letter.copy(title = "密信已撤回"))) {
            val updated = archive.copy(timeline = axis.copy(events = listOf(meeting, changed)))
            assertTrue(updated.knownAt(SliceAnchor(day)).isEmpty())
            assertEquals(secret.text, frozen.single().text)
        }
        assertTrue(secret.validFor(axis))
    }

    @Test fun groupOpeningUsesTheWholeDateButNeverAnotherPersonsLetter() {
        fun member(person: Oc, before: Boolean): GroupMember {
            val cast = requireNotNull(archive.copy(subject = person).casting(SliceAnchor(day, before)))
            return cast.groupMember(cast.options.indices.toList())
        }
        fun open(before: Boolean) = GroupThread(GroupRoom("meeting_1", "p", "会盟", SliceAnchor(day, before),
            axis.eras.first(), listOf(member(a, before), member(b, before)), setOf("a", "b"), "旁白", 1,
            eventId = meeting.id), emptyList())
        val prior = open(true).request("a").system
        val after = open(false)
        assertTrue("书记" in prior && "盟使" !in prior && secret.text !in prior)
        assertTrue("盟使" in after.request("a").system && secret.text in after.request("a").system)
        assertFalse(secret.text in after.request("b").system)
    }
}
