package com.whitemoon319.ocvault.data.time

import com.whitemoon319.ocvault.data.model.newId
import kotlinx.serialization.Serializable

@Serializable
internal enum class Move { Travel, Borrow, Share, Handover, Swap, Return, Wound, Death, Act, Depart, Settle, Revive, Reclaim }

/** A single persisted operation contains both sides, even for an exchange of two minds. */
@OptIn(kotlinx.serialization.ExperimentalSerializationApi::class)
@Serializable
internal data class TimeAct(val id: String, val node: Int, val move: Move, val body: BodyRef,
    val other: BodyRef? = null, val destination: HistoryRef? = null, val note: String = "",
    val witnesses: Boolean = false, val at: Focus? = null,
    @kotlinx.serialization.EncodeDefault(kotlinx.serialization.EncodeDefault.Mode.NEVER)
    val arrival: Arrival? = null,
    @kotlinx.serialization.EncodeDefault(kotlinx.serialization.EncodeDefault.Mode.NEVER)
    val meeting: String? = null)

internal data class Deed(val action: TimeAct, val controller: MindRef?, val heard: Set<MindRef>)

/** Replaying a checkpoint is a pure read. Body location and mind origin are separate addresses. */
internal class CastFrame(private val book: ProjectLines) {
    private val states = mutableMapOf<BodyRef, BodyState>()
    private val away = mutableMapOf<BodyRef, HistoryRef>()
    private val arrivals = mutableListOf<Ownership>()
    private val natives = mutableMapOf<BodyRef,MindRef>()
    fun native(body: BodyRef) = natives[body] ?: body.nativeMind
    fun home(mind: MindRef) = natives.entries.firstOrNull { it.value == mind }?.key ?: mind.origin
    fun holdings(body: BodyRef) = arrivals.flatMap { it.forBody(body,this) }
    private val detached = mutableSetOf<MindRef>()
    private val sleeping = mutableSetOf<MindRef>()
    val record = mutableListOf<Deed>()
    operator fun get(body: BodyRef) = states[body] ?: BodyState(body.nativeMind)
    fun location(body: BodyRef) = away[body] ?: body.history
    fun present(body: BodyRef) = this[body].observers - sleeping
    fun resting(body: BodyRef) = this[body].observers.intersect(sleeping)
    fun bodies() = states.keys.toList()
    fun free(mind: MindRef) = mind in detached
    fun canReturn(home: BodyRef, host: BodyRef): Boolean {
        val source = this[home]; val target = this[host]
        return home != host && source.alive && source.controller == null && source.observers.isEmpty() &&
            target.alive && target.observers + listOfNotNull(target.controller) == setOf(native(home),native(host))
    }
    fun apply(act: TimeAct) {
        require(act.node in 1..book.studio.end && act.id.isNotBlank())
        require((act.other != null) == (act.move in setOf(Move.Borrow, Move.Share, Move.Return, Move.Swap, Move.Settle)))
        require((act.destination != null) == (act.move == Move.Travel))
        require(act.note.length <= 2000)
        val a = act.body
        val b = act.other
        fun aligned(history: HistoryRef) {
            require(book.studio.tick(book.byHistory(history).id, act.node) != null)
        }
        aligned(location(a))
        if (b != null) { require(a != b); aligned(location(b)) }
        val first = this[a]
        val second = b?.let { this[it] }
        require(first.alive || act.move == Move.Settle || act.move == Move.Revive)
        act.at?.let { require(it.line == book.byHistory(location(a)).id) }
        val speaker = first.controller
        fun put(body: BodyRef, value: BodyState) { states[body] = value.copy(revision = value.revision + 1) }
        when (act.move) {
            Move.Travel -> {
                val dest = requireNotNull(act.destination)
                aligned(dest)
                require(speaker != null)
                if (location(a) == dest) {
                    require(act.arrival != null && act.at != null && act.at != act.arrival.point && dest == a.history)
                    val visitor = act.bodyAtDestination(book)
                    require(visitor != a && visitor !in states)
                    natives[visitor] = MindRef(speaker.origin,act.id)
                    put(visitor, BodyState(native(visitor),wounds=first.wounds))
                } else {
                    away[a] = dest
                    put(a, first)
                }
            }
            Move.Borrow, Move.Share -> {
                require(b != null && second != null && second.alive && speaker == native(a) &&
                    first.observers.isEmpty() && second.controller == native(b) && second.observers.isEmpty())
                put(a, first.copy(controller = null))
                put(b, second.copy(controller = speaker, observers = setOf(native(b))))
                if (act.move == Move.Borrow) sleeping.add(native(b))
            }
            Move.Handover -> {
                val observer = first.observers.single()
                require(speaker != null)
                sleeping.remove(observer)
                put(a, first.copy(controller = observer, observers = setOf(speaker)))
            }
            Move.Return -> {
                require(b != null && second != null && canReturn(a, b))
                sleeping.removeAll(setOf(native(a), native(b)))
                put(a, first.copy(controller = native(a)))
                put(b, second.copy(controller = native(b), observers = emptySet()))
            }
            Move.Swap -> {
                require(b != null && second != null && second.alive && speaker != null && second.controller != null &&
                    first.observers.isEmpty() && second.observers.isEmpty())
                put(a, first.copy(controller = second.controller))
                put(b, second.copy(controller = speaker))
            }
            Move.Wound -> { require(act.note.validStoryText()); put(a, first.copy(wounds = first.wounds + act.note)) }
            Move.Revive -> {
                require(!first.alive && first.controller == null && first.observers.isEmpty())
                put(a,first.copy(alive=true))
            }
            Move.Reclaim -> {
                require(speaker == null && first.observers.isEmpty() && native(a) in detached)
                detached.remove(native(a))
                put(a,first.copy(controller=native(a)))
            }
            Move.Death -> {
                detached.addAll(first.observers + listOfNotNull(speaker))
                sleeping.removeAll(detached)
                put(a, first.copy(alive = false, controller = null, observers = emptySet()))
            }
            Move.Depart -> {
                require(speaker != null)
                detached.add(speaker)
                val next = first.observers.singleOrNull()
                if (next != null) sleeping.remove(next)
                put(a, first.copy(controller = next, observers = emptySet()))
            }
            Move.Settle -> {
                require(b != null && second != null && second.alive && native(a) in detached && second.observers.isEmpty())
                detached.remove(native(a))
                put(b, second.copy(controller = native(a), observers = setOfNotNull(second.controller)))
            }
            Move.Act -> { require(speaker != null && act.note.validStoryText()); put(a, first) }
        }
        for (claim in arrivals) claim.observe(act,this)
        if (act.arrival != null) {
            val holder = act.bodyAtDestination(book)
            arrivals += Ownership(act,holder,requireNotNull(this[holder].controller)).also { it.observe(act,this) }
        }
        val owners = states.values.flatMap { it.observers + listOfNotNull(it.controller) }
        require(owners.size == owners.toSet().size && owners.none(detached::contains))
        val heard = if (act.move != Move.Act) emptySet() else setOfNotNull(speaker) +
            (if (act.witnesses) present(a) else emptySet())
        record.add(Deed(act, speaker, heard))
    }
}

internal fun Studio.replay(book: ProjectLines, through: Int = end): CastFrame {
    val frame = CastFrame(book)
    var previous = 0
    for (operation in acts) {
        require(operation.node >= previous && operation.node <= end)
        previous = operation.node
        if (operation.node <= through && operation.at?.let(book::suspended) != true && operation.arrival?.point?.let(book::suspended) != true) frame.apply(operation)
    }
    return frame
}

internal fun ProjectLines.perform(move: Move, body: BodyRef, second: BodyRef? = null,
    destination: HistoryRef? = null, note: String = "", observers: Boolean = false, at: Focus? = null, arrival: Arrival? = null): ProjectLines {
    val act = TimeAct(newId(), studio.end, move, body, second, destination, note.trim(), observers, at, arrival)
    return copy(studio = studio.copy(acts = studio.acts + act)).checked(projectId)
}
