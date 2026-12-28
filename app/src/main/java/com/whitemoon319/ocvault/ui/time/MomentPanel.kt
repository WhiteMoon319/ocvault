package com.whitemoon319.ocvault.ui.time

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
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
import com.whitemoon319.ocvault.ui.components.LocalFloatingBarInset
import com.whitemoon319.ocvault.ui.design.*
import com.whitemoon319.ocvault.ui.text.tr
import com.whitemoon319.ocvault.ui.timeline.stampText
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable internal fun originalScope(vm: VaultViewModel, project: String, person: String? = null): Boolean {
    if (!BuildConfig.MULTI_TIMELINE) return true
    val state by vm.projectLines.state.collectAsStateWithLifecycle()
    val active by vm.currentProjectId.collectAsStateWithLifecycle()
    val book = state.book ?: return false
    return active == project && book.projectId == project && state.problem == 0 &&
        state.storage !in setOf(LineStorage.Conflict, LineStorage.Separate) &&
        remember(book, person) { book.usesOriginalCast(listOfNotNull(person)) }
}

internal enum class Shelf(val title: Int) {
    All(R.string.search_title), Cast(R.string.tab_profile), Worlds(R.string.tab_world),
    Bonds(R.string.tab_relation), Notes(R.string.slice_tab_knowledge),
    Chapters(R.string.tab_articles), Events(R.string.tab_timeline)
}

/** Keep the existing editors on the original records. A clipped main line also needs a filtered view. */
@Composable internal fun showHistoryIfActive(vm: VaultViewModel, initial: Shelf, back: (() -> Unit)? = null,
    home: (() -> Unit)? = null, search: () -> Unit = {}, settings: () -> Unit = {}): Boolean {
    if (!BuildConfig.MULTI_TIMELINE) return false
    val controller = vm.projectLines
    val state by controller.state.collectAsStateWithLifecycle()
    val pid by vm.currentProjectId.collectAsStateWithLifecycle()
    val main by vm.timeline.collectAsStateWithLifecycle()
    if (pid.isBlank()) return false
    val book = state.book?.takeIf { it.projectId == pid && main.projectId == pid }
    if (book == null) {
        LoadingLines(controller, state)
        return true
    }
    if (book.active == book.main && book.main.clips.isEmpty()) return false
    var source by rememberSaveable(pid, book.selected) { mutableStateOf(false) }
    if (source && book.active == book.main) return false
    LineNotices(controller, state)
    key(pid, book.selected, initial) {
        Column(Modifier.fillMaxSize().statusBarsPadding().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp)
            .padding(top = 16.dp, bottom = LocalFloatingBarInset.current + 32.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (home != null) {
                val active by vm.currentProject.collectAsStateWithLifecycle()
                com.whitemoon319.ocvault.ui.folio.LeafTop(active, home, search, settings)
            }
            if (back != null) TextButton(tr(R.string.label_close), back)
            Section(book.active.label() + " · " + tr(R.string.mt_at))
            Small(tr(R.string.mt_reading))
            if (book.active != book.main) {
                TextButton(tr(R.string.mt_to_main), {
                    controller.run(book) { it.select(book, book.main.id) }
                }, enabled = !state.busy)
            } else {
                Small(tr(R.string.mt_main_only))
                if (home == null) TextButton(tr(R.string.mt_original), { source = true })
                else StudioEntry(vm, Desk.Cut)
            }
            MomentPanel(vm, book, main, initial)
        }
    }
    return true
}

@Composable internal fun MomentPanel(vm: VaultViewModel, book: ProjectLines, main: Timeline,
    initial: Shelf = Shelf.All, focus: String? = null) {
    val line = book.active
    val axis = remember(main, line) { line.axis(main) }
    val rows = remember(axis) { axis.chronological() }
    val saved by vm.projectLines.position.collectAsStateWithLifecycle()
    val here = saved?.takeIf { it.first == line.history }
    var local by rememberSaveable(line.id, focus) { mutableStateOf(focus) }
    var before by rememberSaveable(line.id, focus) { mutableStateOf(if (focus == null) here?.third == true else false) }
    val id = local ?: here?.second
    val index = if (id == null) rows.lastIndex else rows.indexOfFirst { it.id == id }
    if (id != null && index < 0) {
        Small(tr(R.string.mt_changed))
        EventPicks(line,main,null,"moment-reselect") { local=it.id; vm.projectLines.moveTo(line.history,it.id,before) }
        return
    }
    val event = rows.getOrNull(index)
    fun choose(next: TimelineEvent, prior: Boolean = before) {
        local = next.id
        before = prior
        vm.projectLines.moveTo(line.history, next.id, prior)
    }
    if (event != null) {
        Section(stampText(axis.eras, event.stamp) + " · " + event.caption(axis))
        Small(tr(R.string.mt_slice_pos, index + 1, rows.size))
        Actions {
            TextButton(tr(R.string.mt_slice_prev), { choose(rows[index - 1]) }, enabled = index > 0)
            TextButton(tr(R.string.mt_slice_next), { choose(rows[index + 1]) }, enabled = index < rows.lastIndex)
        }
        Actions {
            Pick(tr(R.string.mt_before), before, "moment-before") { choose(event, true) }
            Pick(tr(R.string.mt_after), !before, "moment-after") { choose(event, false) }
        }
    } else Small(tr(R.string.mt_no_event))
    val legacy = line.base != null && line.base.facts == null
    if (legacy) Small(tr(R.string.mt_slice_old))
    val anchor = remember(line, axis, event, before) { book.anchorAt(main, event, before) }
        ?: return Small(tr(R.string.mt_slice_error))
    var snapshot by remember(book, main, anchor) { mutableStateOf<LocalHistory?>(null) }
    var failed by remember(book, main, anchor) { mutableStateOf(false) }
    LaunchedEffect(book, main, anchor) {
        try {
            val live = if (line == book.main) vm.projectLines.facts(book, main) else null
            snapshot = withContext(Dispatchers.Default) { book.resolveAt(main, anchor, live) }
        } catch (cancel: CancellationException) { throw cancel }
        catch (_: Exception) { failed = true }
    }
    if (failed) return Small(tr(R.string.mt_slice_error))
    val result = snapshot ?: return androidx.compose.material3.LinearProgressIndicator(Modifier.fillMaxWidth())
    var section by rememberSaveable { mutableStateOf(if (legacy) Shelf.Events else initial) }
    var query by rememberSaveable { mutableStateOf("") }
    Actions {
        for (option in Shelf.entries) Pick(tr(option.title), section == option, "moment-$option") { section = option }
    }
    Input(query, tr(R.string.mt_slice_find), "moment-search") { query = it }
    val chapters by vm.articles.collectAsStateWithLifecycle()
    MomentResults(result, axis, book, chapters, section, query.trim()) { choose(it, false) }
}

