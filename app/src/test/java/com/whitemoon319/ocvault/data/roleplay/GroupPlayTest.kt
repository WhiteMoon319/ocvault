package com.whitemoon319.ocvault.data.roleplay

import com.whitemoon319.ocvault.data.ai.payload
import com.whitemoon319.ocvault.data.db.ItemEntity
import com.whitemoon319.ocvault.data.model.*
import com.whitemoon319.ocvault.data.net.SyncStatResponse
import com.whitemoon319.ocvault.data.sync.*
import com.whitemoon319.ocvault.data.repo.deletedGroupChats
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Test

class GroupPlayTest {
    private val day = Stamp("base", 630, 8, 10)
    private val era = Era("base", "公元")
    private val secret = Detail(TraitKind.Fact, "密约内容", sourceId = "note", knowledgeMode = KnowledgeMode.Secret)
    private val a = GroupMember("a", "甲", 21, listOf(secret), "甲的心事")
    private val b = GroupMember("b", "乙", null, emptyList(), "乙的心事")
    private val c = GroupMember("c", "丙", null, emptyList())
    private val room = GroupRoom("meeting_01", "project_1", "私有标题", SliceAnchor(day), era, listOf(a,b,c),
        setOf("a", "b"), "旁白", 1, scene = "城外", eventId = "meet", summary = "确认过的纪要", readers = setOf("b"))
    private val start = GroupThread(room, emptyList())
    private fun GroupThread.add(action: GroupAction, id: String? = null, text: String = "") =
        copy(lines = lines + newLine(action, id, text))

    @Test fun bothWireFormatsUseOnlyTheCurrentSpeakersProjection() {
        val thread = start.add(GroupAction.Author, text = "入场前对白").add(GroupAction.Enter, "c")
            .add(GroupAction.Leave, "b").add(GroupAction.Author, text = "乙离场时").add(GroupAction.Enter, "b")
        for (model in listOf(null, "custom")) for (id in room.ids) {
            val request = thread.request(id)
            assertNull(request.tools)
            val body = request.payload(model).toString()
            assertTrue("城外" in body)
            assertFalse("私有标题" in body || "tools" in body || "sourceId" in body || "eraId" in body)
            assertEquals(id == "a", "密约内容" in body)
            assertEquals(id == "a", "甲的心事" in body)
            assertEquals(id == "b", "乙的心事" in body)
            assertEquals(id == "b", "确认过的纪要" in body)
            assertEquals(id != "b", "乙离场时" in body)
            assertEquals(id != "c", "入场前对白" in body)
        }
        val early = thread.lines.first().id
        assertThrows(IllegalArgumentException::class.java) { thread.request("c", early) }
        assertThrows(IllegalArgumentException::class.java) { thread.newLine(GroupAction.Speech, "c", replyTo = early) }
        assertTrue("回复" in thread.request("a", early).input)
    }

    @Test fun directedSingleChatPermissionsCannotBeReused() {
        val cast = Casting(room.projectId, a.ocId, room.anchor, era, a.name, a.age, a.details,
            listOf(Contact("b", "乙", null)))
        val restricted = cast.copy(audiences = mapOf(secret.ruleKey to "b"))
        assertTrue(a.allowedBy(cast))
        assertFalse(a.allowedBy(restricted))
        assertThrows(IllegalArgumentException::class.java) { restricted.groupMember(listOf(0)) }
        assertTrue(restricted.groupMember(emptySet()).details.isEmpty())
        assertFalse(a.allowedBy(cast.copy(options = emptyList())))
    }

    @Test fun presetsKeepNoGrantsOrOldDialogueAndEventsNeverRewriteTheAnchor() {
        val preset = Json.encodeToString(room.preset())
        assertFalse(listOf("心事", "密约", "纪要", "details", "readers", "anchor").any { it in preset })
        val event = TimelineEvent("meet", day)
        val axis = Timeline(room.projectId, listOf(era), listOf(event))
        assertFalse(room.moved(axis))
        assertTrue(room.moved(axis.copy(events = listOf(event.copy(stamp = day.copy(day = 11))))))
        assertTrue(room.moved(axis.copy(events = emptyList())))
        assertEquals(day, room.anchor.stamp)
        val codec = Json { encodeDefaults = true }
        assertEquals(room, codec.decodeFromString<GroupRoom>(codec.encodeToString(room)))
    }

