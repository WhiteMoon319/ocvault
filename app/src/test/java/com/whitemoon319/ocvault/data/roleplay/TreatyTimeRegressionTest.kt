package com.whitemoon319.ocvault.data.roleplay

import com.whitemoon319.ocvault.data.ai.payload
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

    @Test fun stageMaterialBelongsToTheSpeakerOnly() {
        val later = day.copy(day = 12)
        val phase = RelationPhase(name = "反目", since = later, fromAddress = "阁下", toView = "私下悔恨")
        val expanded = archive.copy(relations = listOf(bond.copy(fromAddress = "殿下", toView = "暗中起疑", phases = listOf(phase))))
        fun detail(who: Oc, date: Stamp, before: Boolean = false) = expanded.copy(subject = who)
            .authorCasting(SliceAnchor(date, before))!!.options.single { it.kind == TraitKind.Relation }.toString()
        assertTrue(detail(a, later, true).contains("殿下"))
        assertFalse(detail(a, day).contains("暗中起疑"))
        assertTrue(detail(b, day).contains("暗中起疑"))
        assertTrue(detail(a, later).contains("阁下"))
        assertFalse(detail(a, later).contains("悔恨"))
        assertTrue(detail(b, later).contains("悔恨"))
        assertFalse(detail(b, later).contains("阁下"))
    }

    @Test fun manualSourcesNeverChangeCastingLookupOrProviderPayloads() {
        val slot = ChangeSlot(ChangeKind.Start)
        val index = BondIndex(axis)
        val source = DialogueSource(true, "作者房间", "台词引用", "a".repeat(64))
        val target = requireNotNull(index.history(bond).target(slot, index))
        val linked = requireNotNull(bond.addLink(target, "a", source))
        val recast = archive.copy(relations = listOf(linked))
        for (person in listOf(a, b)) for (before in listOf(false, true)) {
            val anchor = SliceAnchor(day, before)
            val cast = requireNotNull(archive.copy(subject = person).casting(anchor))
            val compared = requireNotNull(recast.copy(subject = person).casting(anchor))
            assertEquals(cast, compared)
            assertEquals(cast.sourceDigest(), compared.sourceDigest())
            assertEquals(cast.groupMember(cast.defaults), compared.groupMember(compared.defaults))
            val original = cast.freeze(cast.defaults, "")
            val next = compared.freeze(compared.defaults, "")
            for (model in listOf(null, "custom")) {
                val actual = RoleplayPrompt.build(next, emptyList(), "会盟").payload(model)
                assertEquals(RoleplayPrompt.build(original, emptyList(), "会盟").payload(model), actual)
                assertFalse(source.parentId in actual.toString() || source.lineId in actual.toString())
            }
            if (!before) {
                val i = compared.options.indices.single { compared.options[it].kind == TraitKind.Relation }
                val lookup = SliceSearch(compared.freeze(listOf(i), "", onDemand = listOf(i)))
                assertTrue(lookup.find(SliceTool.Relations, source.lineId).isEmpty())
            }
        }
    }

    @Test fun staleBoundaryDoesNotBecomeAnUnrestrictedCastingDetail() {
        val missing = archive.copy(timeline = axis.copy(events = listOf(letter)))
        for (anchor in listOf(null, SliceAnchor(day), SliceAnchor(day, true))) {
            val slice = (missing.resolve(anchor) as SliceResult.Ready).value
            assertTrue(slice.incomplete); assertTrue(slice.relations.isEmpty())
        }
        assertTrue(missing.authorCasting(SliceAnchor(day))!!.options.none { it.kind == TraitKind.Relation })
    }

    @Test fun bothProviderBodiesAndDeferredSearchUseOnlyMyCurrentSide() {
        val split = TimelineEvent("split", day.copy(month = 9, day = 1), title = "决裂")
        val phase = RelationPhase(name = "反目", eventId = split.id, fromAddress = "阁下", toView = "私下悔恨")
        val story = archive.copy(timeline = axis.copy(events = events + split), relations = listOf(
            bond.copy(fromAddress = "殿下", toView = "暗中起疑", phases = listOf(phase), note = "作者的伏笔")))
        val markers = setOf("殿下", "阁下", "暗中起疑", "私下悔恨", "作者的伏笔")
        for (before in listOf(true, false)) {
            val anchor = SliceAnchor(split.stamp, before)
            val casts = listOf(a, b).map { requireNotNull(story.copy(subject = it).casting(anchor)) }
            val members = casts.map { it.groupMember(it.options.indices.toList()) }
            val room = GroupRoom("meeting_2", "p", "决裂", anchor, axis.eras.first(), members, setOf("a", "b"), "旁白", 1)
            val thread = GroupThread(room, emptyList())
            for (cast in casts) {
                val mine = if (cast.ocId == a.id) { if (before) "殿下" else "阁下" }
                    else if (before) "暗中起疑" else "私下悔恨"
                val index = cast.options.indices.single { cast.options[it].kind == TraitKind.Relation }
                val solo = cast.freeze(listOf(index), "")
                val lookup = SliceSearch(cast.freeze(listOf(index), "", onDemand = listOf(index)))
                for (marker in markers) {
                    val found = lookup.find(SliceTool.Relations, marker)
                    assertEquals(marker == mine, found.isNotEmpty())
                    assertTrue((markers - mine).none { it in found.toString() })
                }
                for (model in listOf(null, "custom")) {
                    val group = thread.request(cast.ocId).payload(model).toString()
                    val single = RoleplayPrompt.build(solo, emptyList(), "再会").payload(model).toString()
                    for (body in listOf(group, single)) assertEquals(setOf(mine), markers.filterTo(mutableSetOf()) { it in body })
                    assertEquals(cast.ocId == a.id, secret.text in group)
                }
            }
        }
    }

    @Test fun visibilityIsStillKeyedToTheRelationAfterAStageChange() {
        val next = day.copy(day = 11)
        val expanded = archive.copy(relations = listOf(bond.copy(phases = listOf(
            RelationPhase(name = "反目", since = next, fromAddress = "阁下")))))
        val key = expanded.authorCasting(SliceAnchor(day))!!.options.single { it.kind == TraitKind.Relation }.ruleKey
        fun cast(rule: PlayVisibility) = expanded.copy(subject = a.copy(playVisibility = mapOf(key to rule)))
            .casting(SliceAnchor(next))!!
        for (rule in listOf(PlayVisibility(hidden = true), PlayVisibility(until = next))) {
            assertTrue(cast(rule).options.none { it.kind == TraitKind.Relation })
        }
        val restricted = cast(PlayVisibility(partnerId = b.id))
        val i = restricted.options.indices.single { restricted.options[it].kind == TraitKind.Relation }
        assertFalse(i in restricted.defaults)
        assertThrows(IllegalArgumentException::class.java) { restricted.groupMember(listOf(i)) }
    }
}
