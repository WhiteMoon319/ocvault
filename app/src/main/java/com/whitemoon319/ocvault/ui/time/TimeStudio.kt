package com.whitemoon319.ocvault.ui.time

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.Alignment
import com.whitemoon319.ocvault.ui.folio.Mark
import com.whitemoon319.ocvault.ui.folio.Glyph
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.whitemoon319.ocvault.BuildConfig
import com.whitemoon319.ocvault.R
import com.whitemoon319.ocvault.data.model.*
import com.whitemoon319.ocvault.data.time.*
import com.whitemoon319.ocvault.ui.VaultViewModel
import com.whitemoon319.ocvault.ui.design.*
import com.whitemoon319.ocvault.ui.text.tr
import com.whitemoon319.ocvault.ui.timeline.stampText

internal enum class Desk(val title: Int) {
    Home(R.string.mt_home), Local(R.string.mt_local_tools), Moment(R.string.mt_at), Lanes(R.string.mt_lanes), Clock(R.string.mt_clock), Overview(R.string.mt_overview), Reset(R.string.mt_reset), Cast(R.string.mt_cast),
    Link(R.string.mt_link), Cause(R.string.mt_story_cause), Cut(R.string.mt_cut), Scene(R.string.mt_scene), Direct(R.string.mt_direct), Chat(R.string.mt_chat), File(R.string.mt_file)
}

internal class DeskContext(val vm: VaultViewModel, val book: ProjectLines, val main: Timeline,
    val live: List<Oc>, val names: Map<String, String>, val articles: List<Article>, val relations: List<Relation>,
    val focus: String?, val busy: Boolean, val leave: () -> Unit) {
    val line get() = book.active
    val studio get() = book.studio
    val events = line.axis(main).chronological()
    val event get() = if (focus == null) events.lastOrNull() else events.firstOrNull { it.id == focus }
    fun commit(close: Boolean = false, action: () -> ProjectLines) {
        vm.projectLines.run(book, { if (close) leave() }) { it.applyChange(book, main, action()) }
    }
    fun select(id: String) = vm.projectLines.run(book, leave) { it.select(book, id) }
}

@Composable internal fun Small(text: String) {
    Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}
