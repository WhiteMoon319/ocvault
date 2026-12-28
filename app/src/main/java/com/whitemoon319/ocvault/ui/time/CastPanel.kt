package com.whitemoon319.ocvault.ui.time

import androidx.compose.runtime.*
import androidx.compose.material3.MaterialTheme
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.whitemoon319.ocvault.R
import com.whitemoon319.ocvault.data.model.TimelineMath
import com.whitemoon319.ocvault.data.model.chronological
import com.whitemoon319.ocvault.data.time.*
import com.whitemoon319.ocvault.ui.design.*
import com.whitemoon319.ocvault.ui.text.tr

@Composable internal fun Lines(b: ProjectLines, id: String?, tag: String, omit: String? = null, change: (String) -> Unit) {
    ChoiceList(tag,b.lines.filter { it.id != omit && (!it.local.archived || it.id == id) }.map { it.id to it.label() },setOfNotNull(id),change=change)
}
@Composable internal fun Names(c: DeskContext, selected: Set<String>, tag: String, change: (String) -> Unit) {
    if (c.names.isEmpty()) Small(tr(R.string.mt_people))
    ChoiceList(tag,c.names.toList(),selected,true,change)
}
internal fun Set<String>.flip(id: String) = if (id in this) this - id else this + id

internal val moves = mapOf(
    Move.Travel to R.string.mt_travel, Move.Borrow to R.string.mt_borrow, Move.Share to R.string.mt_share,
    Move.Handover to R.string.mt_handover, Move.Swap to R.string.mt_swap, Move.Return to R.string.mt_return,
    Move.Wound to R.string.mt_wound, Move.Death to R.string.mt_death, Move.Act to R.string.mt_act,
    Move.Depart to R.string.mt_depart, Move.Settle to R.string.mt_settle,
    Move.Revive to R.string.mt_revive, Move.Reclaim to R.string.mt_return_body,
)

