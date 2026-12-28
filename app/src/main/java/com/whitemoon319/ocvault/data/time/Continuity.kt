package com.whitemoon319.ocvault.data.time

import com.whitemoon319.ocvault.data.model.*

/** A pin may repeat during a pause. A reversal requires a different history/run. */
internal fun ProjectLines.checkPins(mainAxis: Timeline, added: List<Node>) {
    val previous = mutableMapOf<String, Focus>()
    for (node in studio.nodes) for (pin in node.events) previous[pin.line] = pin
    for (node in added) for (pin in node.events) {
        val local = line(pin.line).axis(mainAxis)
        require(local.cutAt(pin.event, false) != null)
        val last = previous.put(pin.line, pin) ?: continue
        if (last.event.id == pin.event.id) continue
        val before = local.events.singleOrNull { it.id == last.event.id } ?: throw TrialConflict()
        val ordered = local.chronological()
        require(ordered.indexOf(before) < ordered.indexOf(pin.event))
        val x = requireNotNull(before.stamp.reignRange(local.eras))
        val y = requireNotNull(pin.event.stamp.reignRange(local.eras))
        if (x.overlaps(y)) {
            val days = DayIndex(local)
            require(requireNotNull(days.rank(before.id)) <= requireNotNull(days.rank(pin.event.id)))
        }
    }
}

internal fun ProjectLines.staleActs(axis: Timeline) = studio.acts.filter { op ->
    listOfNotNull(op.at,op.arrival?.point).any { !suspended(it) && !it.current(this,axis) }
}

internal fun ProjectLines.roster(axis: Timeline, live: List<Oc>, id: String, point: Int, at: Focus? = null): Map<String, String> {
    val track = line(id)
    val pin = at?.takeIf { it.line == id } ?: studio.nodes.getOrNull(point - 1)?.events?.firstOrNull { it.line == id }
    val available = if (pin == null) track.castBase(live).associate { it.id to it.name.ifBlank { it.id.take(8) } }
    else if (!pin.current(this, axis)) emptyMap() else track.namesAt(axis, pin.event, live)
    val timeline = track.axis(axis)
    val visible = if (pin == null) timeline.events else {
        val cut = timeline.cutAt(pin.event,false) ?: return emptyMap()
        timeline.chronological().take(timeline.inheritedCount(cut))
    }
    val guests = visits(id,axis,visible,point).filter { it.bodyAtDestination(this) != it.body }
    return available + guests.associate { it.guestId to requireNotNull(it.arrival).publicName }
}

/** Only new operations require live membership. Keep old records readable after a deletion. */
internal fun ProjectLines.checkBodies(axis: Timeline, live: List<Oc>, added: List<TimeAct>) {
    if (added.isEmpty()) return
    if (staleActs(axis).isNotEmpty()) throw TrialConflict()
    for (op in added) {
        op.arrival?.let { require(it.point.current(this,axis) && byHistory(op.destination!!).axis(axis).cutAt(it.point.event,false) != null) }
    }
    for (op in added) for (body in listOfNotNull(op.body, op.other)) {
        val track = byHistory(body.history)
        val departing = op.move == Move.Settle && body == op.body
        require(body.id in roster(axis, live, track.id, op.node, op.at) ||
            departing && track.castBase(live).any { it.id == body.id })
    }
}

@kotlinx.serialization.Serializable internal enum class CrossingChoice { Stay, Return, Depart, Follow }
@kotlinx.serialization.Serializable internal data class CrossingId(val host: BodyRef, val guest: BodyRef, val travelled: Boolean)
internal data class RunCrossing(val host: BodyRef, val guest: BodyRef, val observer: Boolean,
    val canReturn: Boolean, val canFollow: Boolean, val injury: List<String>, val travelled: Boolean) {
    val key get() = CrossingId(host,guest,travelled)
}

internal fun ProjectLines.crossingsHere(): List<RunCrossing> {
    val frame = studio.replay(this)
    val here = active.history
    return buildList {
        for (body in frame.bodies()) {
            val state = frame[body]
            val at = frame.location(body)
            if (at != body.history && (at == here || here == body.history)) {
                add(RunCrossing(body,body,false,state.controller != null,at == here,state.wounds,true))
                continue
            }
            for (mind in state.observers + listOfNotNull(state.controller)) {
                val home = frame.home(mind)
                if ((at == here) == (home.history == here)) continue
                val other = frame[home]
                val paired = other.controller == frame.native(body) && state.controller == mind &&
                    state.observers.isEmpty() && other.observers.isEmpty()
                add(RunCrossing(body,home,mind in state.observers,frame.canReturn(home,body) || paired,
                    at == here,state.wounds,false))
            }
        }
    }
}

/** Resolve the transition in a new checkpoint, preserving the entire old checkpoint for playback. */
internal fun ProjectLines.beginReviewedRound(axis: Timeline, draft: RoundDraft): ProjectLines {
    val crossing = crossingsHere()
    val choices = draft.choicesFor(crossing)
    require(choices.size == crossing.size && choices.keys.containsAll(draft.byCrossing.keys))
    require(draft.decisions.keys.all { host -> crossing.count { it.host == host } == 1 })
    require(crossing.filter { choices[it.key] == CrossingChoice.Follow }.groupBy { it.host }.values.none { it.size > 1 })
    val (start, trigger, before, memories, loop, rule) = draft
    var next = rewind(axis, start, trigger, before, memories, loop, rule)
    if (draft.kept.isNotEmpty()) {
        require(active.carryOptions(axis,start,trigger,before).containsAll(draft.kept))
        next = next.edit(next.active.copy(round=requireNotNull(next.active.round).copy(kept=draft.kept.toList())))
    }
    if (crossing.isEmpty()) return next
    val updated = next.active.history
    val clocks = next.lines.associate { it.id to if (next.studio.tick(it.id) != null || it.history == updated) 0L else null }
    next = next.advance(clocks)
    val handled = mutableSetOf<CrossingId>()
    for (x in crossing) {
        if (x.key in handled) continue
        val choice = choices.getValue(x.key)
        if (choice == CrossingChoice.Stay) continue
        val frame = next.studio.replay(next)
        if (x.travelled) {
            val destination = when (choice) {
                CrossingChoice.Return -> x.host.history
                CrossingChoice.Follow -> updated
                else -> error("Travel requires a destination")
            }
            next = next.perform(Move.Travel,x.host,destination=destination)
        } else if (choice == CrossingChoice.Return) {
            require(x.canReturn)
            if (frame.canReturn(x.guest,x.host)) next = next.perform(Move.Return,x.guest,x.host)
            else {
                val pair = CrossingId(x.guest,x.host,false)
                require(choices[pair] == CrossingChoice.Return)
                next = next.perform(Move.Swap,x.host,x.guest)
                handled.add(pair)
            }
        } else {
            if (frame.native(x.guest) in frame[x.host].observers) next = next.perform(Move.Handover,x.host)
            require(next.studio.replay(next)[x.host].controller == frame.native(x.guest))
            next = next.perform(Move.Depart,x.host)
            if (choice == CrossingChoice.Follow) {
                require(x.canFollow)
                next = next.perform(Move.Settle,x.guest,BodyRef(updated,x.host.id))
            }
        }
    }
    return next
}
