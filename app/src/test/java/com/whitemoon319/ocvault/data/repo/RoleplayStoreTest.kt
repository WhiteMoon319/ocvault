package com.whitemoon319.ocvault.data.repo

import com.whitemoon319.ocvault.data.db.ItemEntity
import com.whitemoon319.ocvault.data.model.*
import com.whitemoon319.ocvault.data.roleplay.*
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Test

class RoleplayStoreTest {
    @Test fun listMetadataIsSearchableButNeverAltersTheRoleOrPrompt() {
        val original = RoleplaySession("s", "p", "a", SliceAnchor(Stamp(year = 4)), Era(),
            Persona("甲", null, emptyList(), "入夜"), 1)
        val old = Json.decodeFromString<RoleplaySession>(Json.encodeToString(original))
        assertEquals("", old.title)
        assertFalse(old.pinned)
        val named = original.organized("  雪夜相会  ", true)
        val newer = original.copy(id = "next", createdAt = 20)
        val another = newer.copy(id = "pinned", pinned = true)
        val chats = listOf(newer, named, another)
        assertEquals(listOf(another, named, newer), sessionHistory(chats, emptyList(), ""))
        assertEquals(listOf(named, another, newer), sessionHistory(chats, listOf(TurnActivity("s", 21, false)), ""))
        assertEquals(listOf(named), sessionHistory(chats, emptyList(), "雪夜"))
        assertEquals("雪夜相会", named.title)
        assertEquals(original, named.organized(" ", false))
        assertTrue(original.sameCastingAs(named))
        assertFalse(named.sameCastingAs(original.copy(ocId = "other")))
        assertFalse(named.sameCastingAs(original.copy(anchor = SliceAnchor(Stamp(year = 3)))))
        assertEquals(RoleplayPrompt.system(original), RoleplayPrompt.system(named))
        assertTrue(runCatching { named.organized("a\nb", false) }.isFailure)
        assertTrue(runCatching { named.organized("长".repeat(81), false) }.isFailure)
    }

    @Test fun ongoingChatsSortByLastTurnAndSearchDoesNotIncludeUnrelatedSessions() {
        val old = RoleplaySession("old", "p", "a", SliceAnchor(Stamp(year = 4)), Era(),
            Persona("甲", null, emptyList(), "入夜"), 1, identity = Identity(description = "访客"))
        val recent = old.copy(id = "new", createdAt = 12, identity = Identity())
        val activity = listOf(TurnActivity("old", 20, false), TurnActivity("old", 5, true),
            TurnActivity("unrelated", 30, true))
        val sessions = listOf(recent, old)
        assertEquals(listOf(old, recent), sessionHistory(sessions, activity, ""))
        assertEquals(listOf(old), sessionHistory(sessions, activity, "消息正文"))
        assertEquals(listOf(old), sessionHistory(sessions, emptyList(), "访客"))
        assertEquals(sessions, sessionHistory(sessions, emptyList(), "入夜"))
        assertTrue(sessionHistory(sessions, emptyList(), "未出现").isEmpty())
    }

    @Test fun restoreGroupsOnlySameBatchAndRechecksConflictsAndMembership() {
        val session = RoleplaySession("s", "p", "a", SliceAnchor(Stamp(year = 4)), Era(),
            Persona("甲", null, emptyList(), ""), 0)
        val parent = ItemEntity("local", "s", "roleplaySession", rev = 5, deleted = true,
            payload = Json.encodeToString(session), clientUpdatedAt = 42, updatedAt = 100, dirty = false)
        fun turn(id: String, project: String = "p", chat: String = "s") =
            parent.copy(id = id, kind = "roleplayTurn", rev = 3, updatedAt = 200,
                payload = Json.encodeToString(RoleplayTurn(id, project, chat, 1, 2, "问")))
        val candidates = listOf(turn("a"), turn("b"), turn("c", "elsewhere"), turn("d", chat = "other"),
            turn("e").copy(ownerUid = "foreign"), turn("f").copy(clientUpdatedAt = 41),
            turn("g").copy(deleted = false), turn("h").copy(payload = "{}"))
        val ids = setOf("a", "b")
        val restored = restoreChatRows(parent, candidates, ids, emptySet(), 300)!!
        assertEquals(listOf("a", "b", "s"), restored.map { it.id })
        assertTrue(restored.all { !it.deleted && it.dirty && it.clientUpdatedAt == 300L })
        assertEquals(listOf(3, 3, 5), restored.map { it.rev })
        assertNull(restoreChatRows(parent, candidates, ids, setOf("a"), 300))
        assertNull(restoreChatRows(parent, candidates, ids, setOf("s"), 300))
        assertNull(restoreChatRows(parent, candidates, setOf("a"), emptySet(), 300))
    }

