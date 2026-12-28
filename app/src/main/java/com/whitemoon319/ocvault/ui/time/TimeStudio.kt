package com.whitemoon319.ocvault.ui.time

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import com.whitemoon319.ocvault.ui.theme.OpaqueTheme
import com.whitemoon319.ocvault.ui.theme.Spacing
import androidx.compose.ui.Alignment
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
    Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
}
@Composable internal fun Section(text: String) {
    StudioHeading(text)
}
@Composable internal fun Pick(text: String, selected: Boolean, tag: String = "", onClick: () -> Unit) {
    val target = Modifier.heightIn(min=48.dp)
    OcFilterChip(selected, onClick, { Text(text) }, if (tag.isEmpty()) target else target.testTag(tag))
}
@Composable internal fun Apply(label: Int, tag: String, enabled: Boolean = true, click: () -> Unit) {
    Button(onClick = click, modifier = Modifier.heightIn(min=48.dp).testTag(tag), enabled = enabled) { Text(tr(label)) }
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
    val state = vm.projectLines.state.collectAsStateWithLifecycle().value
    val ocs by vm.ocs.collectAsStateWithLifecycle()
    val articles by vm.articles.collectAsStateWithLifecycle()
    val edges by vm.relations.collectAsStateWithLifecycle()
    val names = book.active.castBase(ocs).associate { it.id to it.name.ifBlank { it.id.take(8) } }
    val context = DeskContext(vm, book, main, ocs, names, articles.filter { it.projectId == book.projectId },
        if (book.active == book.main) edges.filter { it.projectId == book.projectId } else book.active.base?.facts?.relations.orEmpty(),
        focus, state.busy || state.editingPaused, dismiss)
    val selectedPage = rememberSaveable { mutableStateOf(start) }
    // MIUI X composes the overlay separately. Capture one immutable page for the title,
    // body and action slots so a new page cannot run with the previous page’s selection.
    val page = selectedPage.value
    val leave = { if (!state.busy) dismiss() }
    val shared by vm.projectLines.point.collectAsStateWithLifecycle()
    val point=(shared ?: book.studio.end).coerceIn(0,book.studio.end)
    val homeScroll=rememberScrollState()
    key(book.projectId,book.selected) {
        var review by remember(page,book,main) { mutableStateOf<RoundPreview?>(null) }
        val cut = if (page == Desk.Cut) rememberCut(context) else null
        val back = { if (!state.busy) { review=null; selectedPage.value=Desk.Home } }
        val shown=review
        val scroll = if (page == Desk.Home) homeScroll else key(page) { rememberScrollState() }
        LaunchedEffect(shown) { if (shown != null) scroll.scrollTo(0) }
        OpaqueTheme {
            OcDialog(
                onDismissRequest = {
                    if (!state.busy) when {
                        shown != null -> review=null
                        page != Desk.Home && start == Desk.Home -> back()
                        else -> leave()
                    }
                },
                title = { StudioHeader(page,book,point,state.busy,shown!=null,back) },
                text = {
                    Column(Modifier.fillMaxWidth().imePadding().verticalScroll(scroll).testTag("studio-body"),
                        verticalArrangement=Arrangement.spacedBy(Spacing.sm)) {
                        if (focus != null && context.event == null) Small(tr(R.string.mt_changed))
                        if (state.editingPaused) Small(tr(R.string.mt_protected))
                        if (state.problem != 0) Text(tr(state.problem),color=MaterialTheme.colorScheme.error)
                        if (state.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                        key(page) {
                            when (page) {
                                Desk.Home -> {
                                    val event=context.event
                                    val related=book.studio.scenes.filter { it.at.line==book.selected && it.at.event.id==event?.id }.map { item ->
                                        val chapter=context.articles.find { it.id==item.article }
                                        if (chapter==null || !item.at.current(book,main)) tr(R.string.mt_changed) else chapter.title + " · " + item.title
                                    }
                                    StudioHome(book,event?.caption(book.active.axis(main)),event?.let { stampText(book.active.axis(main).eras,it.stamp) },related) {
                                        if (!state.busy) selectedPage.value=it
                                    }
                                }
                                Desk.Local -> LocalTools(context)
                                Desk.Moment -> MomentPanel(vm, book, main, focus = focus)
                                Desk.Lanes -> LanePanel(context)
                                Desk.Clock -> ClockPanel(context)
                                Desk.Overview -> OverviewPanel(context)
                                Desk.Reset -> ResetPanel(context,shown) { review=it }
                                Desk.Cast -> CastPanel(context)
                                Desk.Link -> LinkPanel(context)
                                Desk.Cause -> CausePanel(context)
                                Desk.Cut -> if (cut != null) CutPanel(context,cut)
                                Desk.Scene -> ScenePanel(context, article)
                                Desk.Direct -> DirectPanel(context)
                                Desk.Chat -> ChatPanel(context)
                                Desk.File -> PacketPanel(vm, book, dismiss)
                            }
                        }
                    }
                },
                dismissButton = when {
                    shown != null -> ({ TextButton(tr(R.string.mt_hold_edit),{review=null},Modifier.testTag("review-edit"),enabled=!state.busy) })
                    cut != null && cut.ids.isNotEmpty() -> ({ TextButton(tr(R.string.label_cancel),{cut.clear()},enabled=!state.busy) })
                    else -> null
                },
                confirmButton = {
                    when {
                        shown != null -> {
                            val number=book.lines.count { it.history.trackId == book.active.history.trackId } + 1
                            Button({ vm.projectLines.run(book,context.leave) { it.commitRound(shown) } },
                                Modifier.heightIn(min=48.dp).testTag("start-round"),enabled=!context.busy) {
                                Text(tr(R.string.mt_new_number,number))
                            }
                        }
                        cut != null && cut.ids.isNotEmpty() -> CutSubmit(context,cut)
                        else -> TextButton(tr(R.string.label_close),leave,Modifier.heightIn(min=48.dp).testTag("lines-close"),enabled=!state.busy)
                    }
                }
            )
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
