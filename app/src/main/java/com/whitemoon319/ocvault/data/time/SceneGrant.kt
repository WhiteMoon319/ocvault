package com.whitemoon319.ocvault.data.time

import com.whitemoon319.ocvault.data.model.*
import com.whitemoon319.ocvault.data.roleplay.*

/** Transient author choice. No reusable capability is serialized into a room, projection or preset. */
internal data class SceneGrant(val roomId: String, val body: BodyRef, val mind: MindRef,
    val at: Focus, val node: Int, val note: KnowledgeNote)

/** Only the local body's own explicitly confirmed knowledge can be lent to its present controller.
 * The archive can revoke a permission after a fork. Both records must still agree before sending. */
internal fun TimePacket.options(main: Timeline, chat: LineChat, speaker: String): List<SceneGrant> {
    val b = book
    if (chat !in b.studio.chats || !chat.validNow(b, main) || chat.node != b.studio.end) return emptyList()
    val mind = chat.identities[speaker] ?: return emptyList()
    val body = BodyRef(b.active.history, speaker)
    if (mind == body.nativeMind) return emptyList()
    val rows = source.map { it.entity() }
    val owner = source.singleOrNull { it.kind == Kind.Oc.wire && it.id == speaker } ?: return emptyList()
    val person = trialJson.decodeFromString<Oc>(owner.payload)
    if (person.projectId != b.projectId || person.id != speaker) return emptyList()
    val anchor = b.anchorAt(main, chat.at.event, false) ?: return emptyList()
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
        SceneGrant(chat.room.id, body, mind, chat.at, chat.node, note)
    }
}

/** Rebuild the request from the current packet, never from cached preview text. */
internal fun TimePacket.dialogue(main: Timeline, chat: LineChat, speaker: String, grant: SceneGrant?): Dialogue {
    val rows = source.map { it.entity() }
    val read = readMainline(Treaty.owner, book.projectId, rows, emptySet()) as? MainlineRead.Ready ?: throw TrialConflict()
    if (!read.matches(main)) throw TrialConflict()
    if (grant == null) return chat.request(book, main, speaker)
    require(grant in options(main, chat, speaker))
    val cast = chat.room.members.map { if (it.ocId == speaker) it.copy(memory = grant.note.fact.text) else it }
    return GroupThread(chat.room.copy(members = cast), chat.lines).request(speaker)
}
