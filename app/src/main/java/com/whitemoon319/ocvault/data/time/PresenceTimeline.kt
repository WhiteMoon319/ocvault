package com.whitemoon319.ocvault.data.time

import java.util.TreeMap

@kotlinx.serialization.Serializable
internal data class BodyRef(val history: HistoryRef, val id: String) {
    init { require(id.isNotBlank()) }
    val nativeMind get() = MindRef(this)
}

/** A later visit by the same character has its own journey step. */
@kotlinx.serialization.Serializable
internal data class MindRef(val origin: BodyRef, val stepId: String = "original") {
    init { require(stepId.isNotBlank()) }
}

internal data class BodyState(
    val controller: MindRef?, val observers: Set<MindRef> = emptySet(),
    val wounds: List<String> = emptyList(), val alive: Boolean = true, val revision: Long = 0,
)

internal data class Participation(
    val occurrence: OccurrenceRef, val checkpoint: Long, val body: BodyRef,
    val actor: MindRef, val witnesses: Set<MindRef>,
)

/**
 * A project-local, append-only model for the isolated trial. Common checkpoints order transitions
 * even when local time is paused. Readers see the last complete frame at or before the checkpoint.
 * A frame never owns the private text of a character's archive or a roleplay session.
 */
internal class PresenceTimeline(private val clock: ParallelClock, bodies: Collection<BodyRef>) {
    private val initial = bodies.associateWith { BodyState(it.nativeMind) }
    private val frames = TreeMap<Long, Map<BodyRef, BodyState>>()
    private val actions = linkedMapOf<OccurrenceRef, Participation>()
    private val current get() = frames.lastEntry()?.value ?: initial

    init {
        require(initial.size == bodies.size && bodies.all { it.history.projectId == clock.projectId })
    }

    @Synchronized fun at(body: BodyRef, checkpoint: Long): BodyState? {
        if (clock.at(body.history, checkpoint) == null) return null
        return (frames.floorEntry(checkpoint)?.value ?: initial)[body]
    }

    /** Read every endpoint under the same lock, including during background delivery. */
    @Synchronized fun snapshot(checkpoint: Long): Map<BodyRef, BodyState?> {
        val frame = frames.floorEntry(checkpoint)?.value ?: initial
        val aligned = clock.positions(checkpoint)
        return frame.mapValues { (body, state) -> state.takeIf { aligned[body.history] != null } }
    }

    @Synchronized fun participation(id: OccurrenceRef): Participation? = actions[id]

    /** Perception records do not grant access to the other occupants' past or permission to send it. */
    @Synchronized fun witnessed(mind: MindRef, through: Long): List<OccurrenceRef> =
        actions.values.filter { it.checkpoint <= through && mind in it.witnesses }.map { it.occurrence }

    private fun live(body: BodyRef, checkpoint: Long): BodyState? {
        if (frames.isNotEmpty() && checkpoint < frames.lastKey()) return null
        return at(body, checkpoint)?.takeIf { it.alive }
    }

    // Build both sides first. A failed validation does not close an old interval or alter a revision.
    private fun publish(checkpoint: Long, vararg changes: Pair<BodyRef, BodyState>): Boolean {
        val next = current.toMutableMap()
        for ((body, state) in changes) next[body] = state.copy(revision = state.revision + 1)
        val present = mutableSetOf<MindRef>()
        for (state in next.values) {
            if (state.controller != null && !present.add(state.controller)) return false
            if (state.observers.any { !present.add(it) }) return false
        }
        frames[checkpoint] = next
        return true
    }

    @Synchronized fun borrow(checkpoint: Long, home: BodyRef, host: BodyRef): Boolean {
        if (home == host) return false
        val source = live(home, checkpoint) ?: return false
        val target = live(host, checkpoint) ?: return false
        if (source.controller != home.nativeMind || source.observers.isNotEmpty() ||
            target.controller != host.nativeMind || target.observers.isNotEmpty()) return false
        return publish(checkpoint, home to source.copy(controller = null),
            host to target.copy(controller = home.nativeMind, observers = setOf(host.nativeMind)))
    }

    @Synchronized fun handOver(checkpoint: Long, body: BodyRef, to: MindRef): Boolean {
        val old = live(body, checkpoint) ?: return false
        val prior = old.controller ?: return false
        if (to !in old.observers) return false
        return publish(checkpoint, body to old.copy(controller = to, observers = old.observers - to + prior))
    }

