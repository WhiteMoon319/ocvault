package com.whitemoon319.ocvault.data.model

import kotlinx.serialization.Serializable

/** A phase has a stable ID even when several changes share the same event. */
@Serializable
data class ChangeSlot(val kind: ChangeKind, val phaseId: String? = null)

@Serializable
data class DialogueSource(val group: Boolean, val parentId: String, val lineId: String, val digest: String)

/** Author-only pointer. No dialogue, scene, memory, persona or inferred fact is copied. */
@Serializable
data class DialogueLink(
    val relationId: String, val slot: ChangeSlot, val eventId: String? = null,
    // String preserves large sort keys through the JavaScript sync backend.
    val date: Stamp, val dateKey: String,
    val sideId: String, val source: DialogueSource,
)

internal data class ChangeTarget(
    val slot: ChangeSlot, val name: String, val eventId: String?, val date: Stamp, val dateKey: Long,
) {
    fun matches(r: Relation, link: DialogueLink) = link.relationId == r.id && link.slot == slot &&
        link.eventId == eventId && link.date == date && link.dateKey == dateKey.toString() && r.hasSide(link.sideId)
}

internal fun Relation.hasSide(id: String) = id.isNotBlank() && (id == fromId || id == toId)

internal fun BondHistory.target(slot: ChangeSlot, index: BondIndex): ChangeTarget? {
    if (issue != null || (slot.phaseId != null) != (slot.kind == ChangeKind.Phase)) return null
    fun at(name: String, event: String?, date: Stamp?): ChangeTarget? {
        if (date == null || event?.isBlank() == true) return null
        val resolved = index.resolvedStamp(date) ?: return null
        return ChangeTarget(slot, name, event, resolved, index.key(resolved) ?: return null)
    }
    return when (slot.kind) {
        ChangeKind.Start -> at(base.type, base.startEventId, span.since)
        ChangeKind.End -> at(base.type, base.endEventId, span.until)
        ChangeKind.Phase -> points.singleOrNull { it.phase.id == slot.phaseId }?.let {
            at(it.phase.name, it.phase.eventId, it.date)
        }
    }
}

internal fun Relation.addLink(target: ChangeTarget, side: String, source: DialogueSource): Relation? {
    if (!hasSide(side) || dialogueLinks.any { it.slot == target.slot && it.sideId == side &&
            it.source.lineId == source.lineId }) return null
    val link = DialogueLink(id, target.slot, target.eventId, target.date, target.dateKey.toString(), side, source)
    return copy(dialogueLinks = dialogueLinks + link)
}

internal fun Relation.withoutLink(link: DialogueLink): Relation? =
    if (link !in dialogueLinks) null else copy(dialogueLinks = dialogueLinks - link)
