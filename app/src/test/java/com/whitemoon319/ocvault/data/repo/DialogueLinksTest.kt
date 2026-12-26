package com.whitemoon319.ocvault.data.repo

import com.whitemoon319.ocvault.data.ai.payload
import com.whitemoon319.ocvault.data.db.ItemEntity
import com.whitemoon319.ocvault.data.model.*
import com.whitemoon319.ocvault.data.roleplay.*
import com.whitemoon319.ocvault.ui.roleplay.fingerprint
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Test

class DialogueLinksTest {
    private val era = Era("base", "公元")
    private val day = Stamp(era.id, 630, 8, 10)
    private val event = TimelineEvent("meeting", day, "会盟", listOf("a", "b"))
    private val axis = Timeline("p", listOf(era), listOf(event))
    private val phase = RelationPhase("stage", "盟友", eventId = event.id, toAddress = "殿下")
    private val bond = Relation("r", "p", "a", "b", startEventId = event.id, until = day.copy(month = 9), phases = listOf(phase))
    private val slot = ChangeSlot(ChangeKind.Phase, phase.id)
    private val target = requireNotNull(QuoteRequest(bond, slot, axis).target)
    private val identity = Identity(IdentityMode.Character, contact = Contact("b", "乙", null))
    private val s = RoleplaySession("chat", "p", "a", SliceAnchor(day, true), era,
        Persona("甲", null, emptyList(), "城头"), 9, template = 3, identity = identity, memoryTools = true)
    private val turn = RoleplayTurn("turn", "p", "chat", 1, 10, "密约何在", "盟书在此", TurnState.Complete, true)
    private fun solo(t: RoleplayTurn = turn, session: RoleplaySession = s) = Transcript(session, listOf(t), false)
    private val source = solo().favorites(bond).single().source
    private val linked = requireNotNull(bond.addLink(target, "a", source))
    private val link = linked.dialogueLinks.single()
    private val members = listOf("a", "b", "c").map { GroupMember(it, it, null, emptyList()) }
    private val room = GroupRoom("room", "p", "城下", SliceAnchor(day), era, members, setOf("a", "b"), "作者", 5)
    private val line = GroupLine("line", "p", room.id, 1, 12, GroupAction.Speech, "a", room.initial,
        "此去不归", TurnState.Complete, favorite = true)
    private fun group(l: GroupLine = line, parent: GroupRoom = room) = GroupThread(parent, listOf(l))

    @Test fun oldPayloadsNeedNoMigrationAndPinsDoNotBecomeFavorites() {
        val old = Json.encodeToString(turn.asDialogue())
        assertFalse("favorite" in old)
        assertFalse(Json.decodeFromString<RoleplayTurn>(old).favorite)
        val pinned = s.copy(memory = SessionMemory(pinned = "旧约"))
        assertTrue(solo(turn.asDialogue(), pinned).favorites(bond).isEmpty())
        val oldBond = Json.encodeToString(bond)
        assertFalse("dialogueLinks" in oldBond)
        assertTrue(Json.decodeFromString<Relation>(oldBond).dialogueLinks.isEmpty())
    }

    @Test fun bookmarkNeverChangesHistoryLookupMemoryProposalOrEitherWireBody() {
        val normal = listOf(turn.asDialogue())
        val marked = listOf(turn)
        fun request(turns: List<RoleplayTurn>) = RoleplayPrompt.build(s, turns, "答我")
        assertEquals(request(normal), request(marked))
        assertEquals(turn.fingerprint(), normal.single().fingerprint())
        assertEquals(s.memoryPage(normal, 0), s.memoryPage(marked, 0))
        val tools = DialogueTools(s, marked) { }
        assertFalse(tools.canSearch(request(marked).history))
        assertTrue(tools.canSearch(emptyList()))
        for (model in listOf(null, "custom")) {
            assertEquals(request(normal).payload(model), request(marked).payload(model))
            assertEquals(group().request("b").payload(model), group(line.copy(favorite = false)).request("b").payload(model))
        }
    }

    @Test fun contactMustBeExplicitAndMatchBothIdsNotNames() {
        assertEquals(listOf("乙", "甲"), solo().favorites(bond).single().audience)
        assertEquals(source, solo().favorites(bond.copy(fromId = "b", toId = "a")).single().source)
        for (id in listOf(Identity(), Identity(IdentityMode.Stranger), identity.copy(mode = IdentityMode.Free),
            identity.copy(contact = Contact("c", "乙", null))))
            assertTrue(solo(session = s.copy(identity = id)).favorites(bond).isEmpty())
        assertTrue(solo().favorites(bond.copy(projectId = "other")).isEmpty())
        assertTrue(solo().favorites(bond.copy(toId = "a")).isEmpty())
    }

