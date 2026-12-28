package com.whitemoon319.ocvault.ui.time

import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.*
import com.whitemoon319.ocvault.R
import com.whitemoon319.ocvault.data.model.*
import com.whitemoon319.ocvault.data.time.*
import com.whitemoon319.ocvault.ui.design.*
import com.whitemoon319.ocvault.ui.text.tr

@Composable internal fun Points(studio: Studio, point: Int, change: (Int) -> Unit) {
    Actions {
        for (i in 0..studio.end) {
            val name = studio.nodes.getOrNull(i - 1)?.label.orEmpty()
            Pick(listOf(tr(R.string.mt_node, i), name).filter { it.isNotBlank() }.joinToString(" · "), point == i, "node-$i") { change(i) }
        }
    }
}

@Composable internal fun ClockPanel(c: DeskContext) {
    val b = c.book
    val s = b.studio
    val shared by c.vm.projectLines.point.collectAsStateWithLifecycle()
    val point = (shared ?: s.end).coerceIn(0,s.end)
    Points(s, point) { c.vm.projectLines.viewPoint(it) }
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
    if (point != s.end) {
        TextButton(tr(R.string.mt_node, s.end), { c.vm.projectLines.viewPoint(null) })
        return
    }
    var nodeName by rememberSaveable(s.end) { mutableStateOf("") }
    Section(tr(R.string.mt_node, s.end + 1))
    Input(nodeName, tr(R.string.mt_checkpoint_name), "node-name") { if (it.length <= 80 && it.none(Char::isISOControl)) nodeName = it }
    Small(tr(R.string.mt_increments))
    val latest = b.latest()
    var includeOlder by remember { mutableStateOf(false) }
    if (latest.size < b.lines.size) Pick(tr(R.string.mt_old_clocks), includeOlder) { includeOlder = !includeOlder }
    val tracks = if (includeOlder) b.lines else latest
    val hours = remember(s.end, tracks) { mutableStateMapOf<String, String>().apply {
        for (l in tracks) put(l.id, if (s.tick(l.id) == null) "" else "1")
    } }
    val pins = remember(s.end) { mutableStateMapOf<String, TimelineEvent>() }
    val templates = s.nodes.withIndex().filter { it.value.label.isNotBlank() }.asReversed().distinctBy { it.value.label }
    if (templates.isNotEmpty()) {
        Small(tr(R.string.mt_groups))
        Actions { for ((i,preset) in templates) Pick(preset.label,false,"preset-$i") {
            pins.clear()
            for (line in tracks) {
                val prior = s.nodes.take(i).asReversed().firstNotNullOfOrNull { it.ticks[line.id] } ?: 0L
                hours[line.id] = preset.ticks[line.id]?.let { (it-prior).toString() }.orEmpty()
            }
        } }
    }
    var pin by remember { mutableStateOf(false) }
    Pick(tr(R.string.mt_pin), pin) { pin = !pin }
    for (l in tracks) {
        Input(hours[l.id].orEmpty(), l.label(), "delta-${l.id}") {
            if (it.length <= 10 && it.all(Char::isDigit)) hours[l.id] = it
        }
        val from = s.nodes.asReversed().firstNotNullOfOrNull { it.ticks[l.id] } ?: 0L
        val after = hours[l.id]?.toLongOrNull()?.let { tr(R.string.mt_hours, from + it) } ?: tr(R.string.mt_not_set)
        Small(tr(R.string.mt_hours, from) + " → " + after)
        Actions {
            Pick(tr(R.string.mt_pause), hours[l.id] == "0") { hours[l.id] = "0" }
            Pick(tr(R.string.mt_unpin), hours[l.id].isNullOrEmpty()) { hours[l.id] = ""; pins.remove(l.id) }
        }
        if (pin && !hours[l.id].isNullOrEmpty()) EventPicks(l, c.main, pins[l.id], "pin-${l.id}") {
            if (pins[l.id] == it) pins.remove(l.id) else pins[l.id] = it
        }
    }
    val deltas = hours.mapValues { it.value.toLongOrNull() }
    val anchors = if (!pin) emptyList() else pins.filterKeys { deltas[it] != null }.map { Focus(it.key, it.value) }
    val next = remember(b,c.main,deltas,anchors,nodeName) { runCatching {
        b.advance(deltas, anchors, nodeName).also { b.checkPins(c.main,it.studio.nodes.takeLast(1)) }
    }.getOrNull() }
    if (next == null) Small(tr(R.string.mt_wrong_order))
    Apply(R.string.mt_advance, "advance", !c.busy && next != null) { if (next != null) c.commit { next } }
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
        for (field in round.kept) Small((c.names[field.person] ?: field.person) + " · " + field.label() + " · " + field.value)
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
    if (loop) {
        val unlimited = tr(R.string.mt_unlimited)
        Pick(unlimited,rule==unlimited,"repeat-until-exit") { rule = if (rule==unlimited) "" else unlimited }
        if (rule != unlimited) Input(rule, tr(R.string.mt_rule), "exit-rule") { if (it.length <= 300) rule = it }
    }
    val axis = l.axis(c.main)
    val past = remember(axis, start, before, trigger) {
        axis.cutAt(start, before)?.let { MainlineRead.Ready(axis, null, emptyList(), emptySet()).frozenPast(it) }
            ?.takeIf { a -> a.events.none { it.id == trigger.id } && c.events.indexOf(start) <= c.events.indexOf(trigger) }
    }
    Small(if (past == null) tr(R.string.mt_invalid) else tr(R.string.mt_review, past.events.size))
    val selected = memory.mapValues { it.value.trim() }
    Small(tr(R.string.mt_kept, selected.size))
    val crossings = remember(b) { b.crossingsHere() }
    val decisions = remember(b, start, trigger, before) { mutableStateMapOf<BodyRef,CrossingChoice>() }
    if (crossings.isNotEmpty()) {
        Section(tr(R.string.mt_carry_check))
        for (x in crossings) {
            Text(c.bodyName(x.guest) + " → " + c.bodyName(x.host))
            if (x.injury.isNotEmpty()) Small(tr(R.string.mt_wounds) + " · " + x.injury.joinToString())
            if (!x.canReturn) Small(tr(R.string.mt_no_return))
            Actions {
                for (choice in CrossingChoice.entries) {
                    if (choice == CrossingChoice.Return && !x.canReturn || choice == CrossingChoice.Follow && !x.canFollow ||
                        choice == CrossingChoice.Depart && x.travelled) continue
                    Pick(choice.label(), decisions[x.host] == choice) { decisions[x.host] = choice }
                }
            }
        }
    }
    val choices = remember(l,c.main,start,trigger,before) { l.carryOptions(c.main,start,trigger,before).filter { it.person in c.names } }
    var kept by remember(choices) { mutableStateOf(emptyList<CarriedField>()) }
    if (choices.isNotEmpty()) Section(tr(R.string.mt_carry_fields))
    for (field in choices) {
        val old = past?.chronological()?.asReversed()?.firstNotNullOfOrNull { it.overrides[field.person]?.get(field.key) }
        Pick("${c.names[field.person]} · ${field.label()} · ${old ?: tr(R.string.mt_default_field)} → ${field.value}",field in kept) {
            kept = if (field in kept) kept - field else kept + field
        }
    }
    val draft = RoundDraft(start, trigger, before, selected, loop, if (loop) rule else "", decisions.toMap(),kept)
    var saved by remember(b) { mutableStateOf<RoundDraft?>(null) }
    var restore by remember(b) { mutableStateOf<RoundDraft?>(null) }
    var loadFailed by remember(b) { mutableStateOf(false) }
    LaunchedEffect(b) {
        try { saved = c.vm.projectLines.roundDraft(b) }
        catch (e: CancellationException) { throw e }
        catch (_: Exception) { loadFailed = true }
    }
    if (loadFailed) Small(tr(R.string.mt_slice_error))
    val stored = saved
    TextButton(tr(if (stored == draft) R.string.mt_draft_kept else R.string.mt_keep_draft), {
        c.vm.projectLines.run(b,{ saved=draft; loadFailed=false }) { it.keepRound(b,draft) }
    },Modifier.testTag("round-save"),enabled=!c.busy && stored != draft)
    if (stored != null) {
        if (stored.start !in c.events || stored.trigger !in c.events) Small(tr(R.string.mt_changed))
        else if (stored != draft) TextButton(tr(R.string.mt_load_draft), {
            start=stored.start; trigger=stored.trigger; before=stored.before; loop=stored.looping; rule=stored.rule
            memory.clear(); memory.putAll(stored.memories.filterKeys { it in c.names })
            restore=stored
        },Modifier.testTag("round-load"),enabled=!c.busy)
        TextButton(tr(R.string.mt_clear_draft), {
            c.vm.projectLines.run(b,{ saved=null }) { it.keepRound(b,null) }
        },enabled=!c.busy)
    }
    LaunchedEffect(restore,start,trigger,before) {
        val restored=restore ?: return@LaunchedEffect
        if (restored.start==start && restored.trigger==trigger && restored.before==before) {
            decisions.clear(); decisions.putAll(restored.decisions.filterKeys { id -> crossings.any { it.host==id } })
            kept = restored.kept.intersect(choices.toSet()).toList()
            restore=null
        }
    }
    key(b, c.main, draft) {
        var reviewing by remember { mutableStateOf(false) }
        var preview by remember { mutableStateOf<RoundPreview?>(null) }
        var problem by remember { mutableIntStateOf(0) }
        if (!reviewing) {
            if (problem != 0) Small(tr(problem))
            Apply(R.string.mt_reset_check, "preview-round", !c.busy && decisions.size == crossings.size && past != null && selected.values.none { it.isBlank() } &&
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
                val nextNumber = b.lines.count { it.history.trackId == l.history.trackId } + 1
                Text(tr(R.string.mt_round, nextNumber) + " · " + tr(if (before) R.string.mt_before else R.string.mt_after))
                Small(tr(R.string.mt_review_actions))
                for (field in shown.draft.kept) Text(shown.participants.getValue(field.person) + " · " + field.label() + " · " + field.value)
                if (selected.isEmpty()) Small(tr(R.string.mt_review_none))
                for (x in crossings) Text(c.bodyName(x.guest) + " · " + shown.draft.decisions.getValue(x.host).label())
                for ((id, text) in shown.draft.memories) Text(shown.participants.getValue(id) + " · " + text)
                Actions {
                    TextButton(tr(R.string.mt_hold_edit), { preview = null; reviewing = false })
                    TextButton(tr(R.string.mt_new_number, nextNumber), {
                        c.vm.projectLines.run(b, c.leave) { it.commitRound(shown) }
                    },enabled = !c.busy)
                }
            }
        }
    }
}

@Composable internal fun CrossingChoice.label() = tr(when (this) {
    CrossingChoice.Return -> R.string.mt_return
    CrossingChoice.Stay -> R.string.mt_held
    CrossingChoice.Depart -> R.string.mt_depart
    CrossingChoice.Follow -> R.string.mt_follow
})

@Composable internal fun DeskContext.bodyName(body: BodyRef): String {
    val line = book.byHistory(body.history)
    return line.label() + " · " + (line.castBase(live).find { it.id == body.id }?.name ?: body.id)
}

@Composable private fun CarriedField.label() = tr(when (key) {
    "role" -> R.string.mt_carry_role
    "name" -> R.string.mt_carry_name
    else -> R.string.mt_carry_title
})