    @Test fun individuallyDeletedTurnDoesNotReturnWithSessionOrEnterModelHistory() {
        val session = RoleplaySession("s", "p", "a", SliceAnchor(Stamp(year = 4)), Era(),
            Persona("甲", null, emptyList(), ""), 1)
        val first = RoleplayTurn("t", "p", "s", 1, 1, "秘密", "往事", TurnState.Complete)
        val second = first.copy(id = "u", sequence = 2, input = "后来")
        val row = ItemEntity("local", first.id, "roleplayTurn", payload = Json.encodeToString(first),
            deleted = true, clientUpdatedAt = 10)
        val other = row.copy(id = second.id, payload = Json.encodeToString(second), clientUpdatedAt = 20)
        val parent = other.copy(id = session.id, kind = "roleplaySession", payload = Json.encodeToString(session))
        val restored = restoreChatRows(parent, listOf(row, other), setOf(second.id), emptySet(), 30)!!
        val chat = transcript(session, restored + row, emptySet())
        assertEquals(listOf(second), RoleplayPrompt.build(session, chat.turns, "现在").history)
        val back = transcript(session, restored + row.copy(deleted = false), emptySet())
        assertEquals(listOf(first, second), back.turns)
    }

    @Test fun mixedSyncPagesDoNotMixSessionsAndConcurrentTurnsHaveStableOrder() {
        val session = RoleplaySession("s", "p", "a", SliceAnchor(Stamp(year = 4)), Era(),
            Persona("甲", null, emptyList(), ""), 0)
        val a = RoleplayTurn("a", "p", "s", 1, 30, "a")
        val b = a.copy(id = "b")
        val c = a.copy(id = "c", sequence = 2, createdAt = 1)
        fun row(turn: RoleplayTurn) = ItemEntity("local", turn.id, "roleplayTurn", payload = Json.encodeToString(turn))
        val rows = listOf(row(b), row(c), row(a), row(a.copy(projectId = "other")), row(a.copy(sessionId = "other")),
            row(a).copy(deleted = true), row(a).copy(id = "wrong"), row(a).copy(payload = "{"))
        assertEquals(listOf(a, b, c), transcript(session, rows, emptySet()).turns)
        assertTrue(transcript(session, rows, setOf("b")).blocked)
        assertFalse(transcript(session, rows, setOf("other")).blocked)
    }

    @Test fun conflictedDeletedTurnsRemainInvisibleButBlockOnlyTheirOwnChat() {
        val session = RoleplaySession("s", "p", "a", SliceAnchor(Stamp(year = 4)), Era(),
            Persona("A", null, emptyList(), ""), 0)
        val turn = RoleplayTurn("t", "p", "s", 1, 1, "input")
        val row = ItemEntity("local", "t", "roleplayTurn", deleted = true, payload = Json.encodeToString(turn))
        val blocked = transcript(session, listOf(row), setOf("t"))
        assertTrue(blocked.turns.isEmpty())
        assertTrue(blocked.blocked)
        assertFalse(transcript(session.copy(id = "other"), listOf(row), setOf("t")).blocked)
        val normal = transcript(session, listOf(row), emptySet())
        assertTrue(normal.canRemove(normal))
        assertFalse(blocked.canRemove(blocked))
        assertFalse(normal.copy(turns = listOf(turn)).canRemove(normal))
        assertFalse(normal.copy(turns = listOf(turn.copy(reply = "new"))).canRemove(normal.copy(turns = listOf(turn))))
    }

    @Test fun editingProfileDoesNotRevertSyncedVisibility() {
        val draft = Oc.blank("p").copy(name = "edited")
        val stored = draft.copy(name = "old", playVisibility = mapOf("role" to PlayVisibility(hidden = true)))
        assertEquals(stored.copy(name = "edited"), draft.withStoredVisibility(stored))
        assertTrue(stored.withStoredVisibility(draft).playVisibility.isEmpty())
    }
}
