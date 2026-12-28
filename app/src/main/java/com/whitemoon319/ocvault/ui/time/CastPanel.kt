package com.whitemoon319.ocvault.ui.time

import androidx.compose.runtime.*
import com.whitemoon319.ocvault.R
import com.whitemoon319.ocvault.data.time.*
import com.whitemoon319.ocvault.ui.design.*
import com.whitemoon319.ocvault.ui.text.tr

@Composable internal fun Lines(b: ProjectLines, id: String?, tag: String, omit: String? = null, change: (String) -> Unit) {
    Actions {
        for (l in b.lines) if (l.id != omit) Pick(l.label(), l.id == id, "$tag-${l.id}") { change(l.id) }
    }
}
@Composable internal fun Names(c: DeskContext, selected: Set<String>, tag: String, change: (String) -> Unit) {
    if (c.names.isEmpty()) Small(tr(R.string.mt_people))
    Actions {
        for ((id, name) in c.names) Pick(name, id in selected, "$tag-$id") { change(id) }
    }
}
internal fun Set<String>.flip(id: String) = if (id in this) this - id else this + id

internal val moves = mapOf(
    Move.Travel to R.string.mt_travel, Move.Borrow to R.string.mt_borrow, Move.Share to R.string.mt_share,
    Move.Handover to R.string.mt_handover, Move.Swap to R.string.mt_swap, Move.Return to R.string.mt_return,
    Move.Wound to R.string.mt_wound, Move.Death to R.string.mt_death, Move.Act to R.string.mt_act,
    Move.Depart to R.string.mt_depart, Move.Settle to R.string.mt_settle,
)

@Composable internal fun CastPanel(c: DeskContext) {
    if (c.names.isEmpty()) return Small(tr(R.string.mt_people))
    val b = c.book
    val s = b.studio
    val names = b.lines.associate { it.history to it.label() }
    fun label(body: BodyRef) = names[body.history].orEmpty() + " · " + (c.names[body.id] ?: body.id)
    fun people(minds: Set<MindRef>) = minds.joinToString(" / ") { label(it.origin) }
    var point by remember(s.end) { mutableIntStateOf(s.end) }
    Small(tr(R.string.mt_bind_hint))
    Points(s, point) { point = it }
    val frame = remember(b, point) { s.replay(b, point) }
    var source by remember { mutableStateOf(b.selected) }
    var who by remember(c.names) { mutableStateOf(c.names.keys.first()) }
    Section(tr(R.string.mt_source))
    Lines(b, source, "source") { source = it }
    Names(c, setOf(who), "body") { who = it }
    val a = BodyRef(b.line(source).history, who)
    val state = frame[a]
    Section(tr(R.string.mt_body) + " · " + label(a))
    Small(tr(R.string.mt_location) + " · " + names[frame.location(a)])
    Text(tr(R.string.mt_controls) + " · " + when {
        !state.alive -> tr(R.string.mt_death)
        state.controller == null -> tr(R.string.mt_vacant)
        else -> label(state.controller.origin)
    })
    if (frame.present(a).isNotEmpty()) Small(tr(R.string.mt_watch) + " · " + people(frame.present(a)))
    if (frame.resting(a).isNotEmpty()) Small(tr(R.string.mt_sleep) + " · " + people(frame.resting(a)))
    if (frame.free(a.nativeMind)) Small(tr(R.string.mt_detached))
    if (state.wounds.isNotEmpty()) Text(tr(R.string.mt_wounds) + " · " + state.wounds.joinToString())
    val history = frame.record.filter { it.action.body == a || it.action.other == a || it.controller?.origin == a || a.nativeMind in it.heard }
    if (history.isNotEmpty()) Section(tr(R.string.mt_changes))
    for ((op, controller, heard) in history) {
        Small(listOfNotNull(tr(R.string.mt_node, op.node), tr(moves.getValue(op.move)), label(op.body),
            op.other?.let(::label), op.destination?.let { names[it] }, op.note.takeIf { it.isNotBlank() }).joinToString(" · "))
        if (heard.isNotEmpty() && controller != null) Small(tr(R.string.mt_controls) + " · " + label(controller.origin) +
            " / " + tr(R.string.mt_heard) + " · " + people(heard))
        if (op.at?.current(b, c.main) == false) Small(tr(R.string.mt_changed))
    }
    if (point != s.end) return
    if (s.end == 0) return Small(tr(R.string.mt_clock_first))
    Section(tr(R.string.mt_moves))
    var move by remember { mutableStateOf(Move.Travel) }
    Actions { for ((m, title) in moves) Pick(tr(title), move == m, "move-$m") { move = m } }
    val pair = move in setOf(Move.Borrow, Move.Share, Move.Return, Move.Swap, Move.Settle)
    var target by remember { mutableStateOf(b.lines.firstOrNull { it.id != source }?.id ?: source) }
    var other by remember(c.names) { mutableStateOf(c.names.keys.firstOrNull { it != who } ?: who) }
    if (pair || move == Move.Travel) {
        Section(tr(R.string.mt_target))
        Lines(b, target, "target") { target = it }
    }
    if (pair) {
        Section(tr(R.string.mt_host))
        Names(c, setOf(other), "host") { other = it }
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
    val at = if (anchor != null && attach) Focus(b.selected, anchor) else null
    val allowed = remember(b, a, host, dest, move, at) {
        runCatching { s.replay(b).apply(TimeAct("check", point, move, a, host, dest, "·", at = at)) }.isSuccess
    }
    if (!allowed) Small(tr(if (move == Move.Return && (!state.alive || state.controller != null)) R.string.mt_no_return else R.string.mt_blocked))
    Apply(R.string.mt_record, "perform", !c.busy && allowed && (!needsText || note.isNotBlank())) {
        c.commit { b.perform(move, a, host, dest, note, hear, at) }
    }
}