    @Synchronized fun returnHome(checkpoint: Long, home: BodyRef, host: BodyRef): Boolean {
        if (home == host) return false
        val origin = live(home, checkpoint) ?: return false
        val shared = live(host, checkpoint) ?: return false
        if (origin.controller != null || origin.observers.isNotEmpty()) return false
        val occupants = shared.observers + (shared.controller ?: return false)
        if (occupants != setOf(home.nativeMind, host.nativeMind)) return false
        return publish(checkpoint, home to origin.copy(controller = home.nativeMind),
            host to shared.copy(controller = host.nativeMind, observers = emptySet()))
    }

    /** Injury affects the current body, including an unattended one. Death of an occupied body
     * needs an explicit decision about its occupants and is outside this trial. */
    @Synchronized fun injure(checkpoint: Long, body: BodyRef, wound: String, fatal: Boolean = false): Boolean {
        val state = live(body, checkpoint) ?: return false
        if (wound.isBlank() || fatal && (state.controller != null || state.observers.isNotEmpty())) return false
        return publish(checkpoint, body to state.copy(wounds = state.wounds + wound, alive = !fatal))
    }

    @Synchronized fun act(
        checkpoint: Long, body: BodyRef, occurrence: OccurrenceRef, witnesses: Set<MindRef> = emptySet(),
    ): Boolean {
        if (occurrence.history != body.history || occurrence in actions) return false
        val state = live(body, checkpoint) ?: return false
        val actor = state.controller ?: return false
        if (witnesses.any { it != actor && it !in state.observers }) return false
        if (!publish(checkpoint, body to state)) return false
        actions[occurrence] = Participation(occurrence, checkpoint, body, actor, witnesses.toSet())
        return true
    }

    /** Preview only. Rewinding one history must never silently rewind somebody else's body. */
    @Synchronized fun reviewReset(history: HistoryRef, now: Long, rewindTo: Long): ResetReview? {
        if (rewindTo >= now || (frames.isNotEmpty() && now < frames.lastKey())) return null
        if (clock.at(history, now) == null || clock.at(history, rewindTo) == null) return null
        val earlier = frames.floorEntry(rewindTo)?.value ?: initial
        val affected = current.keys.filter { it.history == history }
        if (affected.isEmpty()) return null
        return ResetReview(history, now, rewindTo,
            affected.associateWith { current.getValue(it) }, affected.associateWith { earlier.getValue(it) },
            current.crossings(history, clock, now), earlier.crossings(history, clock, rewindTo),
            actions.values.filter { it.occurrence.history == history && it.checkpoint > rewindTo },
            pending.values.filter { it.first.body.history == history || it.second.body.history == history }
                .map { it.id },
        )
    }

    @Synchronized fun previewSwap(id: String, checkpoint: Long, a: BodyRef, b: BodyRef): Swap? {
        if (id.isBlank() || a == b) return null
        fun endpoint(body: BodyRef): SwapEndpoint? {
            val state = live(body, checkpoint) ?: return null
            if (state.observers.isNotEmpty()) return null
            return SwapEndpoint(body, state.controller ?: return null, state.revision)
        }
        return Swap(id, checkpoint, endpoint(a) ?: return null, endpoint(b) ?: return null)
    }

    private val pending = mutableMapOf<String, Swap>()
    private val completed = mutableMapOf<String, Swap>()

    /** The first arrival fixes the expected pair. Redelivery of that same half cannot complete it. */
    @Synchronized fun receive(part: SwapPart): Delivery {
        completed[part.id]?.let { return if (part in it) Delivery.Duplicate else Delivery.Conflict }
        val plan = pending[part.id]
        if (plan == null) {
            val preview = previewSwap(part.id, part.checkpoint, part.from.body, part.to) ?: return Delivery.Conflict
            if (part != preview.outbound) return Delivery.Conflict
            pending[part.id] = preview
            return Delivery.Waiting
        }
        if (part !in plan) return Delivery.Conflict
        if (plan != previewSwap(plan.id, plan.checkpoint, plan.first.body, plan.second.body)) return Delivery.Conflict
        if (part == plan.outbound) return Delivery.Waiting
        val a = plan.first.body
        val b = plan.second.body
        val prior = current
        if (!publish(plan.checkpoint, a to prior.getValue(a).copy(controller = plan.second.mind),
                b to prior.getValue(b).copy(controller = plan.first.mind))) return Delivery.Conflict
        pending.remove(part.id)
        completed[part.id] = plan
        return Delivery.Applied
    }
}
