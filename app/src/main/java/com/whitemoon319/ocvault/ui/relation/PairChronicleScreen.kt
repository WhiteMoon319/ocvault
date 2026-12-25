package com.whitemoon319.ocvault.ui.relation

import android.net.Uri
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.whitemoon319.ocvault.R
import com.whitemoon319.ocvault.data.model.*
import com.whitemoon319.ocvault.data.repo.QuoteRequest
import com.whitemoon319.ocvault.ui.VaultViewModel
import com.whitemoon319.ocvault.ui.design.*
import com.whitemoon319.ocvault.ui.roleplay.*
import com.whitemoon319.ocvault.ui.text.tr
import com.whitemoon319.ocvault.ui.theme.Spacing
import com.whitemoon319.ocvault.ui.theme.OpaqueTheme
import com.whitemoon319.ocvault.ui.timeline.*
import kotlinx.coroutines.launch
import kotlinx.coroutines.isActive

internal fun pairRoute(pid: String, a: String, b: String, at: Stamp?) =
    "pair/${Uri.encode(pid)}/${Uri.encode(a)}/${Uri.encode(b)}/${Uri.encode(encodeStamp(at))}"

@Composable
internal fun PickPeer(person: Oc, cast: List<Oc>, at: Stamp?, open: (String) -> Unit) {
    val peers = remember(cast, person.id, person.projectId) {
        cast.filter { it.projectId == person.projectId && it.id != person.id }.sortedBy { it.name }
    }
    if (peers.isEmpty()) return
    var show by rememberSaveable(person.id) { mutableStateOf(false) }
    TextButton(tr(R.string.bond_log), { show = true })
    if (show) OpaqueTheme {
        OcDialog(onDismissRequest = { show = false }, title = { Text(tr(R.string.bond_pick)) },
            text = {
                LazyColumn(Modifier.heightIn(max = 400.dp)) {
                    items(peers, key = { it.id }) { other ->
                        val label = listOf(other.name.ifBlank { tr(R.string.ed_untitled) }, other.role, other.subtitle)
                            .filter(String::isNotBlank).joinToString(" · ")
                        ReignLink(label) {
                            show = false
                            open(pairRoute(person.projectId, person.id, other.id, at))
                        }
                    }
                }
            }, confirmButton = { TextButton(tr(R.string.label_close), { show = false }) })
    }
}

internal enum class PairState { Invalid, Loading, Switched, Missing, Ready }

internal fun pairState(
    pid: String, a: String, b: String, current: String, ready: Boolean, project: String?, timeline: String,
    loaded: Boolean, found: Boolean, validDate: Boolean,
) = when {
    pid.isBlank() || a.isBlank() || b.isBlank() || a == b || !validDate -> PairState.Invalid
    !ready -> PairState.Loading
    current != pid -> PairState.Switched
    project != pid || timeline != pid || !loaded -> PairState.Loading
    !found -> PairState.Missing
    else -> PairState.Ready
}

@kotlinx.serialization.Serializable
internal data class QuoteKey(val relationId: String, val slot: ChangeSlot?)

