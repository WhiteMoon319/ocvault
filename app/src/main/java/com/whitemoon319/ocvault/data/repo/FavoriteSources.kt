package com.whitemoon319.ocvault.data.repo

import com.whitemoon319.ocvault.data.db.ItemDao
import com.whitemoon319.ocvault.data.model.*
import com.whitemoon319.ocvault.data.roleplay.*
import java.security.MessageDigest
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/** In-memory author preview only. Never persist it or pass it to casting or chat history. */
internal data class FavoriteQuote(
    val source: DialogueSource, val title: String, val era: Era, val anchor: SliceAnchor,
    val sequence: Long, val createdAt: Long, val audience: List<String>, val speaker: String, val text: String,
    val partner: String? = null, val input: String? = null,
)

// Length-safe encoding and sorted audiences keep the same reference across JSON round trips.
// Organizing a chat, changing its memory or reordering a set does not change the original words.
private fun signature(vararg parts: String?): String = MessageDigest.getInstance("SHA-256")
    .digest(Json.encodeToString(parts.toList()).toByteArray())
    .joinToString("") { (it.toInt() and 255).toString(16).padStart(2, '0') }

private fun RoleplaySession.forPair(r: Relation) = projectId == r.projectId && id.isNotBlank() &&
    identity.mode == IdentityMode.Character && identity.contact?.let { r.connects(ocId, it.id) } == true

internal fun Transcript.favorites(r: Relation): List<FavoriteQuote> = authorQuotes(r.projectId, r)

internal fun Transcript.authorQuotes(pid: String, r: Relation? = null): List<FavoriteQuote> {
    val s = session
    if (readOnly || s.projectId != pid || r != null && !s.forPair(r) || !s.supported() || s.era.id.isBlank() ||
        SliceClock(listOf(s.era), s.anchor).cutoff == null) return emptyList()
    val partner = s.identity.contact.takeIf { s.identity.mode == IdentityMode.Character }
    return turns.mapNotNull { turn ->
        if (!turn.favorite || !turn.usableBy(s) || turn.sequence <= 0 || turn.id.isBlank()) return@mapNotNull null
        val digest = signature("turn-v1", Json.encodeToString(turn.asDialogue()), s.ocId, s.persona.name,
            partner?.id, partner?.name, s.createdAt.toString(), Json.encodeToString(s.era), Json.encodeToString(s.anchor))
        FavoriteQuote(DialogueSource(false, s.id, turn.id, digest), s.title.ifBlank { s.persona.name },
            s.era, s.anchor, turn.sequence, turn.createdAt, listOfNotNull(partner?.name, s.persona.name),
            s.persona.name, turn.reply, partner?.name, turn.input)
    }
}

private fun GroupRoom.forPair(r: Relation) = projectId == r.projectId && r.fromId != r.toId &&
    r.fromId in ids && r.toId in ids

internal fun GroupThread.favorites(r: Relation): List<FavoriteQuote> = authorQuotes(r.projectId, r)

internal fun GroupThread.authorQuotes(pid: String, r: Relation? = null): List<FavoriteQuote> {
    if (blocked || room.projectId != pid || r != null && !room.forPair(r) || !room.valid() || incomplete || needsReview) return emptyList()
    return lines.mapNotNull { line ->
        if (!line.favorite || !line.complete || line.id in excluded || line.id in disputed ||
            r != null && (r.fromId !in line.audience || r.toId !in line.audience)) return@mapNotNull null
        val ids = line.audience.sorted()
        val names = ids.map(room::displayName)
        val digest = signature("group-v1", Json.encodeToString(line.copy(audience = ids.toSet(), favorite = false)),
            Json.encodeToString(names), line.label(room), room.createdAt.toString(), room.authorOc, room.eventId,
            Json.encodeToString(room.era), Json.encodeToString(room.anchor))
        FavoriteQuote(DialogueSource(true, room.id, line.id, digest), room.title, room.era, room.anchor,
            line.sequence, line.createdAt, names, line.label(room), line.text)
    }
}

internal data class QuoteShelf(val editable: Boolean, val favorites: List<FavoriteQuote>? = null)

private suspend fun ItemDao.favoriteParents(uid: String, pid: String): Set<String> {
    val parents = mutableSetOf<String>()
    for (batch in favoriteCandidates(uid, pid).chunked(48)) for (row in getByIds(uid, batch)) {
        row.turn()?.takeIf { it.projectId == pid && it.favorite }?.let { parents += it.sessionId }
        row.line()?.takeIf { it.projectId == pid && it.favorite }?.let { parents += it.roomId }
    }
    return parents
}

/** Read only while the author is inspecting sources. Reuse the stores' conflict and deletion checks. */
internal suspend fun VaultRepo.favorites(items: ItemDao, r: Relation, only: DialogueSource? = null): List<FavoriteQuote> =
    authorQuotes(items, r.projectId, only, r)

internal suspend fun VaultRepo.authorQuotes(
    items: ItemDao, pid: String, only: DialogueSource? = null, r: Relation? = null,
): List<FavoriteQuote> {
    val result = mutableListOf<FavoriteQuote>()
    // Preselect parent IDs, not all payloads. Bound the number of message bodies resident at once.
    val ids = if (only == null) items.favoriteParents(uid, pid) else setOf(only.parentId)
    for (id in ids) {
        val row = items.get(uid, id)?.takeUnless { it.deleted } ?: continue
        if (row.kind == Kind.RoleplaySession.wire) roleplay.read(row.id)?.let { result += it.authorQuotes(pid, r) }
        if (row.kind == Kind.GroupRoom.wire) groups.read(pid, row.id)?.let { result += it.authorQuotes(pid, r) }
    }
    return result.sortedWith(compareByDescending<FavoriteQuote> { it.createdAt }.thenBy { it.source.lineId })
}

/** Freeze the target as shown. A null slot opens all links, including those left by deleted stages. */
internal class QuoteRequest(val relation: Relation, val slot: ChangeSlot?, val axis: Timeline) {
    private val shown = BondIndex(axis)
    private val history = shown.history(relation)
    val target = slot?.let { history.target(it, shown) }
    val links = relation.dialogueLinks.filter { slot == null || it.slot == slot }
    fun current(link: DialogueLink) = history.target(link.slot, shown)?.matches(relation, link) == true
    fun accepts(live: Timeline): Boolean {
        if (axis.projectId != relation.projectId || !relation.sourcesUnchanged(axis, live)) return false
        val index = BondIndex(live)
        return target == null || (index.history(relation).target(target.slot, index) == target &&
            index.source(target.eventId)?.copy(updatedAt = 0) == shown.source(target.eventId)?.copy(updatedAt = 0))
    }
}
