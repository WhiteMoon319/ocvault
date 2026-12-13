package com.whitemoon319.ocvault.data.roleplay

import com.whitemoon319.ocvault.data.model.*
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.security.MessageDigest

/** 起止、视角和来源必须一起参与同步冲突判断。 */
@Serializable
internal data class KnowledgeNote(
    val id: String,
    val projectId: String,
    val ocId: String,
    val fact: Perspective,
)

@Serializable
internal data class Perspective(
    val text: String,
    val from: Stamp,
    val until: Stamp? = null,
    val belief: Boolean = false,
    val eventId: String? = null,
    val eventDigest: String? = null,
)

internal fun TimelineEvent.digest(): String {
    val stable = copy(updatedAt = 0, overrides = overrides.toSortedMap().mapValues { it.value.toSortedMap() })
    return MessageDigest.getInstance("SHA-256").digest(Json.encodeToString(stable).toByteArray())
        .joinToString("") { (it.toInt() and 255).toString(16).padStart(2, '0') }
}

internal fun Perspective.validFor(timeline: Timeline): Boolean {
    val clock = SliceClock(timeline.eras, SliceAnchor(from))
    if (text.isBlank() || !clock.valid(from, until)) return false
    if (eventId == null) return eventDigest == null
    val source = timeline.events.singleOrNull { it.id == eventId } ?: return false
    return clock.includes(source.stamp) && source.digest() == eventDigest
}

/** 角色只读到作者填写的主观文本。即使在场也不自动获知事件标题、备注和原因。 */
internal data class KnownFact(val text: String, val belief: Boolean, val id: String)

internal fun CharacterArchive.knownAt(anchor: SliceAnchor): List<KnownFact> {
    val clock = SliceClock(timeline.eras, anchor)
    if (!clock.active(subject.birth, subject.death)) return emptyList()
    return knowledge.filter { it.projectId == project.id && it.ocId == subject.id }
        .filter { clock.active(it.fact.from, it.fact.until) && it.fact.validFor(timeline) }
        .sortedBy { clock.key(it.fact.from) }.map { KnownFact(it.fact.text, it.fact.belief, it.id) }
}