@Composable internal fun CastPanel(c: DeskContext) {
    val b = c.book
    val s = b.studio
    val names = b.lines.associate { it.history to it.label() }
    val peopleByLine = b.lines.associate { it.history to it.castBase(c.live).associate { person -> person.id to person.name } }
    fun label(body: BodyRef) = names[body.history].orEmpty() + " · " + (peopleByLine[body.history]?.get(body.id) ?: body.id)
    fun people(minds: Set<MindRef>) = minds.joinToString(" / ") { label(it.origin) }
    val shared by c.vm.projectLines.point.collectAsStateWithLifecycle()
    val point = (shared ?: s.end).coerceIn(0,s.end)
    Points(s, point) { c.vm.projectLines.viewPoint(it) }
    val frame = remember(b, point) { s.replay(b, point) }
    var source by remember { mutableStateOf(b.selected) }
    val sourceNames = remember(b,c.main,c.live,source,point) { b.roster(c.main,c.live,source,point) }
    var who by remember(sourceNames,source) { mutableStateOf(sourceNames.keys.firstOrNull().orEmpty()) }
    Section(tr(R.string.mt_source))
    Lines(b, source, "source") { source = it }
    if (who !in sourceNames) return Small(tr(R.string.mt_missing_body))
    Names(c.copyNames(sourceNames), setOf(who), "body") { who = it }
    val a = BodyRef(b.line(source).history, who)
    val state = frame[a]
    StudioCard {
        Text(tr(R.string.mt_body) + " · " + sourceNames.getValue(who),style=MaterialTheme.typography.titleMedium)
        Small(tr(R.string.mt_location) + " · " + names[frame.location(a)])
        Text(tr(R.string.mt_controls) + " · " + when {
            !state.alive -> tr(R.string.mt_death)
            state.controller == frame.native(a) -> sourceNames.getValue(a.id)
            state.controller == null -> tr(R.string.mt_vacant)
            else -> label(state.controller.origin)
        })
        if (frame.present(a).isNotEmpty()) Small(tr(R.string.mt_watch) + " · " + people(frame.present(a)))
        if (frame.resting(a).isNotEmpty()) Small(tr(R.string.mt_sleep) + " · " + people(frame.resting(a)))
        if (frame.free(frame.native(a))) Small(tr(R.string.mt_detached))
        if (state.wounds.isNotEmpty()) Text(tr(R.string.mt_wounds) + " · " + state.wounds.joinToString())
        if (b.staleActs(c.main).none { it.node <= point }) for (claim in frame.holdings(a)) HoldingRow(claim)
        val elapsed = remember(b,a,point) { b.elapsed(a,point) }
        Small(tr(R.string.mt_elapsed))
        Small(tr(R.string.mt_body_events) + " · " + (elapsed.body?.let { tr(R.string.mt_hours,it) } ?: "?") +
            " / " + tr(R.string.mt_cast_events) + " · " + (elapsed.mind?.let { tr(R.string.mt_hours,it) } ?: "?"))
    }
    var personal by remember { mutableStateOf(false) }
    Actions {
        Pick(tr(R.string.mt_body_events), !personal) { personal=false }
        Pick(tr(R.string.mt_cast_events), personal) { personal=true }
    }
    val history = frame.record.filter { deed -> if (personal) deed.controller == frame.native(a) || frame.native(a) in deed.heard ||
        deed.action.body == a && deed.action.move in setOf(Move.Swap,Move.Return,Move.Settle)
        else deed.action.body == a || deed.action.other == a || deed.action.guestId == a.id }
    if (history.isNotEmpty()) Section(tr(R.string.mt_changes))
    var shown by remember(b,a,point,personal) { mutableIntStateOf(1) }
    for ((op, controller, heard) in history.asReversed().take(shown)) {
        Small(listOfNotNull(tr(R.string.mt_node, op.node), tr(moves.getValue(op.move)), label(op.body),
            op.other?.let(::label), op.destination?.let { names[it] }, op.note.takeIf { it.isNotBlank() }).joinToString(" · "))
        if (heard.isNotEmpty() && controller != null) Small(tr(R.string.mt_controls) + " · " + label(controller.origin) +
            " / " + tr(R.string.mt_heard) + " · " + people(heard))
        op.arrival?.let { v ->
            Text(v.publicName + " · " + tr(R.string.mt_age) + " · " + (v.age?.toString() ?: "?"))
            Small(listOf(v.socialRole,v.relation,v.ability).filter(String::isNotBlank).joinToString(" · "))
        }
        for (ref in listOfNotNull(op.at,op.arrival?.point)) {
            if (ref.current(b,c.main)) TextButton(b.line(ref.line).label() + " · " + ref.event.title,
                { c.vm.projectLines.locate(b,ref,c.leave) }) else Small(tr(R.string.mt_changed))
        }
    }
    if (shown<history.size) TextButton(tr(R.string.mt_more_history,history.size-shown),{shown+=10})
    if (point != s.end) {
        TextButton(tr(R.string.mt_clock_now),{c.vm.projectLines.viewPoint(null)})
        return
    }
    val stale = b.staleActs(c.main)
    if (stale.isNotEmpty()) {
        Small(tr(R.string.mt_old_link))
        for (old in stale) {
            val from = listOfNotNull(old.at,old.arrival?.point).first { !it.current(b,c.main) }
            val event = b.line(from.line).axis(c.main).events.singleOrNull { it.id == from.event.id }
            Small(from.event.title + " → " + (event?.title ?: tr(R.string.mt_missing)))
            if (event != null) Apply(R.string.mt_relink, "relink-${old.id}", !c.busy) {
                c.commit { b.copy(studio = s.copy(acts = s.acts.map { when {
                    it != old -> it
                    from == old.at -> it.copy(at = from.copy(event=event))
                    else -> it.copy(arrival = it.arrival?.copy(point = from.copy(event=event)))
                } })) }
            }
        }
        return
    }
    if (s.end == 0) return Small(tr(R.string.mt_clock_first))
    Section(tr(R.string.mt_moves))
    val groups=listOf(
        R.string.mt_move_places to listOf(Move.Travel,Move.Depart,Move.Settle,Move.Reclaim),
        R.string.mt_move_control to listOf(Move.Borrow,Move.Share,Move.Handover,Move.Swap,Move.Return),
        R.string.mt_move_health to listOf(Move.Wound,Move.Death,Move.Revive,Move.Act))
    var group by remember(a) { mutableIntStateOf(0) }
    var selectedMove by remember(a,group) { mutableStateOf<Move?>(null) }
    Actions {
        for ((i,row) in groups.withIndex()) Pick(tr(row.first),group==i,"move-group-$i") { group=i }
    }
    StudioCard {
        Actions { for (item in groups[group].second) Pick(tr(moves.getValue(item)),selectedMove==item,"move-$item") {
            selectedMove=item.takeUnless { it==selectedMove }
        } }
    }
    val move=selectedMove ?: return
    Small(tr(R.string.mt_bind_hint))
    if (move == Move.Revive || !state.alive) Small(tr(R.string.mt_vacant_after))
    val pair = move in setOf(Move.Borrow, Move.Share, Move.Return, Move.Swap, Move.Settle)
    var target by remember { mutableStateOf(b.lines.firstOrNull { it.id != source && !it.local.archived }?.id ?: source) }
    val targetNames = remember(b,c.main,c.live,target,point) { b.roster(c.main,c.live,target,point) }
    var other by remember(targetNames,target,who) { mutableStateOf(targetNames.keys.firstOrNull { it != who } ?: targetNames.keys.firstOrNull().orEmpty()) }
    if (pair || move == Move.Travel) {
        Section(tr(R.string.mt_target))
        Lines(b, target, "target") { target = it }
    }
    if (pair) {
        Section(tr(R.string.mt_host))
        if (other !in targetNames) return Small(tr(R.string.mt_missing_body))
        Names(c.copyNames(targetNames), setOf(other), "host") { other = it }
    }
    var note by remember(move, s.acts.size) { mutableStateOf("") }
    var hear by remember(move) { mutableStateOf(false) }
    val needsText = move == Move.Act || move == Move.Wound
    if (needsText) Input(note, tr(R.string.mt_note), "act-note") { if (it.length <= 2000) note = it }
    if (move == Move.Act && frame.present(a).isNotEmpty()) Pick(tr(R.string.mt_witness), hear) { hear = !hear }
    val host = if (pair) BodyRef(b.line(target).history, other) else null
    val dest = if (move == Move.Travel) b.line(target).history else null
    var attach by remember(a, move) { mutableStateOf(false) }
    val anchor = c.event?.takeIf { frame.location(a) == c.line.history }
    if (anchor != null) Pick(tr(R.string.mt_attach_event) + " · " + anchor.caption(c.line.axis(c.main)), attach) { attach = !attach }
    var at = if (anchor != null && attach) Focus(b.selected, anchor) else null
    var visit: Arrival? = null
    if (move == Move.Travel) {
        val origin = b.byHistory(frame.location(a))
        val to = b.line(target)
        var start by remember(a,origin) { mutableStateOf(anchor ?: origin.axis(c.main).chronological().lastOrNull()) }
        var finish by remember(a,to) { mutableStateOf(to.axis(c.main).chronological().firstOrNull()) }
        Small(tr(R.string.mt_visitor_tip))
        Section(tr(R.string.mt_launch)); EventPicks(origin,c.main,start,"launch") { start = it }
        Section(tr(R.string.mt_land)); EventPicks(to,c.main,finish,"land") { finish = it }
        if (start == null || finish == null) return Small(tr(R.string.mt_no_event))
        at = Focus(origin.id,requireNotNull(start))
        val person = b.line(source).castBase(c.live).find { it.id == who }
        val age = person?.let { TimelineMath.ageAt(origin.axis(c.main).eras,it.birth,it.death,requireNotNull(start).stamp) }
        var alias by remember(a) { mutableStateOf(sourceNames[who].orEmpty()) }
        var role by remember(a) { mutableStateOf("") }
        var relation by remember(a) { mutableStateOf("") }
        var ability by remember(a) { mutableStateOf("") }
        var owner by remember(a) { mutableStateOf(Belongs.Body) }
        var abilityOwner by remember(a) { mutableStateOf(Belongs.Body) }
        Input(alias,tr(R.string.mt_guest),"guest") { if (it.length<=100) alias=it }
        Input(role,tr(R.string.mt_guest_role),"guest-role") { if (it.length<=500) role=it }
        Input(relation,tr(R.string.mt_owned_relation),"guest-relation") { if (it.length<=500) relation=it }
        if (relation.isNotBlank()) OwnershipPicker(owner,"relation") { owner=it }
        Input(ability,tr(R.string.mt_owned_ability),"guest-ability") { if (it.length<=500) ability=it }
        if (ability.isNotBlank()) OwnershipPicker(abilityOwner,"ability") { abilityOwner=it }
        visit = Arrival(Focus(to.id,requireNotNull(finish)),alias.trim(),age,role,relation,ability,owner,abilityOwner.takeIf { ability.isNotBlank() })
    }
    val allowed = remember(b, a, host, dest, move, at, visit) {
        runCatching { s.replay(b).apply(TimeAct("check", point, move, a, host, dest, "·", at = at,arrival=visit)) }.isSuccess
    }
    if (!allowed) Small(tr(when {
        move != Move.Return -> R.string.mt_blocked
        !state.alive -> R.string.mt_origin_dead
        state.controller != null || state.observers.isNotEmpty() -> R.string.mt_origin_busy
        host != null && !frame[host].alive -> R.string.mt_host_dead
        else -> R.string.mt_no_return
    }))
    var reviewed by remember(b,a,host,move,dest,note,hear,at,visit) { mutableStateOf(false) }
    if (!reviewed) {
        Apply(R.string.mt_review_move,"review-move", !c.busy && allowed && visit?.publicName?.isBlank()!=true && (!needsText || note.isNotBlank())) { reviewed = true }
        return
    }
    val after = remember(b,a,host,move,dest,note,hear,at,visit) { s.replay(b).apply {
        apply(TimeAct("preview",point,move,a,host,dest,note,hear,at,visit))
    } }
    for (body in listOfNotNull(a,host)) {
        val prior = frame[body].controller?.origin?.let(::label) ?: tr(R.string.mt_vacant)
        val next = after[body].controller?.origin?.let(::label) ?: tr(R.string.mt_vacant)
        Text(label(body)); Small(tr(R.string.mt_controls) + " · " + prior + " → " + next)
    }
    TextButton(tr(R.string.mt_hold_edit), { reviewed = false })
    Apply(R.string.mt_record, "perform", !c.busy && allowed && visit?.publicName?.isBlank()!=true && (!needsText || note.isNotBlank())) {
        c.commit { b.perform(move, a, host, dest, note, hear, at,visit) }
    }
}

internal fun DeskContext.copyNames(values: Map<String,String>) = DeskContext(vm, book, main, live, values, articles, relations, focus, busy, leave)

@Composable private fun Belongs.caption() = tr(when (this) {
    Belongs.Body -> R.string.mt_body_owner
    Belongs.Mind -> R.string.mt_mind_owner
    Belongs.Identity -> R.string.mt_social_owner
    Belongs.Together -> R.string.mt_together_owner
})
@Composable private fun OwnershipPicker(selected: Belongs, tag: String, change: (Belongs) -> Unit) {
    Actions { for (value in Belongs.entries) Pick(value.caption(),selected == value,"$tag-$value") { change(value) } }
}
@Composable internal fun Holding.description() = listOf(tr(if (ability) R.string.mt_owned_ability else R.string.mt_owned_relation),
    owner.caption(),value).joinToString(" · ")
@Composable internal fun HoldingRow(claim: Holding) { Small(claim.description()) }
