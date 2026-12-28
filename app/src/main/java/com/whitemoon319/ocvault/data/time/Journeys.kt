package com.whitemoon319.ocvault.data.time

import com.whitemoon319.ocvault.data.model.*
import kotlinx.serialization.Serializable

/** A visit has its own occurrence identity. The public name does not copy the origin's facts. */
@OptIn(kotlinx.serialization.ExperimentalSerializationApi::class)
@Serializable internal data class Arrival(val point: Focus, val publicName: String, val age: Int?,
    val socialRole: String = "", val relation: String = "", val ability: String = "",
    val belongsTo: Belongs = Belongs.Body,
    @kotlinx.serialization.EncodeDefault(kotlinx.serialization.EncodeDefault.Mode.NEVER)
    val abilityOwner: Belongs? = null)
@Serializable internal enum class Belongs { Body, Mind, Identity, Together }
internal val TimeAct.guestId get() = "guest-$id"
internal fun TimeAct.bodyAtDestination(book: ProjectLines): BodyRef =
    if (arrival != null && destination == body.history && at?.line == arrival.point.line)
        BodyRef(body.history,guestId) else body

/** Resolve public guest aliases to the physical traveller, keeping same-line copies distinct. */
internal fun ProjectLines.sceneBody(alias: BodyRef): BodyRef {
    if (!alias.id.startsWith("guest-")) return alias
    val trip = studio.acts.singleOrNull { it.arrival != null && it.guestId == alias.id && it.destination == alias.history }
    return trip?.bodyAtDestination(this) ?: alias
}

/** Only the next physical departure closes a visit. Later trips to other histories cannot
 * retroactively erase it. An unanchored legacy departure is bounded by its checkpoint. */
internal data class VisitWindow(val arrival: TimeAct, val beforeDeparture: Int?)

internal fun ProjectLines.visitWindows(line: String, mainAxis: Timeline, visible: Collection<TimelineEvent>, node: Int): List<VisitWindow> {
    val history = this.line(line).history
    val nextTrip = mutableMapOf<BodyRef,Int>()
    val result = mutableListOf<VisitWindow>()
    for (index in studio.acts.indices.reversed()) {
        val op=studio.acts[index]
        if (op.node > node || op.move != Move.Travel || op.at?.let(::suspended)==true || op.arrival?.point?.let(::suspended)==true) continue
        val vessel = op.bodyAtDestination(this)
        if (op.arrival != null && op.destination == history && op.at?.current(this,mainAxis)==true && op.arrival.point.event in visible) {
            val next=nextTrip[vessel]
            val exit=next?.let { studio.acts[it].at }
            if (next==null || exit?.line==line && exit.event !in visible && exit.current(this,mainAxis))
                result.add(VisitWindow(op,next))
        }
        if (vessel == op.body) nextTrip[vessel] = index
    }
    return result.asReversed()
}

internal fun ProjectLines.visits(line: String, mainAxis: Timeline, visible: Collection<TimelineEvent>, node: Int = studio.end) =
    visitWindows(line,mainAxis,visible,node).map { it.arrival }

internal fun ProjectLines.localNames(mainAxis: Timeline, target: ProjectLine, event: TimelineEvent, people: List<Oc>): Map<String,String> {
    val names = target.namesAt(mainAxis,event,people)
    if (studio.acts.none { it.arrival != null }) return names
    val axis = target.axis(mainAxis)
    val cut = axis.cutAt(event,false) ?: return emptyMap()
    val visible = axis.chronological().take(axis.inheritedCount(cut))
    return names + visits(target.id,mainAxis,visible)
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
            val mind = frame.native(body)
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

/** Author-side attributes only. They are never inferred to be a grant to a dialogue. */
internal data class Holding(val at: Focus, val value: String, val owner: Belongs, val ability: Boolean)

/** Each arrival captures an exact mind step. The first shared interval may end but cannot reopen. */
internal class Ownership(private val source: TimeAct, private val vessel: BodyRef, private val mind: MindRef) {
    private val arrival = requireNotNull(source.arrival)
    private var identityEnded = false
    private var together: Pair<BodyRef,Set<MindRef>>? = null
    private var separated = false

    fun observe(op: TimeAct, frame: CastFrame) {
        if (op != source && op.move == Move.Travel && op.body == vessel && frame.location(vessel) != source.destination)
            identityEnded = true
        if (separated) return
        val group = together
        fun members(body: BodyRef) = frame[body].observers + listOfNotNull(frame[body].controller)
        if (group != null) {
            if (members(group.first) != group.second) separated = true
        } else for (body in listOfNotNull(op.body,op.other,vessel)) {
            val people = members(body)
            if (mind in people && people.size > 1) {
                together = body to people
                break
            }
        }
    }

    fun forBody(body: BodyRef, frame: CastFrame): List<Holding> {
        fun matches(owner: Belongs) = when (owner) {
            Belongs.Body -> body == vessel
            Belongs.Mind -> frame[body].controller == mind
            Belongs.Identity -> !identityEnded && body == vessel && frame.location(body) == source.destination
            Belongs.Together -> !separated && together?.first == body
        }
        return buildList {
            if (arrival.relation.isNotBlank() && matches(arrival.belongsTo))
                add(Holding(arrival.point,arrival.relation,arrival.belongsTo,false))
            val owner = arrival.abilityOwner ?: arrival.belongsTo
            if (arrival.ability.isNotBlank() && matches(owner) && frame[body].alive && frame[body].controller != null)
                add(Holding(arrival.point,arrival.ability,owner,true))
        }
    }
}
