package com.whitemoon319.ocvault.data.time

import com.whitemoon319.ocvault.data.model.*
import kotlinx.serialization.Serializable

/** A visit has its own occurrence identity. The public name does not copy the origin's facts. */
@Serializable internal data class Arrival(val point: Focus, val publicName: String, val age: Int?,
    val socialRole: String = "", val relation: String = "", val ability: String = "",
    val belongsTo: Belongs = Belongs.Body)
@Serializable internal enum class Belongs { Body, Mind, Identity, Together }
internal val TimeAct.guestId get() = "guest-$id"
internal fun TimeAct.bodyAtDestination(book: ProjectLines): BodyRef =
    if (arrival != null && destination == body.history && at?.line == arrival.point.line)
        BodyRef(body.history,guestId) else body

internal fun ProjectLines.visits(line: String, mainAxis: Timeline, visible: Collection<TimelineEvent>, node: Int = studio.end): List<TimeAct> {
    val history = this.line(line).history
    return studio.acts.filter { op -> op.node <= node && op.arrival != null && op.destination == history &&
        op.at?.current(this,mainAxis) == true && op.arrival.point.event in visible }
        .filter { op -> op.bodyAtDestination(this) != op.body || studio.acts.none { later ->
            later.move == Move.Travel && later.body == op.body && later.node <= node &&
                studio.acts.indexOf(later) > studio.acts.indexOf(op) && later.at?.let(::suspended) != true
        } }
}

internal fun ProjectLines.localNames(mainAxis: Timeline, target: ProjectLine, event: TimelineEvent, people: List<Oc>): Map<String,String> {
    val names = target.namesAt(mainAxis,event,people)
    if (studio.acts.none { it.arrival != null }) return names
    val axis = target.axis(mainAxis)
    val cut = axis.cutAt(event,false) ?: return emptyMap()
    val visible = axis.chronological().take(axis.inheritedCount(cut))
    return names + visits(target.id,mainAxis,visible).filter { it.bodyAtDestination(this) != it.body }
        .associate { it.guestId to requireNotNull(it.arrival).publicName }
}

/** Clock differences count only active intervals, never a calendar jump. Unknown mappings stay unknown. */
internal data class JourneyElapsed(val body: Long?, val mind: Long?)
internal fun ProjectLines.elapsed(body: BodyRef, through: Int): JourneyElapsed {
    val frame = CastFrame(this)
    val ids = lines.associate { it.history to it.id }
    var physical: Long? = 0L
    var conscious: Long? = 0L
    var index = 0
    val arrival = studio.acts.firstOrNull { it.guestId == body.id }
    for (n in 1..through) {
        fun elapsed(ref: BodyRef): Long? {
            val line = ids.getValue(frame.location(ref))
            val before = studio.tick(line,n-1) ?: return null
            return (studio.tick(line,n) ?: return null) - before
        }
        fun add(total: Long?, amount: Long?): Long? = if (total==null || amount==null || amount > Long.MAX_VALUE-total) null else total+amount
        if (arrival == null || n > arrival.node) {
            if (frame[body].alive) physical=add(physical,elapsed(body))
            val mind = if (arrival == null) body.nativeMind else MindRef(arrival.body,arrival.id)
            val host = (frame.bodies()+body).firstOrNull { ref -> frame[ref].controller==mind || mind in frame.present(ref) }
            if (host != null) conscious=add(conscious,elapsed(host))
        }
        while (index < studio.acts.size && studio.acts[index].node == n) {
            val act=studio.acts[index++]
            if (act.at?.let(::suspended)!=true && act.arrival?.point?.let(::suspended)!=true) frame.apply(act)
        }
    }
    return JourneyElapsed(physical,conscious)
}
