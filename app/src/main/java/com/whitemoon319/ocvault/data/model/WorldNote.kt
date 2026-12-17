package com.whitemoon319.ocvault.data.model

import com.whitemoon319.ocvault.data.roleplay.SliceAnchor
import com.whitemoon319.ocvault.data.roleplay.SliceClock
import kotlinx.serialization.Serializable
import java.security.MessageDigest

@Serializable internal enum class NoteKind { Link, Fact, Rule, Alias, Summary, Template, Identity }
@Serializable internal enum class TargetKind { World, Oc, Event, Article }

/** One independently synchronised assertion. A move never silently transfers evidence to another world. */
@Serializable
internal data class WorldNote(
    val id: String = newId(),
    val projectId: String,
    val rootId: String,
    val ownerId: String,
    val kind: NoteKind,
    val label: String,
    val text: String = "",
    val target: TargetKind? = null,
    val targetId: String? = null,
    val reverse: Boolean = false,
    val mutual: Boolean = false,
    val since: Stamp? = null,
    val until: Stamp? = null,
    val eventId: String? = null,
    val sourceId: String? = null,
    val sourceHash: String? = null,
    val confirmed: Boolean = false,
    val version: Int = 1,
    val evidence: List<String> = emptyList(),
    val image: String? = null,
    val cover: Boolean = false,
) {
    fun fields() = text.lines().map(String::trim).filter(String::isNotEmpty).distinct()
    fun validShape() = version == 1 && listOf(id, projectId, rootId, ownerId, label).all { it.isNotBlank() } &&
        (!cover || image != null && ownerId == rootId) &&
        (image == null || kind == NoteKind.Summary && image.length in 4..163840 && image.startsWith("/9j/")) &&
        evidence.size <= 24 && evidence.sumOf { it.length } <= 6000 && label.length <= 120 && text.length <= 16000 &&
        (if (kind == NoteKind.Link) target != null && !targetId.isNullOrBlank() &&
            !(target == TargetKind.World && targetId == ownerId) && !(reverse && mutual)
        else if (kind == NoteKind.Identity) target == TargetKind.Oc && !targetId.isNullOrBlank() &&
            !reverse && !mutual && text.isNotBlank()
        else target == null && targetId == null && !reverse && !mutual &&
            (kind == NoteKind.Alias || text.isNotBlank() || image != null)) &&
        (kind != NoteKind.Template || fields().size in 1..60 && fields().all { it.length <= 80 }) &&
        (eventId == null || since == null) && (sourceId == null) == (sourceHash == null)

    fun starts(events: Map<String, TimelineEvent>) = if (eventId == null) since else events[eventId]?.stamp
    fun inTime(events: Map<String, TimelineEvent>, clock: SliceClock?): Boolean {
        if (eventId != null && eventId !in events) return false
        if (clock == null) return true
        return clock.active(starts(events), until) &&
            (target != TargetKind.Event || events[targetId]?.let { clock.includes(it.stamp) } == true)
    }
}

internal fun String.worldHash(): String = MessageDigest.getInstance("SHA-256")
    .digest(toByteArray()).joinToString("") { "%02x".format(it) }

internal fun Article.evidenceHash() = listOf(id, title, body, eventId.orEmpty(), stamp.toString(),
    linkedWorldIds.toString()).joinToString("\u0000").worldHash()
