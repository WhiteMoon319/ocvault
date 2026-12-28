package com.whitemoon319.ocvault.ui.time

import androidx.compose.runtime.*
import kotlinx.coroutines.*
import com.whitemoon319.ocvault.R
import com.whitemoon319.ocvault.data.model.*
import com.whitemoon319.ocvault.data.time.*
import com.whitemoon319.ocvault.ui.design.*
import com.whitemoon319.ocvault.ui.text.tr

@Composable internal fun Points(studio: Studio, point: Int, change: (Int) -> Unit) {
    Actions {
        for (i in 0..studio.end) Pick(tr(R.string.mt_node, i), point == i, "node-$i") { change(i) }
    }
}

@Composable internal fun ClockPanel(c: DeskContext) {
    val b = c.book
    val s = b.studio
    var point by remember(s.end) { mutableIntStateOf(s.end) }
    Points(s, point) { point = it }
    val node = s.nodes.getOrNull(point - 1)
    for (l in b.lines) {
        val tick = s.tick(l.id, point)
        val pin = node?.events?.find { it.line == l.id }
        val label = when {
            pin == null -> ""
            !pin.current(b, c.main) -> tr(R.string.mt_changed)
            else -> pin.event.caption(l.axis(c.main))
        }
        val time = if (tick == null) tr(R.string.mt_not_set) else tr(R.string.mt_hours, tick)
        TextButton(listOf(l.label(), time, label).filter { it.isNotBlank() }.joinToString(" · "), {
            if (pin != null && pin.current(b, c.main)) c.vm.projectLines.locate(b, pin, c.leave) else c.select(l.id)
        })
    }
    Section(tr(R.string.mt_node, s.end + 1))
    Small(tr(R.string.mt_increments))
    val latest = b.latest()
    var includeOlder by remember { mutableStateOf(false) }
    if (latest.size < b.lines.size) Pick(tr(R.string.mt_old_clocks), includeOlder) { includeOlder = !includeOlder }
    val tracks = if (includeOlder) b.lines else latest
    val hours = remember(s.end, tracks) { mutableStateMapOf<String, String>().apply {
        for (l in tracks) put(l.id, if (s.tick(l.id) == null) "" else "1")
    } }
    val pins = remember(s.end) { mutableStateMapOf<String, TimelineEvent>() }
    var pin by remember { mutableStateOf(false) }
    Pick(tr(R.string.mt_pin), pin) { pin = !pin }
    for (l in tracks) {
        Input(hours[l.id].orEmpty(), l.label(), "delta-${l.id}") {
            if (it.length <= 10 && it.all(Char::isDigit)) hours[l.id] = it
        }
        if (pin && !hours[l.id].isNullOrEmpty()) EventPicks(l, c.main, pins[l.id], "pin-${l.id}") {
            if (pins[l.id] == it) pins.remove(l.id) else pins[l.id] = it
        }
    }
    val deltas = hours.mapValues { it.value.toLongOrNull() }
    val anchors = pins.filterKeys { deltas[it] != null }.map { Focus(it.key, it.value) }
    Apply(R.string.mt_advance, "advance", !c.busy) { c.commit { b.advance(deltas, anchors) } }
    Section(tr(R.string.mt_parallel))
    Small(tr(R.string.mt_parallel_hint))
    var name by remember { mutableStateOf("") }
    Input(name, tr(R.string.trial_fork_name), "new-track") { name = it }
    Apply(R.string.mt_parallel, "parallel", !c.busy && b.accepts(name)) {
        c.commit(true) { b.parallel(c.main, name) }
    }
}