@Composable
internal fun PairChronicleScreen(
    vm: VaultViewModel, pid: String, a: String, b: String, initial: String, open: (String) -> Unit, back: () -> Unit,
) {
    val current by vm.currentProjectId.collectAsStateWithLifecycle()
    val axis by vm.timeline.collectAsStateWithLifecycle()
    val ready by vm.projectsReady.collectAsStateWithLifecycle()
    val data by remember(vm, pid) { vm.observePairData(pid) }.collectAsStateWithLifecycle(null)
    val people = data?.first.orEmpty()
    val relations = data?.second.orEmpty()
    val anchor = remember(initial) { runCatching { decodeStamp(initial) } }
    val articles by vm.articles.collectAsStateWithLifecycle()
    val project by vm.currentProject.collectAsStateWithLifecycle()
    val first = people.singleOrNull { it.projectId == pid && it.id == a }
    val second = people.singleOrNull { it.projectId == pid && it.id == b }
    Scaffold(topBar = { TopAppBar(title = tr(R.string.bond_log), navigationIcon = {
        IconButton(back) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, tr(R.string.ed_back)) }
    }) }) { pad ->
        val state = pairState(pid, a, b, current, ready, project?.id, axis.projectId, data != null,
            first != null && second != null, anchor.isSuccess)
        if (state != PairState.Ready || first == null || second == null) {
            val message = when (state) {
                PairState.Invalid -> R.string.bond_bad_pair
                PairState.Switched -> R.string.bond_wrong_project
                PairState.Missing -> R.string.ed_relation_missing
                else -> R.string.ed_loading
            }
            Box(Modifier.padding(pad).padding(Spacing.lg)) { ReignHint(tr(message)) }
            return@Scaffold
        }
        val log = remember(axis, a, b, relations, articles) { PairChronicle(axis, a, b, relations, articles) }
        var at by formValue { anchor.getOrNull() }
        var before by rememberSaveable { mutableStateOf(false) }
        val key = log.index.key(at)
        val stamp = at
        val pair = remember(axis, first, second, stamp, before) {
            val filtered = if (!before || key == null) axis else axis.copy(events = axis.events.filter {
                val date = log.index.key(it.stamp)
                date != null && date < key
            })
            TimelineMath.castAt(listOf(first, second), filtered, stamp)
        }
        val untitled = tr(R.string.ed_untitled)
        val names = pair.associate { it.id to it.name.ifBlank { untitled } }
        val originals = remember(log) { log.bonds.associateBy { it.base.id } }
        var quotes by formValue<QuoteKey?> { null }
        quotes?.let { ref ->
            // Freeze the displayed revision while open. After recreation resolve the ID against this pair only.
            val request = remember(pid, a, b, ref) {
                originals[ref.relationId]?.base?.let { QuoteRequest(it, ref.slot, axis) }
            }
            if (request == null) OpaqueTheme {
                OcDialog(onDismissRequest = { quotes = null }, title = { Text(tr(R.string.rt_changed)) },
                    confirmButton = { TextButton(tr(R.string.label_close), { quotes = null }) })
            } else QuoteDialog(vm, request, mapOf(a to first.name.ifBlank { untitled }, b to second.name.ifBlank { untitled })) {
                quotes = null
            }
        }
        val list = rememberLazyListState()
        val scope = rememberCoroutineScope()
        var adding by remember { mutableStateOf(false) }
        var createFailed by rememberSaveable(pid, a, b) { mutableStateOf(false) }
        LaunchedEffect(log.bonds.isEmpty()) { if (log.bonds.isNotEmpty()) createFailed = false }
        var detail by rememberSaveable(pid, a, b) { mutableStateOf<String?>(null) }
        detail?.let { eventId ->
            EventDetails(axis, people, eventId) { detail = null }
        }
        val periods = remember(axis) { DurationIndex(axis) }
        val header = tr(R.string.bond_pair, names.getValue(a), names.getValue(b))
        val visible = remember(log, key, before, stamp) {
            log.bonds.mapNotNull { h -> if (stamp == null) h.base else key?.let { h.at(it, before) } }
        }
        LazyColumn(Modifier.fillMaxSize().padding(pad), state = list,
            contentPadding = PaddingValues(horizontal = Spacing.listHorizontal, vertical = Spacing.md),
            verticalArrangement = Arrangement.spacedBy(Spacing.md)) {
            item(key = "people") {
                Column(verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                    Text(header, style = MaterialTheme.typography.headlineSmall)
                    ReignHint(tr(R.string.bond_history_hint))
                    StampField(tr(R.string.bond_when), stamp, axis.eras) { at = it; before = false }
                    if (stamp != null && key == null) ReignHint(tr(R.string.red_span_stale_hint), true)
                    if (stamp != null && key != null) {
                        Actions {
                            OcFilterChip(before, { before = true }, { Text(tr(R.string.gp_before)) })
                            OcFilterChip(!before, { before = false }, { Text(tr(R.string.gp_after)) })
                        }
                        pair.forEach { oc ->
                            Text(listOf(names.getValue(oc.id), oc.role, oc.subtitle).filter(String::isNotBlank).joinToString(" · "))
                        }
                        TextButton(tr(R.string.bond_play), {
                            open(groupRoute(pid, members = listOf(a, b), date = stamp, before = before))
                        })
                    } else if (stamp == null) ReignHint(tr(R.string.bond_baseline))
                    if (visible.isEmpty() && stamp != null) ReignHint(tr(R.string.bond_no_active))
                    if (createFailed && log.bonds.isEmpty()) ReignHint(tr(R.string.bond_create_failed), true)
                    if (log.bonds.isEmpty()) TextButton(tr(R.string.rel_link), {
                        if (!adding) {
                            adding = true
                            vm.createRelation(a, b, firstForPair = true) { id ->
                                adding = false
                                createFailed = id == null
                                if (id != null && scope.isActive) open("relation/${Uri.encode(id)}")
                            }
                        }
                    }, enabled = !adding)
                }
            }
            items(visible, key = { "snapshot:${it.id}" }) { r ->
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(Spacing.md), verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                        Text(r.type.ifBlank { tr(R.string.label_untitled) }, style = MaterialTheme.typography.titleMedium)
                        for (id in listOf(a, b)) {
                            val from = id == r.fromId
                            val address = if (from) r.fromAddress else r.toAddress
                            val view = if (from) r.fromView else r.toView
                            Text(tr(R.string.bond_direction, names.getValue(id), names.getValue(if (from) b else a)),
                                color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelLarge)
                            if (address.isNotBlank()) Text(tr(R.string.bond_as, address))
                            if (view.isNotBlank()) Text(view)
                            if (address.isBlank() && view.isBlank()) ReignHint(tr(R.string.stamp_unset))
                        }
                        TextButton(tr(R.string.bond_edit), { open("relation/${Uri.encode(r.id)}") })
                    }
                }
            }
            items(log.bonds.filter { it.issue != null }, key = { "review:${it.base.id}" }) { history ->
                ReignHint(history.base.type + " · " + issueText(requireNotNull(history.issue)), true)
                ReignLink(tr(R.string.bond_edit)) { open("relation/${Uri.encode(history.base.id)}") }
            }
            // This entry survives removal of the last stage, even if the relation is not active at the chosen date.
            items(log.bonds.filter { it.base.dialogueLinks.isNotEmpty() }, key = { "links:${it.base.id}" }) { history ->
                val r = history.base
                ReignLink(r.type + " · " + tr(R.string.dq_all, r.dialogueLinks.size)) {
                    quotes = QuoteKey(r.id, null)
                }
                if (r.dialogueLinks.any { history.target(it.slot, log.index)?.matches(r, it) != true })
                    ReignHint(tr(R.string.dq_stale), true)
            }
            item(key = "history") {
                Text(tr(R.string.bond_log), style = MaterialTheme.typography.titleMedium)
                if (log.entries.isEmpty()) ReignHint(tr(R.string.bond_no_rows))
            }
            items(log.entries, key = { it.id }) { entry ->
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(Spacing.md), verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                        val date = entry.date
                        val time = when {
                            entry.missing -> tr(R.string.red_span_stale)
                            date == null -> tr(R.string.bond_unplaced)
                            else -> stampText(axis.eras, date)
                        }
                        Text(time, style = MaterialTheme.typography.labelLarge, color = if (entry.missing)
                            MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary)
                        entry.event?.let { e ->
                            ReignLink(e.title.ifBlank { tr(R.string.ed_untitled) }) { detail = e.id }
                            if (entry.together) ReignHint(tr(R.string.bond_shared))
                            if (e.action.isNotBlank()) Text(e.action)
                            periods.period(e)?.let { PeriodSummary(axis.eras, it) }
                        }
                        entry.changes.forEach { c ->
                            val status = if (c.issue == null) "" else tr(R.string.red_span_stale) + " · "
                            ReignLink(status + changeTitle(c.kind, c.name)) { open("relation/${Uri.encode(c.relationId)}") }
                            val r = originals[c.relationId]?.base
                            if (r != null) {
                                val count = r.dialogueLinks.count { it.slot == c.slot }
                                if (count > 0 || c.issue == null && !entry.missing) {
                                    TextButton(if (count == 0) tr(R.string.dq_link) else tr(R.string.dq_links, count), {
                                        quotes = QuoteKey(r.id, c.slot)
                                    })
                                }
                            }
                        }
                        entry.chapters.forEach { article ->
                            val title = listOf(project?.work(article.workId)?.title.orEmpty(), article.book,
                                article.title.ifBlank { tr(R.string.ed_untitled) }).filter(String::isNotBlank).joinToString(" · ")
                            ReignLink(tr(R.string.bond_chapter, title)) { open("article/${Uri.encode(article.id)}") }
                        }
                        if (date != null && !entry.missing) TextButton(tr(R.string.bond_view), {
                            at = date; before = false
                            scope.launch { list.scrollToItem(0) }
                        })
                    }
                }
            }
        }
    }
}

