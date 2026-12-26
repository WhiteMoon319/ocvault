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
internal enum class KnowledgeMode { Known, Belief, Rumor, Secret }

internal fun KnowledgeNote.normalized() = copy(fact = fact.normalized())

@Serializable
internal data class Perspective(
    val text: String,
    val from: Stamp,
    val until: Stamp? = null,
    val belief: Boolean = false,
    val eventId: String? = null,
    val eventDigest: String? = null,
    /** New records can distinguish hearsay and deliberate concealment. */
    val mode: KnowledgeMode = KnowledgeMode.Known,
)

internal val Perspective.effectiveMode: KnowledgeMode
    get() = if (mode == KnowledgeMode.Known && belief) KnowledgeMode.Belief else mode

internal fun Perspective.normalized(): Perspective {
    val resolved = effectiveMode
    return copy(mode = resolved, belief = resolved == KnowledgeMode.Belief)
}

internal fun TimelineEvent.digest(): String {
    val stable = copy(updatedAt = 0, overrides = overrides.toSortedMap().mapValues { it.value.toSortedMap() })
    return MessageDigest.getInstance("SHA-256").digest(Json.encodeToString(stable).toByteArray())
        .joinToString("") { (it.toInt() and 255).toString(16).padStart(2, '0') }
}

internal fun Perspective.validFor(timeline: Timeline): Boolean {
    val clock = SliceClock(timeline.eras, SliceAnchor(from))
    if (text.isBlank() || !clock.valid(from, until)) return false
    if (eventId == null) return eventDigest == null
    if (timeline.pendingEvents.any { it.id == eventId }) return false
    val source = timeline.events.singleOrNull { it.id == eventId } ?: return false
    return clock.includes(source.stamp) && source.digest() == eventDigest
}

/** 角色只读到作者填写的主观文本。即使在场也不自动获知事件标题、备注和原因。 */
internal data class KnownFact(
    val text: String, val belief: Boolean, val id: String,
    val mode: KnowledgeMode = if (belief) KnowledgeMode.Belief else KnowledgeMode.Known,
)

internal fun CharacterArchive.knownAt(anchor: SliceAnchor): List<KnownFact> {
    return knownAt(SliceClock(timeline, anchor))
}

// An older citation is evidence, not the time the character learned this fact.
internal fun Perspective.startEvent(index: BondIndex): String? = eventId?.takeIf { id ->
    index.source(id)?.let { index.key(it.stamp) == index.key(from) } == true
}

internal fun CharacterArchive.knownAt(clock: SliceClock): List<KnownFact> {
    if (!clock.active(subject.birth, subject.death)) return emptyList()
    val index = BondIndex(timeline)
    return knowledge.filter { it.projectId == project.id && it.ocId == subject.id }
        .filter { note ->
            val fact = note.fact
            clock.active(fact.from, fact.until, fact.startEvent(index)) && fact.validFor(timeline)
        }
        .sortedBy { clock.key(it.fact.from) }.map {
            val fact = it.fact.normalized()
            KnownFact(fact.text, fact.belief, it.id, fact.effectiveMode)
        }
}