    @Test fun invalidPartialDeletedOrConflictingTurnsHaveNoOriginal() {
        for (t in listOf(turn.copy(favorite = false), turn.copy(sequence = 0), turn.copy(projectId = "q"),
            turn.copy(input = ""), turn.copy(reply = " "), turn.copy(sessionId = "elsewhere")) +
            TurnState.entries.filter { it != TurnState.Complete }.map { turn.copy(state = it) })
            assertTrue(solo(t).favorites(bond).isEmpty())
        val row = ItemEntity("user", turn.id, Kind.RoleplayTurn.wire, payload = Json.encodeToString(turn))
        assertTrue(transcript(s, listOf(row.copy(deleted = true)), emptySet()).favorites(bond).isEmpty())
        assertTrue(transcript(s, listOf(row), setOf(turn.id)).favorites(bond).isEmpty())
        assertTrue(solo().copy(archived = true).favorites(bond).isEmpty())
        assertTrue(solo(session = s.copy(template = 99)).favorites(bond).isEmpty())
    }

    @Test fun bothWordsAndFrozenSpeakersArePartOfTheReferenceButOrganizationIsNot() {
        val organized = s.copy(title = "改标题", pinned = true, memory = SessionMemory(recap = "新摘要"))
        assertEquals(source, solo(session = organized).favorites(bond).single().source)
        for (chat in listOf(solo(turn.copy(reply = "改写")), solo(turn.copy(input = "改问")),
            solo(turn.copy(sequence = 2)), solo(session = s.copy(persona = s.persona.copy(name = "别名"))),
            solo(session = s.copy(anchor = SliceAnchor(day)))))
            assertNotEquals(source, chat.favorites(bond).single().source)
    }

    @Test fun aLaterEntryDoesNotGrantHearingAndALaterExitDoesNotRevokeIt() {
        val entry = group().newLine(GroupAction.Enter, "c")
        val three = GroupThread(room, listOf(line, entry))
        assertTrue(three.favorites(bond.copy(toId = "c")).isEmpty())
        assertEquals(line.text, three.copy(lines = three.lines + three.newLine(GroupAction.Leave, "b"))
            .favorites(bond).single().text)
        assertTrue(group().favorites(bond.copy(projectId = "q")).isEmpty())
        assertTrue(group().copy(blocked = true).favorites(bond).isEmpty())
        assertTrue(group(line.copy(favorite = false)).favorites(bond).isEmpty())
    }

    @Test fun disputedLinesNeverBecomeSourcesEvenWhenReviewed() {
        val mismatch = line.copy(audience = setOf("a", "b", "c"))
        assertTrue(group(mismatch, room.copy(reviewed = setOf(mismatch.id))).favorites(bond).isEmpty())
        val same = line.copy(id = "other")
        val duplicate = GroupThread(room.copy(reviewed = setOf(line.id, same.id)), listOf(line, same))
        assertFalse(duplicate.needsReview)
        assertTrue(duplicate.favorites(bond).isEmpty())
        for (l in listOf(line.copy(sequence = 2), line.copy(state = TurnState.Failed), line.copy(replyTo = "gone"),
            line.copy(speaker = "c"), line.copy(roomId = "other"), line.copy(text = "")))
            assertTrue(group(l).favorites(bond).isEmpty())
    }

    @Test fun audienceSetIsCanonicalButDifferentHearingOrTextBreaksReference() {
        fun ref(thread: GroupThread) = thread.favorites(bond).single().source
        val expected = ref(group())
        assertEquals(expected, ref(group(line.copy(audience = linkedSetOf("b", "a")), room.copy(title = "新名"))))
        assertNotEquals(expected, ref(group(line.copy(text = "别句"))))
        assertNotEquals(expected, ref(group(line.copy(speaker = "b"))))
        assertNotEquals(expected, ref(group(line.copy(audience = room.ids), room.copy(initial = room.ids))))
        assertNotEquals(expected, ref(group(line.copy(action = GroupAction.Author, speaker = null))))
    }

    @Test fun sameEventStartAndStageAreDistinctAndNoChapterOrSceneIsInferred() {
        val log = PairChronicle(axis, "b", "a", listOf(linked), emptyList())
        assertEquals(listOf(ChangeSlot(ChangeKind.Start), slot), log.entries.first().changes.map { it.slot })
        assertEquals(ChangeKind.End, log.entries.last().changes.single().kind)
        assertTrue(QuoteRequest(linked, ChangeSlot(ChangeKind.Start), axis).links.isEmpty())
        assertEquals(link, QuoteRequest(linked, slot, axis).links.single())
        assertTrue(QuoteRequest(linked, null, axis).current(link))
        assertNull(QuoteRequest(linked, ChangeSlot(ChangeKind.Phase), axis).target)
        assertNull(QuoteRequest(linked, ChangeSlot(ChangeKind.End, phase.id), axis).target)
        assertTrue(PairChronicle(axis, "a", "b", emptyList(), emptyList()).entries.single().changes.isEmpty())
    }