@Composable internal fun ResetPanel(c: DeskContext) {
    val b = c.book
    val l = c.line
    l.round?.let { round ->
        Section(tr(R.string.mt_round, round.number) + " · " + round.trigger.title)
        for ((who, memory) in round.memories) Text((c.names[who] ?: who) + " · " + memory)
        if (round.exitRule.isNotEmpty()) Small(round.exitRule)
        Actions {
            TextButton(tr(R.string.mt_old), { c.select(round.parent) })
            if (round.looping && !round.exited) Apply(R.string.mt_leave_loop, "exit-loop", !c.busy) {
                c.commit { b.exitLoop() }
            }
        }
    }
    val focus = c.event ?: return Small(tr(R.string.mt_no_event))
    var trigger by remember(focus) { mutableStateOf(focus) }
    var start by remember(focus) { mutableStateOf(c.events.first()) }
    var before by remember { mutableStateOf(true) }
    var loop by remember { mutableStateOf(l.round?.let { it.looping && !it.exited } == true) }
    var rule by remember { mutableStateOf(l.round?.exitRule.orEmpty()) }
    val memory = remember { mutableStateMapOf<String, String>() }
    Section(tr(R.string.mt_trigger))
    EventPicks(l, c.main, trigger, "trigger") { trigger = it }
    Section(tr(R.string.mt_rewind))
    EventPicks(l, c.main, start, "start") { start = it }
    Actions {
        Pick(tr(R.string.mt_before), before) { before = true }
        Pick(tr(R.string.mt_after), !before) { before = false }
    }
    Section(tr(R.string.mt_remember))
    if (c.names.isEmpty()) Small(tr(R.string.mt_people))
    Actions {
        for ((id, name) in c.names) Pick(name, id in memory, "keep-$id") {
            if (id in memory) memory.remove(id) else memory[id] = ""
        }
    }
    for ((id, value) in memory) Input(value, c.names[id].orEmpty() + " · " + tr(R.string.mt_memory), "memory-$id") {
        if (it.length <= 2000) memory[id] = it
    }
    Pick(tr(R.string.mt_loop), loop, "loop") { loop = !loop }
    if (loop) Input(rule, tr(R.string.mt_rule), "exit-rule") { if (it.length <= 300) rule = it }
    val axis = l.axis(c.main)
    val past = remember(axis, start, before, trigger) {
        axis.cutAt(start, before)?.let { MainlineRead.Ready(axis, null, emptyList(), emptySet()).frozenPast(it) }
            ?.takeIf { a -> a.events.none { it.id == trigger.id } && c.events.indexOf(start) <= c.events.indexOf(trigger) }
    }
    Small(if (past == null) tr(R.string.mt_invalid) else tr(R.string.mt_review, past.events.size))
    val selected = memory.mapValues { it.value.trim() }
    Small(tr(R.string.mt_kept, selected.size))
    val draft = RoundDraft(start, trigger, before, selected, loop, if (loop) rule else "")
    key(b, c.main, draft) {
        var reviewing by remember { mutableStateOf(false) }
        var preview by remember { mutableStateOf<RoundPreview?>(null) }
        var problem by remember { mutableIntStateOf(0) }
        if (!reviewing) {
            if (problem != 0) Small(tr(problem))
            Apply(R.string.mt_reset_check, "preview-round", !c.busy && past != null && selected.values.none { it.isBlank() } &&
                c.names.keys.containsAll(selected.keys) && (!loop || rule.isNotBlank())) { reviewing = true }
        } else {
            LaunchedEffect(Unit) {
                try {
                    val facts = c.vm.projectLines.facts(b, c.main)
                    preview = withContext(Dispatchers.Default) { b.previewRound(c.main, facts, draft) }
                } catch (cancel: CancellationException) { throw cancel }
                catch (e: Exception) {
                    problem = if (e is IllegalArgumentException) R.string.mt_reset_unavailable else R.string.lines_changed
                    reviewing = false
                }
            }
            val shown = preview
            if (shown == null) LinearProgressIndicator() else {
                Section(l.label() + " · " + trigger.caption(axis) + " → " + start.caption(axis))
                Small(tr(R.string.mt_reset_border, shown.crossing))
                for ((id, text) in shown.draft.memories) Text(shown.participants.getValue(id) + " · " + text)
                Actions {
                    TextButton(tr(R.string.label_cancel), { preview = null; reviewing = false })
                    Apply(R.string.mt_start, "start-round", !c.busy) {
                        c.vm.projectLines.run(b, c.leave) { it.commitRound(shown) }
                    }
                }
            }
        }
    }
}