    @Test fun pendingAndIncompleteLinesCannotBeQuotedExportedOrSentOn() {
        val pending = start.add(GroupAction.Speech, "a")
        assertFalse(pending.ready)
        val line = pending.lines.single()
        for (state in listOf(TurnState.Stopped, TurnState.Failed, TurnState.Truncated)) {
            val chat = pending.copy(lines = listOf(line.copy(state = state, text = "残句")))
            assertTrue(chat.ready)
            assertFalse("残句" in chat.request("b").input)
            assertTrue(chat.excerpt(setOf(line.id)).isEmpty())
            assertNull(chat.draft(setOf(line.id), "章节", null))
        }
        assertFalse(start.copy(lines = listOf(line.copy(sequence = 2, state = TurnState.Stopped))).ready)
        assertFalse(start.copy(lines = listOf(line.copy(projectId = "another", state = TurnState.Stopped))).ready)
    }

    @Test fun concurrentRepliesNeedReviewAndDraftCopiesOnlySelectedSpeechesInOrder() {
        val one = start.newLine(GroupAction.Speech, "a").copy(state = TurnState.Complete, text = "请坐", createdAt = 10)
        val two = start.newLine(GroupAction.Speech, "b").copy(state = TurnState.Complete, text = "多谢", createdAt = 11)
        val chat = start.copy(lines = listOf(two, one).sortedWith(groupOrder))
        assertTrue(chat.needsReview)
        assertFalse(chat.ready)
        val next = chat.copy(room = room.copy(reviewed = chat.disputed)).add(GroupAction.Author, text = "落座")
        assertEquals(2L, next.lines.last().sequence)
        val ids = next.lines.reversed().map { it.id }.toSet()
        val draft = requireNotNull(next.draft(ids, "会盟", "work"))
        assertEquals("甲：请坐\n\n乙：多谢\n\n旁白：落座", draft.body)
        assertEquals("work", draft.workId)
        assertNull(draft.eventId)
        val standalone = requireNotNull(next.draft(ids, "会盟", null))
        assertNull(standalone.workId)
        assertNotEquals(standalone.id, draft.id)
        assertEquals(one, next.lines.first())
        assertEquals(two, next.lines[1])
        assertFalse(next.copy(lines = next.lines + two.copy(id = "third", sequence = 2)).ready)
    }

    @Test fun authorCannotAlsoBeGeneratedAndLongHistoryPreservesUnicode() {
        val played = start.copy(room = room.copy(authorOc = "a", author = "甲"))
        assertEquals(setOf("b"), played.speakers)
        assertFalse(played.room.copy(initial = setOf("b")).valid())
        assertThrows(IllegalArgumentException::class.java) { played.request("a") }
        assertThrows(IllegalArgumentException::class.java) { played.request("c") }
        val line = played.newLine(GroupAction.Speech, "b").copy(state = TurnState.Complete, text = "甲" + "🌙".repeat(11000))
        val body = played.copy(lines = listOf(line)).request("b", line.id).input
        assertTrue(body.startsWith("[回复] 乙：…"))
        assertEquals(body, body.toByteArray().decodeToString())
        assertTrue(body.length < RoleplayPrompt.MAX_HISTORY + 1000)
    }

    @Test fun onlyPushBothKindsTogetherWithoutFieldMerging() {
        val both = listOf("groupRoom", "groupLine")
        for (kind in both) {
            for (subset in listOf(emptyList(), both.take(1), both.takeLast(1))) {
                assertFalse(SyncStatResponse(subset).canPush(kind))
            }
            assertTrue(SyncStatResponse(both).canPush(kind))
            assertFalse(ConflictMerge.allowsFieldMerge(kind))
            val op = ItemEntity("owner", "rec_001", kind, rev = 1).toSyncOp("{}")
            assertFalse(op.merge)
            assertNull(op.basePayload)
        }
    }

    @Test fun trashMatchesRoomOwnerAndDeletionBatch() {
        val codec = Json { encodeDefaults = true }
        val line = start.newLine(GroupAction.Author, null, "入席")
        val parent = ItemEntity("user", room.id, "groupRoom", deleted = true,
            payload = codec.encodeToString(room), clientUpdatedAt = 5)
        fun row(id: String, who: String = "user", batch: Long = 5, roomId: String = room.id) =
            ItemEntity(who, id, "groupLine", deleted = true, clientUpdatedAt = batch,
                payload = codec.encodeToString(line.copy(id = id, roomId = roomId)))
        val rows = listOf(parent, row("right"), row("other", who = "other"), row("old", batch = 4), row("wrong", roomId = "else"))
        assertEquals(listOf("right"), deletedGroupChats(rows).getValue(room.id).map { it.id })
    }

