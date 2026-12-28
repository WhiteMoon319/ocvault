package com.whitemoon319.ocvault.data.time

import com.whitemoon319.ocvault.data.model.*
import com.whitemoon319.ocvault.data.roleplay.*
import kotlinx.serialization.Serializable

/** An author-controlled group. No archive text is loaded into the room by default. */
@Serializable
internal data class LineChat(val at: Focus, val node: Int, val room: GroupRoom,
    val identities: Map<String, MindRef>, val grants: Set<String>, val lines: List<GroupLine> = emptyList(),
    val castChanges: List<String> = emptyList()) {
    fun validate(book: ProjectLines) {
        require(room.projectId == book.projectId && room.valid() && room.ids == identities.keys)
        require(room.members.all { it.details.isEmpty() && it.memory.isEmpty() } && room.ids.containsAll(grants))
        require(room.anchor.stamp == at.event.stamp && room.eventId == at.event.id && room.authorOc == null)
        require(room.members.all { it.age == null } && room.readers.isEmpty())
        identities.values.forEach { book.byHistory(it.origin.history) }
        require(room.summary.isEmpty() && room.scene.isEmpty() && node in 0..book.studio.end)
        require(lines.map { it.id }.toSet().size == lines.size && lines.all {
            it.belongs(room) && it.action == GroupAction.Speech && it.complete && it.audience == room.ids
        })
        require(GroupThread(room, lines).ready && identities.values.all { it.origin.history.projectId == book.projectId })
    }
    fun validNow(book: ProjectLines, main: Timeline): Boolean {
        if (node != book.studio.end || !at.current(book, main) || at.line != book.selected) return false
        if (book.staleActs(main).isNotEmpty()) return false
        if (castChanges != book.castChanges(at.line, room.ids)) return false
        val frame = book.studio.replay(book)
        return identities.all { (id, mind) ->
            val body = book.sceneBody(BodyRef(book.active.history, id))
            frame.location(body) == book.active.history && frame[body].controller == mind
        }
    }
    fun request(book: ProjectLines, main: Timeline, speaker: String): Dialogue {
        require(this in book.studio.chats && validNow(book, main) && speaker in room.ids)
        val members = room.members.map { member ->
            val id = member.ocId
            val memory = if (id == speaker && id in grants && identities[id] == BodyRef(book.active.history, id).nativeMind)
                book.active.round?.memories?.get(id).orEmpty() else ""
            member.copy(memory = memory)
        }
        return GroupThread(room.copy(members = members), lines).request(speaker)
    }
}

/** A later return cannot silently re-grant permissions to a room from before a swap. */
internal fun ProjectLines.castChanges(line: String, ids: Set<String>): List<String> {
    val history = line(line).history
    val members = ids.mapTo(hashSetOf()) { sceneBody(BodyRef(history,it)) }
    fun involved(ref: BodyRef?) = ref in members
    return studio.acts.filter { it.move != Move.Wound && it.move != Move.Act &&
        (involved(it.body) || involved(it.other)) && it.at?.let(::suspended) != true }.map { it.id }
}

internal fun ProjectLines.openChat(mainAxis: Timeline, at: Focus, names: Map<String, String>,
    title: String, grants: Set<String> = emptySet()): ProjectLines {
    require(at.line == selected && at.current(this, mainAxis) && names.size >= 2)
    val frame = studio.replay(this)
    val members = names.map { (id, name) -> GroupMember(id, name, null, emptyList()) }
    val identities = names.keys.associateWith { id ->
        val body = sceneBody(BodyRef(active.history, id))
        require(frame.location(body) == active.history)
        requireNotNull(frame[body].controller)
    }
    val stamp = at.event.stamp
    val era = requireNotNull(TimelineMath.eraOf(active.axis(mainAxis).eras, stamp.eraId))
    val room = GroupRoom(newId(), projectId, title.trim(), SliceAnchor(stamp), era, members,
        names.keys.toSet(), "✎", nowMs(), eventId = at.event.id)
    val chat = LineChat(at, studio.end, room, identities, grants.toSet(), castChanges = castChanges(selected, room.ids))
    return copy(studio = studio.copy(chats = studio.chats + chat)).checked(projectId)
}

internal fun ProjectLines.updateChat(chat: LineChat, next: LineChat): ProjectLines {
    require(chat.node == studio.end && chat in studio.chats && chat.at.line == selected && chat.copy(grants = next.grants, lines = next.lines) == next)
    require(next.lines.take(chat.lines.size) == chat.lines)
    return copy(studio = studio.copy(chats = studio.chats.map { if (it == chat) next else it })).checked(projectId)
}

internal fun ProjectLines.say(mainAxis: Timeline, chat: LineChat, speaker: String, text: String): ProjectLines {
    require(chat.validNow(this, mainAxis) && text.validStoryText())
    val line = GroupThread(chat.room, chat.lines).newLine(GroupAction.Speech, speaker)
        .copy(text = text.trim(), state = TurnState.Complete)
    return updateChat(chat, chat.copy(lines = chat.lines + line))
}
