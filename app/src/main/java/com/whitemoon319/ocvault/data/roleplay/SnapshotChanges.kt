package com.whitemoon319.ocvault.data.roleplay

import java.security.MessageDigest
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/** Detect changes in the available sources without storing unselected text or IDs. */
internal fun Casting.sourceDigest(): String {
    val keys = options.map { it.kind.name + "/" + it.sourceId.orEmpty() }.sorted()
    val digest = MessageDigest.getInstance("SHA-256")
    digest.update(Json.encodeToString(keys).toByteArray())
    // Maintain previous digests for unrestricted sessions.
    if (audiences.isNotEmpty()) digest.update(Json.encodeToString(audiences.toSortedMap().toMap()).toByteArray())
    return digest.digest()
        .joinToString("") { (it.toInt() and 255).toString(16).padStart(2, '0') }
}

internal data class DetailChange(val previous: Detail, val current: Detail?)
internal data class SnapshotChanges(
    val current: Casting?,
    val profileChanged: Boolean = false,
    val peerChanged: Boolean = false,
    val changes: List<DetailChange> = emptyList(),
    val sourcesChanged: Boolean = false,
    val boundaryChanged: Boolean = false,
) {
    val changed get() = boundaryChanged || current == null || profileChanged || peerChanged || changes.isNotEmpty() || sourcesChanged
}

private fun Detail.sameSource(other: Detail): Boolean {
    if (sourceId == null || sourceId != other.sourceId) return false
    return kind == other.kind || (kind.isKnowledge && other.kind.isKnowledge)
}

private val TraitKind.isKnowledge get() = this == TraitKind.Fact || this == TraitKind.Belief

// v1 stored only display values. Never guess a replacement from a matching label.
private fun Detail.matches(old: Detail) = if (old.sourceId != null) old == this
    else old.kind == kind && old.text == text && old.label == label && old.knowledgeMode == knowledgeMode

internal fun RoleplaySession.compareWith(cast: Casting?): SnapshotChanges {
    if (cast == null || projectId != cast.projectId || ocId != cast.ocId ||
        anchor != cast.anchor || era.id != cast.era.id || era.startAbsolute != cast.era.startAbsolute)
        return SnapshotChanges(null)
    val permitted = cast.options.filter { cast.permits(it, identity) }
    val changes = (persona.details + lookup).mapNotNull { old ->
        if (permitted.any { it.matches(old) }) null
        else DetailChange(old, permitted.singleOrNull { old.sameSource(it) })
    }
    val peer = identity.contact
    return SnapshotChanges(cast,
        profileChanged = persona.name != cast.name || persona.age != cast.age || era.name != cast.era.name,
        peerChanged = peer != null && peer !in cast.contacts,
        changes = changes,
        sourcesChanged = orderDigest != cast.orderDigest ||
            sourceDigest != null && sourceDigest != cast.sourceDigest() && changes.isEmpty())
}

// Only reselect an exact, unambiguous match. Never preselect new or edited content.
internal fun Casting.reselect(previous: RoleplaySession, lookupOnly: Boolean = false): List<Int> {
    if (orderDigest != previous.orderDigest || previous.compareWith(this).current == null) return emptyList()
    val oldDetails = if (lookupOnly) previous.lookup else previous.persona.details + previous.lookup
    return oldDetails.mapNotNull { old ->
        options.indices.singleOrNull { options[it] == old && old.ruleKey !in audiences && permits(old, previous.identity) }
    }.distinct()
}

/** A revoked grant may remove the whole casting. Check its boundary independently. */
internal fun RoleplaySession.review(archive: CharacterArchive?): SnapshotChanges {
    val changes = compareWith(archive?.casting(anchor, rootId))
    if (anchor.eventId == null || archive == null) return changes
    val clock = SliceClock(archive.timeline, anchor)
    return changes.copy(boundaryChanged = clock.cutoff == null || clock.orderDigest() != orderDigest)
}