    @Test fun inconsistentAudienceAndItsQuotesStayOutEvenAfterReview() {
        val first = start.newLine(GroupAction.Author, null, "入场前密谈")
        val original = start.copy(lines = listOf(first)).add(GroupAction.Enter, "c")
        val bad = first.copy(audience = room.ids)
        val reply = original.newLine(GroupAction.Author, null, "复述密谈", first.id)
        val synced = original.copy(lines = listOf(bad, original.lines.last(), reply))
        assertFalse(synced.ready)
        assertEquals(setOf(first.id, reply.id), synced.excluded)
        val checked = synced.copy(room = room.copy(reviewed = synced.disputed))
        assertTrue(checked.ready)
        for (model in listOf(null, "custom")) assertFalse("密谈" in checked.request("c").payload(model).toString())
        assertThrows(IllegalArgumentException::class.java) { checked.request("c", first.id) }
        assertThrows(IllegalArgumentException::class.java) { checked.newLine(GroupAction.Author, null, "再引", reply.id) }
        assertTrue(checked.excerpt(setOf(first.id)).contains("入场前密谈"))
    }

    @Test fun simultaneousLeavesRequireReviewThenAllowOnlyEntry() {
        val race = start.copy(lines = listOf("a", "b").map { start.newLine(GroupAction.Leave, it) })
        assertTrue(race.needsReview)
        val checked = race.copy(room = room.copy(reviewed = race.disputed))
        assertTrue(checked.present.isEmpty())
        assertFalse(checked.ready)
        assertThrows(IllegalArgumentException::class.java) { checked.newLine(GroupAction.Author, null, "空场") }
        val reopened = checked.add(GroupAction.Enter, "a")
        assertTrue(reopened.ready)
        assertEquals(setOf("a"), reopened.speakers)
    }

    @Test fun generationCheckpointsNeverLeaveThisDeviceAndLateCopiesAreStable() {
        val line = start.newLine(GroupAction.Speech, "a")
        val pending = ItemEntity("uid", line.id, "groupLine", payload = Json.encodeToString(line))
        assertTrue(pending.isGroupCheckpoint())
        assertFalse(pending.copy(deleted = true).isGroupCheckpoint())
        val complete = line.copy(state = TurnState.Complete, text = "收到了")
        assertFalse(pending.copy(payload = Json.encodeToString(complete)).isGroupCheckpoint())
        val stopped = line.copy(state = TurnState.Stopped)
        val copy = requireNotNull(complete.recoveryCopy(stopped))
        assertEquals(copy, complete.recoveryCopy(stopped))
        assertEquals(complete.audience, copy.audience)
        assertEquals(line.id, copy.recoveredFrom)
        assertNotEquals(line.id, copy.id)
        assertNull(complete.recoveryCopy(stopped.copy(audience = room.ids)))
        assertNull(complete.recoveryCopy(complete))
        assertTrue(start.copy(lines = listOf(stopped, copy)).needsReview)
    }

    @Test fun previewBudgetUsesTheExactProviderInstructions() {
        assertEquals(start.instructions(a), start.request("a").system)
        val giant = a.copy(details = listOf(secret.copy(text = "字".repeat(RoleplayPrompt.MAX_SYSTEM))))
        val chat = start.copy(room = room.copy(members = listOf(giant, b, c)))
        assertTrue(chat.instructions(giant).length > RoleplayPrompt.MAX_SYSTEM)
        assertThrows(IllegalArgumentException::class.java) { chat.request("a") }
    }

    @Test fun inconsistentLeaveCannotKeepSomeoneInTheAudience() {
        val leave = start.newLine(GroupAction.Leave, "b").copy(audience = setOf("b"))
        val bad = start.newLine(GroupAction.Author, null, "离场后的旧记录").copy(sequence = 2)
        val race = start.copy(lines = listOf(leave, bad))
        assertFalse("b" in race.present)
        assertTrue(bad.id in race.excluded)
        val returned = race.copy(room = room.copy(reviewed = race.disputed)).add(GroupAction.Enter, "b")
        assertFalse("离场后的旧记录" in returned.request("b").input)
    }

    @Test fun sameNameMembersUseDistinctStableLabelsWithoutRevealingIds() {
        val same = room.copy(members = listOf(a, b.copy(name = a.name), c))
        assertNotEquals(same.displayName("a"), same.displayName("b"))
        assertEquals(same.displayName("b"), same.copy(pinned = true).displayName("b"))
        assertEquals("丙", same.displayName("c"))
        assertFalse("甲的心事" in start.copy(room = same).request("b").system)
    }
}
