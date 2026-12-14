package com.whitemoon319.ocvault.ui.roleplay

import com.whitemoon319.ocvault.data.model.*
import com.whitemoon319.ocvault.data.repo.Transcript
import com.whitemoon319.ocvault.data.roleplay.*
import org.junit.Assert.*
import org.junit.Test

class ChatTextTest {
    private val session = RoleplaySession("internal", "project", "oc", SliceAnchor(Stamp(year = 5)), Era(),
        Persona("甲", null, listOf(Detail(TraitKind.Fact, "secret")), "初见"), 123,
        template = 4, title = "桥边", supplement = "hidden", memory = SessionMemory("past"),
        lookup = listOf(Detail(TraitKind.World, "lore", "private", "world")),
        identity = Identity(IdentityMode.Character, "private", Contact("b", "乙", null)))
    private val complete = RoleplayTurn("turn", "project", "internal", 1, 2, "你好🌙", "好\n久不见", TurnState.Complete)
    private val chat = Transcript(session, listOf(complete), false)
    private fun Transcript.digest() = exportDigest("第5年", "你", "无名")

    @Test fun exportOnlyIncludesThisChatsCompletedStory() {
        val excluded = complete.copy(input = "excluded")
        val mixed = chat.copy(turns = chat.turns + TurnState.entries.filterNot { it == TurnState.Complete }
            .map { excluded.copy(state = it) } + excluded.copy(sessionId = "elsewhere") +
            excluded.copy(projectId = "elsewhere") + excluded.copy(reply = ""))
        val lines = mutableListOf<String>()
        mixed.writeChatText("第5年", "你", "无名") { lines.add(it) }
        assertEquals(listOf("桥边", "第5年", "", "初见", "", "【乙】", "你好🌙", "", "【甲】", "好\n久不见"), lines)
        assertEquals(chat.digest(), mixed.digest())
        assertTrue(runCatching { chat.copy(blocked = true).digest() }.isFailure)
    }

    @Test fun changingPublicContentRequiresFreshApproval() {
        assertNotEquals(chat.digest(), chat.copy(turns = emptyList()).digest())
        assertNotEquals(chat.digest(), chat.copy(session = session.copy(title = "夜话")).digest())
        assertNotEquals(chat.digest(), chat.copy(turns = listOf(complete.copy(reply = "改了"))).digest())
        assertEquals(chat.digest(), chat.copy(session = session.copy(memory = SessionMemory(), pinned = true)).digest())
    }

    @Test fun pickerApprovalBindsActualAnchorEvenWithCachedLabel() {
        val moved = session.copy(anchor = session.anchor.copy(before = true))
        val renamed = session.copy(era = session.era.copy(name = "Next"))
        assertNotEquals(chat.digest(), chat.copy(session = moved).digest())
        assertNotEquals(chat.digest(), chat.copy(session = renamed).digest())
    }
}