@Composable internal fun Section(text: String) {
    Text(text, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
}
@Composable internal fun Pick(text: String, selected: Boolean, tag: String = "", onClick: () -> Unit) {
    OcFilterChip(selected, onClick, { Text(text) }, if (tag.isEmpty()) Modifier else Modifier.testTag(tag))
}
@Composable internal fun Apply(label: Int, tag: String, enabled: Boolean = true, click: () -> Unit) {
    Button(onClick = click, modifier = Modifier.testTag(tag), enabled = enabled) { Text(tr(label)) }
}
@Composable internal fun Input(text: String, label: String, tag: String, change: (String) -> Unit) {
    TextField(text, change, Modifier.fillMaxWidth().testTag(tag), label = label, maxLines = 4)
}
@Composable internal fun TimelineEvent.caption(axis: Timeline): String =
    title.ifBlank { stampText(axis.eras, stamp) }

/** Bound the lazy viewport when this selector lives in a scrollable dialog. */
@Composable internal fun ChoiceList(tag: String, labels: List<Pair<String,String>>, selected: Set<String>,
    multiple: Boolean = false, change: (String) -> Unit) {
    if (labels.size <= 12) {
        Actions { for ((id,name) in labels) Pick(name,id in selected,"$tag-$id") { change(id) } }
        return
    }
    var show by rememberSaveable(tag) { mutableStateOf(false) }
    var query by rememberSaveable(tag) { mutableStateOf("") }
    val chosen = labels.filter { it.first in selected }
    val text = chosen.take(3).joinToString(" · ") { it.second }.ifBlank { tr(R.string.mt_slice_find) }
    TextButton(text + "  (${chosen.size}/${labels.size})",{ show=!show },Modifier.testTag("$tag-picker"))
    if (!show) return
    Input(query,tr(R.string.mt_slice_find),"$tag-query") { query=it }
    val filtered = remember(labels,query) { labels.filter { it.second.contains(query.trim(),true) } }
    if (filtered.isEmpty()) Small(tr(R.string.mt_missing))
    LazyColumn(Modifier.fillMaxWidth().heightIn(max=276.dp).testTag("$tag-list")) {
        itemsIndexed(filtered,key={ _,row -> row.first }) { _,(id,name) ->
            Box(Modifier.fillMaxWidth().heightIn(min=48.dp),contentAlignment=Alignment.CenterStart) {
                Pick(name,id in selected,"$tag-$id") { change(id); if (!multiple) show=false }
            }
        }
    }
}

@Composable internal fun EventPicks(line: ProjectLine, main: Timeline, current: TimelineEvent?, tag: String,
    click: (TimelineEvent) -> Unit) {
    val axis = remember(line,main) { line.axis(main) }
    val options = remember(axis) { axis.chronological() }
    if (options.isEmpty()) return Small(tr(R.string.mt_no_event))
    if (current != null && current !in options) Small(tr(R.string.mt_changed))
    val labels = options.mapIndexed { i,event -> event.id to "${i+1} · ${event.caption(axis)}" }
    ChoiceList(tag,labels,setOfNotNull(current?.id)) { id -> click(options.single { it.id == id }) }
}

@Composable internal fun StudioEntry(vm: VaultViewModel, start: Desk, article: String? = null) {
    if (!BuildConfig.MULTI_TIMELINE) return
    val state by vm.projectLines.state.collectAsStateWithLifecycle()
    val main by vm.timeline.collectAsStateWithLifecycle()
    val book = state.book?.takeIf { it.projectId == main.projectId } ?: return
    if (article != null) {
        val chapters by vm.articles.collectAsStateWithLifecycle()
        if (chapters.none { it.id == article && it.projectId == book.projectId }) return
    }
    var open by rememberSaveable(book.projectId) { mutableStateOf(false) }
    TextButton(tr(start.title) + " · " + book.active.label(), { open = true }, Modifier.testTag("desk-entry-$start"))
    if (open) {
        LineNotices(vm.projectLines, state)
        StudioDialog(vm, book, main, start, article = article) { open = false }
    }
}

@Composable internal fun StudioDialog(vm: VaultViewModel, book: ProjectLines, main: Timeline,
    start: Desk = Desk.Home, focus: String? = null, article: String? = null, dismiss: () -> Unit) {
    val state by vm.projectLines.state.collectAsStateWithLifecycle()
    val ocs by vm.ocs.collectAsStateWithLifecycle()
    val articles by vm.articles.collectAsStateWithLifecycle()
    val edges by vm.relations.collectAsStateWithLifecycle()
    val names = book.active.castBase(ocs).associate { it.id to it.name.ifBlank { it.id.take(8) } }
    val context = DeskContext(vm, book, main, ocs, names, articles.filter { it.projectId == book.projectId },
        if (book.active == book.main) edges.filter { it.projectId == book.projectId } else book.active.base?.facts?.relations.orEmpty(),
        focus, state.busy || state.editingPaused, dismiss)
    var page by rememberSaveable { mutableStateOf(start) }
    val leave = { if (!state.busy) dismiss() }
    key(page, book.selected) {
        LineDialog(tr(page.title), leave) {
            if (page != Desk.Home) TextButton("‹  " + tr(R.string.mt_home), { page = Desk.Home }, Modifier.testTag("desk-home"))
            val scheme = MaterialTheme.colorScheme
            Text(book.active.label(), style = MaterialTheme.typography.titleMedium, color = scheme.primary)
            if (focus != null && context.event == null) Small(tr(R.string.mt_changed))
            if (state.editingPaused) Small(tr(R.string.mt_protected))
            if (state.problem != 0) Small(tr(state.problem))
            if (state.busy) androidx.compose.material3.LinearProgressIndicator(Modifier.fillMaxWidth())
            when (page) {
                Desk.Home -> {
                    context.event?.let { Small(it.caption(book.active.axis(main)) + " · " + stampText(book.active.axis(main).eras, it.stamp)) }
                    val related = book.studio.scenes.filter { it.at.line == book.selected && it.at.event.id == context.event?.id }
                    for (item in related) {
                        val chapter = context.articles.find { it.id == item.article }
                        Small(if (chapter == null || !item.at.current(book, main)) tr(R.string.mt_changed)
                            else chapter.title + " · " + item.title)
                    }
                    for ((heading, pages) in listOf(
                        R.string.mt_history to listOf(Desk.Moment, Desk.Lanes, Desk.Clock, Desk.Reset, Desk.Local),
                        R.string.mt_between to listOf(Desk.Overview, Desk.Cast, Desk.Link, Desk.Cause, Desk.Cut),
                        R.string.mt_writing to listOf(Desk.Scene, Desk.Direct, Desk.Chat, Desk.File))) {
                        Text(tr(heading), Modifier.padding(top = 6.dp), style = MaterialTheme.typography.labelLarge,
                            color = scheme.onSurfaceVariant)
                        Column(Modifier.fillMaxWidth().background(scheme.surfaceContainerLow, RoundedCornerShape(12.dp))) {
                            for (item in pages) {
                                Row(Modifier.fillMaxWidth().testTag("desk-$item").clickable { page = item }
                                    .heightIn(min = 48.dp).padding(horizontal = 12.dp, vertical = 7.dp),
                                    verticalAlignment = Alignment.CenterVertically) {
                                    Mark(when (item) {
                                        Desk.Clock -> Glyph.Time
                                        Desk.Reset -> Glyph.Branch
                                        Desk.Cast -> Glyph.Profile
                                        Desk.Overview, Desk.Link, Desk.Cause -> Glyph.Rel
                                        Desk.Cut -> Glyph.Map
                                        Desk.Scene -> Glyph.Write
                                        Desk.Chat, Desk.Direct -> Glyph.Ai
                                        else -> Glyph.Leaf
                                    }, 19.dp, scheme.primary)
                                    Text(tr(item.title), Modifier.weight(1f).padding(horizontal = 12.dp),
                                        color = scheme.onSurface, style = MaterialTheme.typography.bodyLarge)
                                    Mark(Glyph.Go, 15.dp, scheme.onSurfaceVariant)
                                }
                                if (item != pages.last()) HorizontalDivider(Modifier.padding(start = 42.dp), color = scheme.outlineVariant)
                            }
                        }
                    }
                    Small(tr(R.string.mt_scope))
                }
                Desk.Local -> LocalTools(context)
                Desk.Moment -> MomentPanel(vm, book, main, focus = focus)
                Desk.Lanes -> LanePanel(context)
                Desk.Clock -> ClockPanel(context)
                Desk.Overview -> OverviewPanel(context)
                Desk.Reset -> ResetPanel(context)
                Desk.Cast -> CastPanel(context)
                Desk.Link -> LinkPanel(context)
                Desk.Cause -> CausePanel(context)
                Desk.Cut -> CutPanel(context)
                Desk.Scene -> ScenePanel(context, article)
                Desk.Direct -> DirectPanel(context)
                Desk.Chat -> ChatPanel(context)
                Desk.File -> PacketPanel(vm, book, dismiss)
            }
        }
    }
}

@Composable internal fun LineExtras(book: ProjectLines, main: Timeline) {
    val active = book.active
    val round = active.round
    if (round != null) Small(tr(if (round.looping && !round.exited) R.string.mt_looping else R.string.mt_restarted) +
        " · " + tr(R.string.mt_kept, round.memories.size))
    if (active.clips.isNotEmpty()) Small(tr(R.string.mt_cut_note))
    for (item in book.studio.links.filter { it.to.line == active.id || !it.projection && it.from.line == active.id }) {
        val fresh = item.isCurrent(book, main)
        val note = if (item.from.line == active.id) item.left else item.right
        val label = tr(if (!fresh) R.string.mt_changed else if (item.projection) R.string.mt_image else R.string.mt_meet)
        Small(listOf(label, item.caption, note).filter(String::isNotBlank).joinToString(" · "))
    }
}
