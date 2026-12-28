package com.whitemoon319.ocvault.ui.time

import androidx.compose.runtime.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.unit.dp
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
    val state=rememberLazyListState(initialFirstVisibleItemIndex=(point-1).coerceAtLeast(0))
    LaunchedEffect(point,studio.end) {
        val shown=state.layoutInfo.visibleItemsInfo
        if (shown.none { it.index==point && it.offset >= 0 && it.offset+it.size<=state.layoutInfo.viewportEndOffset })
            state.scrollToItem((point-1).coerceAtLeast(0))
    }
    LazyRow(Modifier.fillMaxWidth().testTag("node-rail"),state=state,horizontalArrangement=Arrangement.spacedBy(8.dp)) {
        items(studio.end + 1,key={it}) { i ->
            val name=studio.nodes.getOrNull(i-1)?.label.orEmpty()
            Box(Modifier.widthIn(max=200.dp)) {
                Pick(listOf(tr(R.string.mt_node,i),name).filter { it.isNotBlank() }.joinToString(" · "),point==i,"node-$i") { change(i) }
            }
        }
    }
}

@Composable internal fun ClockPanel(c: DeskContext) {
    val b = c.book
    val s = b.studio
    val shared by c.vm.projectLines.point.collectAsStateWithLifecycle()
    val point = (shared ?: s.end).coerceIn(0,s.end)
    Small(tr(R.string.mt_clock_saved))
    Points(s, point) { c.vm.projectLines.viewPoint(it) }
    val node = s.nodes.getOrNull(point - 1)
    StudioCard {
        for (l in b.lines) {
            val tick = s.tick(l.id, point)
            val pin = node?.events?.find { it.line == l.id }
            val label = when {
                pin == null -> ""
                !pin.current(b, c.main) -> tr(R.string.mt_changed)
                else -> pin.event.caption(l.axis(c.main))
            }
            val time = if (tick == null) tr(R.string.mt_not_set) else tr(R.string.mt_hours, tick)
            if (l != b.lines.first()) HorizontalDivider(color=MaterialTheme.colorScheme.outlineVariant)
            if (l.local.archived) Small(tr(R.string.mt_archived_status))
            TextButton(listOf(l.label(), time, label).filter { it.isNotBlank() }.joinToString(" · "), {
                if (pin != null && pin.current(b, c.main)) c.vm.projectLines.locate(b, pin, c.leave) else c.select(l.id)
            })
        }
    }
    if (point != s.end) {
        TextButton(tr(R.string.mt_clock_now), { c.vm.projectLines.viewPoint(null) })
        return
    }
    var nodeName by rememberSaveable(s.end) { mutableStateOf("") }
    StudioHeading(tr(R.string.mt_clock_next) + " · " + tr(R.string.mt_node,s.end+1))
    Input(nodeName, tr(R.string.mt_checkpoint_name), "node-name") { if (it.length <= 80 && it.none(Char::isISOControl)) nodeName = it }
    Small(tr(R.string.mt_increments))
    val latest = b.latest(true)
    var includeOlder by rememberSaveable { mutableStateOf(false) }
    var includeArchived by remember(b.lines.map { it.id to it.local.archived }) { mutableStateOf(false) }
    if (latest.size < b.lines.size) Pick(tr(R.string.mt_old_clocks), includeOlder) { includeOlder = !includeOlder }
    if (b.lines.any { it.local.archived }) {
        Small(tr(R.string.mt_archive_skip))
        Pick(tr(R.string.mt_archive_clocks), includeArchived,"clock-archived") { includeArchived = !includeArchived }
    }
    val tracks = (if (includeOlder) b.lines else latest).filter { includeArchived || !it.local.archived }
    val hours = remember(s.end,b.lines) { mutableStateMapOf<String, String>().apply {
        for (l in b.lines) put(l.id, if (s.tick(l.id) == null) "" else "1")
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
    for (l in tracks) key(l.id) {
        StudioCard {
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
    }
    val deltas = tracks.associate { it.id to hours[it.id]?.toLongOrNull() }
    val anchors = if (!pin) emptyList() else pins.filterKeys { deltas[it] != null }.map { Focus(it.key, it.value) }
    val next = remember(b,c.main,deltas,anchors,nodeName) { runCatching {
        b.advance(deltas, anchors, nodeName).also { b.checkPins(c.main,it.studio.nodes.takeLast(1)) }
    }.getOrNull() }
    if (next == null) Small(tr(R.string.mt_wrong_order))
    Apply(R.string.mt_advance, "advance", !c.busy && next != null) { if (next != null) c.commit { next } }
    var adding by rememberSaveable { mutableStateOf(false) }
    TextButton(tr(R.string.mt_clock_another),{adding=!adding},Modifier.testTag("clock-new"))
    if (!adding) return
    Small(tr(R.string.mt_parallel_hint))
    var name by remember { mutableStateOf("") }
    Input(name, tr(R.string.trial_fork_name), "new-track") { name = it }
    Apply(R.string.mt_parallel, "parallel", !c.busy && b.accepts(name)) {
        c.commit(true) { b.parallel(c.main, name) }
    }
}

@Composable internal fun ResetPanel(c: DeskContext, preview: RoundPreview?, show: (RoundPreview) -> Unit) {
    val b=c.book
    val l=c.line
    val focus=c.event
    if (focus == null) {
        Small(tr(R.string.mt_no_event))
        l.round?.let { TextButton(tr(R.string.mt_old),{ c.select(it.parent) }) }
        return
    }
    var draft by remember(b,focus) { mutableStateOf(RoundDraft(c.events.first(),focus,true,emptyMap(),
        l.round?.let { it.looping && !it.exited } == true,l.round?.exitRule.orEmpty())) }
    var saved by remember(b) { mutableStateOf<RoundDraft?>(null) }
    var loadFailed by remember(b) { mutableStateOf(false) }
    val axis=remember(l,c.main) { l.axis(c.main) }
    val crossings=remember(b) { b.crossingsHere() }
    LaunchedEffect(b) {
        try { saved=c.vm.projectLines.roundDraft(b) }
        catch (e: CancellationException) { throw e }
        catch (_: Exception) { loadFailed=true }
    }
    if (preview != null) {
        RoundSummary(c,preview,crossings)
        return
    }
    l.round?.let { round ->
        StudioCard {
            Text(tr(R.string.mt_round,round.number)+" · "+round.trigger.title)
            for ((who,memory) in round.memories) Small((c.names[who] ?: who)+" · "+memory)
            for (field in round.kept) Small((c.names[field.person] ?: field.person)+" · "+field.label()+" · "+field.value)
            if (round.exitRule.isNotEmpty()) Small(round.exitRule)
            Actions {
                TextButton(tr(R.string.mt_old),{c.select(round.parent)})
                if (round.looping && !round.exited) Apply(R.string.mt_leave_loop,"exit-loop",!c.busy) { c.commit { b.exitLoop() } }
            }
        }
    }
    if (loadFailed) Small(tr(R.string.mt_slice_error))
    saved?.let { stored ->
        if (stored.start !in c.events || stored.trigger !in c.events) Small(tr(R.string.mt_changed))
        else if (stored != draft) TextButton(tr(R.string.mt_load_draft),{
            val available=l.carryOptions(c.main,stored.start,stored.trigger,stored.before)
            draft=stored.copy(decisions=emptyMap(),byCrossing=stored.choicesFor(crossings),
                memories=stored.memories.filterKeys { it in c.names },kept=stored.kept.intersect(available.toSet()).toList())
        },Modifier.testTag("round-load"),enabled=!c.busy)
    }
    val (start,trigger,before,memories,loop,rule)=draft
    val past=remember(axis,start,before,trigger) {
        axis.cutAt(start,before)?.let { MainlineRead.Ready(axis,null,emptyList(),emptySet()).frozenPast(it) }
            ?.takeIf { a -> a.events.none { it.id==trigger.id } && c.events.indexOf(start)<=c.events.indexOf(trigger) }
    }
    StudioHeading(tr(R.string.mt_round_events),1)
    StudioCard {
        Small(tr(R.string.mt_trigger))
        EventPicks(l,c.main,trigger,"trigger") { draft=draft.copy(trigger=it,kept=emptyList()) }
        Small(tr(R.string.mt_rewind))
        EventPicks(l,c.main,start,"start") { draft=draft.copy(start=it,kept=emptyList()) }
        Actions {
            Pick(tr(R.string.mt_before),before,"rewind-before") { draft=draft.copy(before=true,kept=emptyList()) }
            Pick(tr(R.string.mt_after),!before,"rewind-after") { draft=draft.copy(before=false,kept=emptyList()) }
        }
        Small(if (past==null) tr(R.string.mt_invalid) else tr(R.string.mt_review,past.events.size))
    }
    StudioHeading(tr(R.string.mt_remember),2)
    if (c.names.isEmpty()) Small(tr(R.string.mt_people))
    ChoiceList("keep",c.names.toList(),memories.keys,true) { id ->
        draft=draft.copy(memories=if (id in memories) memories-id else memories+(id to ""))
    }
    for ((id,value) in memories) key(id) {
        Input(value,c.names[id].orEmpty()+" · "+tr(R.string.mt_memory),"memory-$id") { text ->
            if (text.length<=2000) draft=draft.copy(memories=draft.memories+(id to text))
        }
    }
    if (memories.isEmpty()) Small(tr(R.string.mt_review_none))
    val choices=remember(l,c.main,start,trigger,before,c.names) { l.carryOptions(c.main,start,trigger,before).filter { it.person in c.names } }
    if (choices.isNotEmpty()) Small(tr(R.string.mt_carry_fields))
    for (field in choices) {
        val old=past?.chronological()?.asReversed()?.firstNotNullOfOrNull { it.overrides[field.person]?.get(field.key) }
        Pick("${c.names[field.person]} · ${field.label()} · ${old ?: tr(R.string.mt_default_field)} → ${field.value}",field in draft.kept) {
            draft=draft.copy(kept=if (field in draft.kept) draft.kept-field else draft.kept+field)
        }
    }
    if (crossings.isNotEmpty()) {
        StudioHeading(tr(R.string.mt_round_choices),3)
        CrossingEditor(c,crossings,draft.byCrossing) { id,choice -> draft=draft.copy(byCrossing=draft.byCrossing+(id to choice)) }
    }
    StudioHeading(tr(R.string.mt_loop),if (crossings.isEmpty()) 3 else 4)
    Pick(tr(R.string.mt_loop),loop,"loop") { draft=draft.copy(looping=!loop) }
    if (loop) {
        val unlimited=tr(R.string.mt_unlimited)
        Pick(unlimited,rule==unlimited,"repeat-until-exit") { draft=draft.copy(rule=if (rule==unlimited) "" else unlimited) }
        if (rule!=unlimited) Input(rule,tr(R.string.mt_rule),"exit-rule") { if (it.length<=300) draft=draft.copy(rule=it) }
    }
    Actions {
        TextButton(tr(if (saved==draft) R.string.mt_draft_kept else R.string.mt_keep_draft),{
            val saving=draft
            c.vm.projectLines.run(b,{saved=saving;loadFailed=false}) { it.keepRound(b,saving) }
        },Modifier.testTag("round-save"),enabled=!c.busy && saved!=draft)
        if (saved!=null) TextButton(tr(R.string.mt_clear_draft),{
            c.vm.projectLines.run(b,{saved=null}) { it.keepRound(b,null) }
        },enabled=!c.busy)
    }
    key(draft,c.main) {
        var reviewing by remember { mutableStateOf(false) }
        var problem by remember { mutableIntStateOf(0) }
        if (problem!=0) Text(tr(problem),color=MaterialTheme.colorScheme.error)
        val valid = past!=null && memories.values.none { it.isBlank() } && c.names.keys.containsAll(memories.keys) &&
            (!loop || rule.isNotBlank()) && draft.byCrossing.size==crossings.size
        Apply(R.string.mt_reset_check,"preview-round",!c.busy && valid && !reviewing) { reviewing=true }
        if (reviewing) {
            LinearProgressIndicator(Modifier.fillMaxWidth())
            LaunchedEffect(Unit) {
                try {
                    val fresh=c.vm.projectLines.facts(b,c.main)
                    val request=draft.copy(memories=memories.mapValues { it.value.trim() },rule=if (loop) rule else "")
                    show(withContext(Dispatchers.Default) { b.previewRound(c.main,fresh,request) })
                } catch (cancel: CancellationException) { throw cancel }
                catch (e: Exception) {
                    problem=when {
                        e is TrialConflict -> R.string.lines_changed
                        crossings.isNotEmpty() -> R.string.mt_round_conflict
                        else -> R.string.mt_reset_unavailable
                    }
                    reviewing=false
                }
            }
        }
    }
}

@Composable internal fun CrossingEditor(c: DeskContext, rows: List<RunCrossing>, decisions: Map<CrossingId,CrossingChoice>,
    change: (CrossingId,CrossingChoice) -> Unit) {
    Small(tr(R.string.mt_round_count,decisions.size,rows.size))
    for ((host,visitors) in rows.groupBy { it.host }) key(host) {
        StudioCard {
            Text(tr(R.string.mt_host)+" · "+c.bodyName(host),style=MaterialTheme.typography.titleMedium)
            if (visitors.size>1) Small(tr(R.string.mt_round_together))
            val wounds=visitors.first().injury
            if (wounds.isNotEmpty()) Small(tr(R.string.mt_wounds)+" · "+wounds.joinToString())
            for (x in visitors) key(x.key) {
                HorizontalDivider(color=MaterialTheme.colorScheme.outlineVariant)
                val who=c.bodyName(x.guest)
                Text(who+" · "+tr(when { x.travelled -> R.string.mt_travel; x.observer -> R.string.mt_watch; else -> R.string.mt_controls }))
                if (!x.canReturn) Small(tr(R.string.mt_no_return))
                Actions {
                    for (choice in CrossingChoice.entries) {
                        if (choice==CrossingChoice.Return && !x.canReturn || choice==CrossingChoice.Follow && !x.canFollow ||
                            choice==CrossingChoice.Depart && x.travelled) continue
                        Pick(choice.label(),decisions[x.key]==choice,"cross-${c.book.byHistory(host.history).id}-${host.id}-${c.book.byHistory(x.guest.history).id}-${x.guest.id}-$choice") {
                            change(x.key,choice)
                        }
                    }
                }
            }
        }
    }
}

@Composable private fun RoundSummary(c: DeskContext, shown: RoundPreview, rows: List<RunCrossing>) {
    val l=c.line
    val axis=l.axis(c.main)
    val draft=shown.draft
    val number=c.book.lines.count { it.history.trackId==l.history.trackId }+1
    StudioCard(accent=true) {
        Text(l.name.ifBlank { tr(R.string.trial_main) }+" · "+tr(R.string.mt_round,number),style=MaterialTheme.typography.titleLarge)
        Text(tr(R.string.mt_round_review_before)+" · "+draft.trigger.caption(axis))
        Text(tr(R.string.mt_round_review_after)+" · "+draft.start.caption(axis)+" · "+tr(if (draft.before) R.string.mt_before else R.string.mt_after))
        Text(tr(R.string.mt_review,shown.retained))
    }
    StudioHeading(tr(R.string.mt_round_holds))
    if (draft.memories.isEmpty()) Small(tr(R.string.mt_review_none))
    for ((id,text) in draft.memories) Text(shown.participants.getValue(id)+" · "+text)
    for (field in draft.kept) Text(shown.participants.getValue(field.person)+" · "+field.label()+" · "+field.value)
    if (rows.isNotEmpty()) {
        StudioHeading(tr(R.string.mt_round_choices))
        for (x in rows) StudioCard {
            Text(c.bodyName(x.guest)+" · "+draft.byCrossing.getValue(x.key).label())
            Small(tr(R.string.mt_host)+" · "+c.bodyName(x.host))
            if (x.injury.isNotEmpty()) Small(tr(R.string.mt_wounds)+" · "+x.injury.joinToString())
        }
    }
    if (draft.looping) Small(tr(R.string.mt_loop)+" · "+draft.rule)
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