@Composable private fun MomentResults(at: LocalHistory, axis: Timeline, book: ProjectLines, articles: List<Article>,
    shelf: Shelf, query: String, select: (TimelineEvent) -> Unit) {
    val facts = at.facts
    val names = remember(facts.people) { facts.people.associate { it.id to it.name } }
    val world = remember(facts.worlds) { facts.worlds.associate { it.id to it.title } }
    val visible = remember(at.events) { at.events.associateBy { it.id } }
    var limit by remember(at.anchor, shelf, query) { mutableIntStateOf(40) }
    var total = 0
    fun show(group: Shelf) = shelf == Shelf.All || shelf == group
    @Composable fun row(group: Shelf, label: String, detail: String, sources: List<TimelineEvent> = emptyList()) {
        if (!label.contains(query, true) && !detail.contains(query, true)) return
        if (++total > limit) return
        HorizontalDivider()
        if (shelf == Shelf.All) Small(tr(group.title))
        Text(label)
        if (detail.isNotBlank()) Small(detail)
        for (source in sources.distinctBy { it.id }) TextButton(tr(R.string.mt_slice_source, source.caption(axis)),
            { select(source) }, Modifier.testTag("moment-source-${source.id}"))
    }
    if (show(Shelf.Cast)) for (oc in facts.people) {
        row(Shelf.Cast, oc.name, (listOf(oc.role, oc.subtitle) + oc.fields.map { it.name + " · " + it.value })
            .filter(String::isNotBlank).joinToString(" · "), at.origins[oc.id].orEmpty().values.toList())
    }
    for ((id,claims) in at.holdings) for (claim in claims) {
        val section = if (claim.ability) Shelf.Cast else Shelf.Bonds
        if (show(section)) row(section,names[id] ?: id,claim.description(),listOfNotNull(claim.at.event.takeIf { claim.at.line == book.selected }))
    }
    if (show(Shelf.Worlds)) {
        for (entry in facts.worlds) row(Shelf.Worlds, entry.title,
            listOf(entry.category, entry.content).filter(String::isNotBlank).joinToString(" · "),
            at.origins[entry.id].orEmpty().values.toList())
        for (table in facts.reigns) {
            val country = world[table.countryId] ?: continue
            for (match in ReignIndex(table, axis.eras).lookup(at.anchor.stamp)) {
                val label = tr(R.string.mt_era_display, match.period.name, match.number)
                row(Shelf.Worlds, country, if (match.certain) label else "$label ?",
                    listOfNotNull(visible[match.period.sourceId]))
            }
        }
    }
    if (show(Shelf.Bonds)) for (bond in facts.relations) {
        val link = when (bond.direction) {
            RelationDirection.Directed -> " → "
            RelationDirection.Mutual -> " ↔ "
            RelationDirection.Undirected -> " — "
        }
        row(Shelf.Bonds, names.getValue(bond.fromId) + link + names.getValue(bond.toId),
            (bond.typeList + listOf(bond.fromAddress, bond.toAddress)).filter(String::isNotBlank).joinToString(" · "),
            listOfNotNull(visible[bond.startEventId], visible[bond.phases.lastOrNull()?.eventId]))
    }
    if (show(Shelf.Notes)) for (note in facts.notes) row(Shelf.Notes, names.getValue(note.ocId),
        note.fact.text, listOfNotNull(visible[note.fact.eventId]))
    if (show(Shelf.Chapters)) {
        val directory = articles.filter { it.projectId == book.projectId }.associateBy { it.id }
        for (chapter in facts.chapters.groupBy { it.id }.values) row(Shelf.Chapters, chapter.first().title, "",
            chapter.mapNotNull { visible[it.event] })
        for (scene in book.studio.scenes) {
            if (scene.at.line != book.selected || scene.article !in at.chapters || visible[scene.at.event.id] != scene.at.event) continue
            val original = directory[scene.article]
            val current = original != null && (scene.original == null || scene.original in original.scenes)
            row(Shelf.Chapters, scene.title, if (current) original.title else tr(R.string.mt_changed), listOf(scene.at.event))
        }
    }
    if (show(Shelf.Events)) for (e in at.events.asReversed()) {
        if (e.title.contains(query, true) || e.action.contains(query, true) || e.note.contains(query, true)) {
            if (++total > limit) continue
            TextButton(stampText(axis.eras, e.stamp) + " · " + e.caption(axis), { select(e) })
            if (e.action.isNotBlank()) Small(e.action)
            if (e.note.isNotBlank()) Small(e.note)
        }
    }
    if (total == 0) Small(tr(R.string.mt_slice_none))
    if (total > limit) TextButton("+ ${minOf(total - limit, 40)}", { limit += 40 })
}