/** Link only explicit cast pairs or a real event reference, never a guessed date match. */
@Composable
internal fun ChapterBonds(vm: VaultViewModel, article: Article, axis: Timeline, cast: List<Oc>, open: (String) -> Unit) {
    if (axis.projectId != article.projectId) return
    val relations by vm.relations.collectAsStateWithLifecycle()
    val names = remember(cast, axis.projectId) { cast.filter { it.projectId == axis.projectId }.associate { it.id to it.name } }
    val pairs = remember(article.linkedOcIds, article.eventId, names, relations, axis) {
        val participants = axis.events.singleOrNull { it.id == article.eventId }?.actorIds.orEmpty().toSet()
        val linked = article.linkedOcIds.toSet()
        buildSet {
            fun pair(a: String, b: String) {
                if (a in names && b in names && a != b) add(if (a < b) a to b else b to a)
            }
            for (r in relations) if (r.projectId == article.projectId && (
                r.fromId in linked && r.toId in linked || r.fromId in participants && r.toId in participants ||
                    article.eventId?.let(r::hasBoundary) == true)) pair(r.fromId, r.toId)
            if (linked.size == 2) pair(linked.first(), linked.last())
            if (participants.size == 2) pair(participants.first(), participants.last())
        }
    }
    if (pairs.isEmpty()) return
    Text(tr(R.string.bond_log), style = MaterialTheme.typography.titleSmall)
    for ((a, b) in pairs) ReignLink(tr(R.string.bond_pair, names.getValue(a), names.getValue(b))) {
        open(pairRoute(axis.projectId, a, b, article.stamp))
    }
}
