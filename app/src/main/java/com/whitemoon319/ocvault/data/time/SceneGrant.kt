package com.whitemoon319.ocvault.data.time

import com.whitemoon319.ocvault.data.model.*
import com.whitemoon319.ocvault.data.roleplay.*

/** Transient author choice. No reusable capability is serialized into a room, projection or preset. */
internal data class SceneGrant(val roomId: String, val body: BodyRef, val mind: MindRef,
    val at: Focus, val node: Int, val note: KnowledgeNote, val turn: Int)

/** Only the local body's own explicitly confirmed knowledge can be lent to its present controller.
 * The archive can revoke a permission after a fork. Both records must still agree before sending. */
internal fun TimePacket.options(main: Timeline, chat: LineChat, speaker: String): List<SceneGrant> {
    val b = book
    if (chat !in b.studio.chats || !chat.validNow(b, main) || chat.node != b.studio.end) return emptyList()
    val mind = chat.identities[speaker] ?: return emptyList()
    val body = BodyRef(b.active.history, speaker)
    return loans(main, chat.room.id, body, mind, chat.at, chat.node, chat.lines.size)
}

internal fun TimePacket.loans(main: Timeline, roomId: String, body: BodyRef, mind: MindRef,
    at: Focus, node: Int, turn: Int): List<SceneGrant> {
    val b = book
    val speaker = body.id
    if (mind == body.nativeMind || node != b.studio.end) return emptyList()
    val rows = source.map { it.entity() }
    val owner = source.singleOrNull { it.kind == Kind.Oc.wire && it.id == speaker } ?: return emptyList()
    val person = trialJson.decodeFromString<Oc>(owner.payload)
    if (person.projectId != b.projectId || person.id != speaker) return emptyList()
    val anchor = b.anchorAt(main, at.event, false) ?: return emptyList()
    val axis = b.active.axis(main)
    val clock = SliceClock(axis, SliceAnchor(anchor.stamp, false, anchor.occurrenceId))
    val live = HistoryFacts.read(main, rows, emptySet())
    val local = b.resolveAt(main, anchor, live)
    val byId = live.notes.associateBy { it.id }
    return local.facts.notes.mapNotNull { note ->
        if (note.ocId != speaker || note != byId[note.id] || note.fact.effectiveMode != KnowledgeMode.Known ||
            note.fact.text.length !in 1..2000) return@mapNotNull null
        val id = note.id.replace("%", "%25").replace("/", "%2F")
        val rule = person.playVisibility["knowledge:$id"]
        if (rule != null && (rule.hidden || rule.partnerId != null || axis.eras != main.eras ||
                !clock.active(rule.from, rule.until))) return@mapNotNull null
        SceneGrant(roomId, body, mind, at, node, note, turn)
    }
}

/** Rebuild the request from the current packet, never from cached preview text. */
internal fun TimePacket.dialogue(main: Timeline, chat: LineChat, speaker: String, grant: SceneGrant?): Dialogue {
    checkScene(main, chat.at, chat.room.members.associate { it.ocId to it.name })
    if (grant == null) return chat.request(book, main, speaker)
    require(grant in options(main, chat, speaker))
    val cast = chat.room.members.map { if (it.ocId == speaker) it.copy(memory = grant.note.fact.text) else it }
    return GroupThread(chat.room.copy(members = cast), chat.lines).request(speaker)
}

internal fun TimePacket.checkScene(main: Timeline, at: Focus, names: Map<String, String>) {
    val rows = source.map { it.entity() }
    val read = readMainline(Treaty.owner, book.projectId, rows, emptySet()) as? MainlineRead.Ready ?: throw TrialConflict()
    if (!read.matches(main) || book.selected != at.line || !at.current(book, main)) throw TrialConflict()
    val people = if (book.active == book.main) HistoryFacts.read(main, rows, emptySet()).people else emptyList()
    val actual = book.localNames(main, book.active, at.event, people)
    if (names.any { (id, name) -> actual[id] != name }) throw TrialConflict()
}
