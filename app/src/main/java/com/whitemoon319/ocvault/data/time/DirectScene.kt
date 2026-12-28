package com.whitemoon319.ocvault.data.time

import com.whitemoon319.ocvault.data.model.*
import com.whitemoon319.ocvault.data.roleplay.*
import kotlinx.serialization.Serializable

/** The transcript can keep the words the author accepted. A borrowed source itself is never saved. */
@Serializable internal data class Exchange(val question: String, val reply: String, val privateOnly: Boolean)

@Serializable internal data class DirectScene(val id: String, val at: Focus, val node: Int, val body: BodyRef,
    val mind: MindRef, val name: String, val changes: List<String>, val exchanges: List<Exchange> = emptyList()) {
    fun validate(book: ProjectLines) {
        require(id.isNotBlank() && name.validStoryText() && node in 0..book.studio.end)
        require(body.history == book.line(at.line).history && book.byHistory(mind.origin.history).history == mind.origin.history)
        require(changes.distinct() == changes && changes.none { it.isBlank() })
        require(exchanges.all { it.question.validStoryText() && it.question.length <= RoleplayPrompt.MAX_INPUT &&
            it.reply.validStoryText() && it.reply.length <= RoleplayPrompt.MAX_REPLY })
    }

    fun available(book: ProjectLines, main: Timeline): Boolean {
        if (node != book.studio.end || this !in book.studio.direct || at.line != book.selected || !at.current(book, main) ||
            changes != book.castChanges(at.line, setOf(body.id))) return false
        if (book.staleActs(main).isNotEmpty()) return false
        val frame = book.studio.replay(book)
        val physical = book.sceneBody(body)
        return frame.location(physical) == body.history && frame[physical].controller == mind
    }

    // Lookup, history and summaries can see exactly this list. Never add an authorized turn to it.
    fun ordinaryTurns() = exchanges.filterNot { it.privateOnly }.mapIndexed { i, turn ->
        RoleplayTurn("$id-$i", body.history.projectId, id, i + 1L, 0, turn.question, turn.reply, TurnState.Complete)
    }
}

internal fun ProjectLines.startDirect(main: Timeline, at: Focus, speaker: String, name: String): ProjectLines {
    require(at.line == selected && at.current(this, main) && anchorAt(main, at.event, false) != null)
    val body = BodyRef(active.history, speaker)
    val frame = studio.replay(this)
    val physical = sceneBody(body)
    require(frame.location(physical) == active.history)
    val chat = DirectScene(newId(), at, studio.end, body, requireNotNull(frame[physical].controller), name,
        castChanges(selected, setOf(speaker)))
    return copy(studio = studio.copy(direct = studio.direct + chat)).checked(projectId)
}

internal fun TimePacket.options(main: Timeline, chat: DirectScene): List<SceneGrant> {
    if (!chat.available(book, main)) return emptyList()
    return loans(main, chat.id, chat.body, chat.mind, chat.at, chat.node, chat.exchanges.size)
}

private fun TimePacket.opening(main: Timeline, chat: DirectScene, grant: SceneGrant?): RoleplaySession {
    require(chat.available(book, main))
    checkScene(main, chat.at, mapOf(chat.body.id to chat.name))
    val point = requireNotNull(book.anchorAt(main, chat.at.event, false))
    val era = requireNotNull(TimelineMath.eraOf(book.active.axis(main).eras, point.stamp.eraId))
    val details = if (grant == null) emptyList() else {
        require(grant in options(main, chat))
        listOf(Detail(TraitKind.Fact, grant.note.fact.text))
    }
    return RoleplaySession(chat.id, book.projectId, chat.body.id, SliceAnchor(point.stamp, false, point.occurrenceId),
        era, Persona(chat.name, null, details, ""), 0)
}

internal fun TimePacket.directRequest(main: Timeline, chat: DirectScene, input: String, grant: SceneGrant?): Dialogue =
    RoleplayPrompt.build(opening(main, chat, grant), chat.ordinaryTurns(), input)

internal fun TimePacket.summaryPage(main: Timeline, chat: DirectScene, skipLatest: Int = 0): MemoryPage? =
    opening(main, chat, null).memoryPage(chat.ordinaryTurns(), skipLatest)

internal fun TimePacket.acceptReply(main: Timeline, chat: DirectScene, input: String, reply: String, grant: SceneGrant?): ProjectLines {
    opening(main, chat, grant)
    val next = chat.copy(exchanges = chat.exchanges + Exchange(input, reply, grant != null))
    return book.copy(studio = book.studio.copy(direct = book.studio.direct.map { if (it == chat) next else it }))
        .checked(book.projectId)
}