    @Test fun withdrawalDoesNotMutateTheOtherSideOrTheChat() {
        assertNull(linked.addLink(target, "a", source))
        assertNull(linked.addLink(target, "other", source))
        assertNull(linked.addLink(target, "a", source.copy(digest = "replacement")))
        val both = requireNotNull(linked.addLink(target, "b", source))
        assertEquals(linked, both.withoutLink(both.dialogueLinks.last()))
        assertEquals(bond, linked.withoutLink(link))
        assertNull(bond.withoutLink(link))
        assertEquals(source, solo().favorites(bond).single().source)
        // Match VaultRepo: omitting a default updatedAt would regenerate nowMs() on read.
        val codec = Json { encodeDefaults = true; explicitNulls = false }
        val payload = codec.encodeToString(both)
        assertFalse(turn.input in payload || turn.reply in payload || s.persona.scene in payload)
        assertEquals(both, codec.decodeFromString<Relation>(payload))
    }

    @Test fun changedDateEventOrCalendarInvalidatesPreviewAndRetainsWithdrawal() {
        val frozen = QuoteRequest(linked, slot, axis)
        for (live in listOf(axis.copy(events = emptyList()), axis.copy(events = listOf(event, event)),
            axis.copy(events = listOf(event.copy(stamp = day.copy(day = 11)))),
            axis.copy(eras = listOf(era.copy(startAbsolute = 3))))) {
            assertFalse(frozen.accepts(live))
            val review = QuoteRequest(linked, null, live)
            assertFalse(review.current(link))
            assertEquals(bond, linked.withoutLink(review.links.single()))
        }
        assertFalse(frozen.accepts(axis.copy(projectId = "other")))
        assertFalse(frozen.accepts(axis.copy(events = listOf(event.copy(title = "别的事")))))
        assertTrue(frozen.accepts(axis.copy(events = axis.events + event.copy(id = "unrelated"))))
    }

    @Test fun manualDateWithoutAnEventIsReadableByTheStricterCastingDecoder() {
        val r = bond.copy(startEventId = null, since = Stamp(year = 630), phases = emptyList())
        val change = requireNotNull(QuoteRequest(r, ChangeSlot(ChangeKind.Start), axis).target)
        assertNull(change.eventId)
        val cited = requireNotNull(r.addLink(change, "a", source))
        val codec = Json { encodeDefaults = true; explicitNulls = false }
        val payload = codec.encodeToString(cited)
        assertEquals(cited, Json.decodeFromString<Relation>(payload))
        val ref = cited.dialogueLinks.single()
        assertEquals(era.id, ref.date.eraId)
        assertTrue(QuoteRequest(cited, null, axis).current(ref))
        assertFalse(QuoteRequest(cited, null, axis.copy(eras = listOf(era.copy(id = "other"), era))).current(ref))
        assertNull(QuoteRequest(r, change.slot, axis.copy(eras = listOf(era, era))).target)
        fun row(id: String, kind: Kind, text: String) = ItemEntity("local", id, kind.wire, payload = text)
        val rows = listOf(row("p", Kind.Project, codec.encodeToString(Project("p"))),
            row("timeline-p", Kind.Timeline, codec.encodeToString(axis)), row(r.id, Kind.Relation, payload),
            row("a", Kind.Oc, codec.encodeToString(Oc("a", "p"))), row("b", Kind.Oc, codec.encodeToString(Oc("b", "p"))))
        val archive = (readArchive("p", "a", rows, emptySet()) as ArchiveRead.Ready).archive
        assertEquals(r, archive.relations.single())
        assertFalse(archive.incomplete)
    }

    @Test fun phaseRemovalOrReplacementNeverRebindsByNameOrDay() {
        for (stages in listOf(emptyList(), listOf(phase.copy(id = "new")), listOf(phase.copy(eventId = null, since = day)))) {
            val edited = linked.copy(phases = stages)
            val all = QuoteRequest(edited, null, axis)
            assertEquals(listOf(link), all.links)
            assertFalse(all.current(link))
            assertEquals(bond.copy(phases = stages), edited.withoutLink(link))
        }
        val renamed = linked.copy(phases = listOf(phase.copy(name = "契盟")))
        assertTrue(QuoteRequest(renamed, slot, axis).current(link))
        assertFalse(QuoteRequest(linked.copy(id = "copy"), slot, axis).current(link))
    }

    @Test fun authorSelectionIsProjectScopedAndNeverGrantsAnAbsentCharacterAccess() {
        assertEquals(source, solo().authorQuotes("p").single().source)
        assertTrue(solo().authorQuotes("foreign").isEmpty())
        assertTrue(solo(turn.copy(favorite = false)).authorQuotes("p").isEmpty())
        assertTrue(group().authorQuotes("foreign").isEmpty())
        assertTrue(group(line.copy(favorite = false)).authorQuotes("p").isEmpty())
        val quotes = group().authorQuotes("p")
        assertEquals(line.text, quotes.single().text)
        assertTrue(group().favorites(bond.copy(toId = "c")).isEmpty())
        val card = ChapterScene(title = "会盟", quote = quotes.single().source)
        assertFalse(line.text in Json.encodeToString(card))
        assertNotEquals(card.quote, group(line.copy(text = "改词")).authorQuotes("p").single().source)
    }
}
