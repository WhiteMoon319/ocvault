package com.whitemoon319.ocvault.ui.timeline

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.whitemoon319.ocvault.R
import com.whitemoon319.ocvault.data.model.*
import com.whitemoon319.ocvault.data.roleplay.*
import com.whitemoon319.ocvault.ui.VaultViewModel
import com.whitemoon319.ocvault.ui.design.*
import com.whitemoon319.ocvault.ui.roleplay.*
import com.whitemoon319.ocvault.ui.text.tr
import com.whitemoon319.ocvault.ui.theme.OpaqueTheme
import com.whitemoon319.ocvault.ui.theme.Spacing

private val revisionJson = kotlinx.serialization.json.Json { encodeDefaults = true }

private fun groupKey(ids: List<String>) = ids.sorted().joinToString("") { "${it.length}:$it" }

@Composable
internal fun DayOrderDialog(vm: VaultViewModel, axis: Timeline, id: String, people: List<Oc>,
    close: () -> Unit, preferredPerson: String? = null, edit: ((TimelineEvent) -> Unit)? = null) {
    val tables by vm.countryReigns.collectAsStateWithLifecycle()
    DayOrderEditor(axis, id, people, tables, close, preferredPerson, edit,
        save = { change, done -> vm.timelineEditor.saveDayOrder(change, done) },
        observe = { oc ->
            val read by remember(axis.projectId, oc) { vm.characters.observe(axis.projectId, oc) }
                .collectAsStateWithLifecycle(ArchiveRead.Loading)
            read
        })
}

@Composable
internal fun DayOrderEditor(axis: Timeline, id: String, people: List<Oc>, tables: List<CountryReigns>,
    close: () -> Unit, preferredPerson: String?, edit: ((TimelineEvent) -> Unit)?,
    save: (DayOrderChange, (OrderResult) -> Unit) -> Unit, observe: @Composable (String) -> ArchiveRead,
) = OpaqueTheme {
    val index = remember(axis) { DayIndex(axis) }
    val selected = remember(axis, id) { SceneIndex(axis).event(id) }
    // A sync can move or remove the event while the author is rearranging groups.
    val day = formValue { selected?.stamp }.value
    if (day == null) {
        ReignDialog(tr(R.string.point_title), close) { ReignHint(tr(R.string.point_lost), true) }
        return@OpaqueTheme
    }
    val rows = remember(index, day) { index.sameDay(day) }
    val byId = remember(rows) { rows.associateBy { it.id } }
    val existing = index.groups(day)
    val valid = rows.isNotEmpty() && rows.all { index.event(it.id) != null }
    val initial by formValue { existing ?: listOf(rows.map { it.id }) }
    var groups by formValue { initial }
    val revision = remember(axis) { formDigest(revisionJson.encodeToString(Timeline.serializer(), axis)) }
    val original = rememberSaveable { revision }
    var review by remember { mutableStateOf<DayOrderChange?>(null) }
    var repair by remember { mutableStateOf<TimelineEvent?>(null) }
    val leave = guardedExit(groups.map(::groupKey) != initial.map(::groupKey), review != null) {
        val source = repair
        if (source != null && edit != null && revision == original && index.event(source.id) == source) edit(source)
        else close()
    }
    val dismiss = { repair = null; leave() }
    val records = remember(index, day) { index.records(day).distinctBy { it.day } }
    var preview by rememberSaveable { mutableStateOf(false) }
    var inspected by rememberSaveable { mutableStateOf<String?>(null) }
    var person by rememberSaveable { mutableStateOf<String?>(null) }
    var focus by rememberSaveable { mutableStateOf(id) }
    val proposed = remember(index, day, groups, preview) { if (preview) index.preview(day, groups) else null }
    val stale = selected?.stamp != day || revision != original || rows.map { it.id }.toSet() != groups.flatten().toSet()
    val active = proposed?.takeUnless { stale } ?: axis
    val involved = remember(people, rows, preferredPerson) {
        val ids = rows.flatMap { it.actorIds + it.overrides.keys }.toSet()
        people.filter { it.projectId == axis.projectId }.sortedByDescending {
            when (it.id) { preferredPerson -> 2; in ids -> 1; else -> 0 }
        }
    }
    OcDialog(onDismissRequest = dismiss, title = { Text(tr(R.string.point_title) + " · " + stampText(axis.eras, day)) },
        text = {
            LazyColumn(Modifier.fillMaxWidth().heightIn(max = 480.dp), verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                item {
                    if (rows.size > 1) ReignHint(tr(R.string.point_order_hint))
                    if (existing != null && rows.size > 1 && !preview) ReignHint(tr(R.string.point_confirmed))
                    if (!stale && !preview) for (record in records) {
                        TextButton(tr(R.string.point_remove) + " · " + stampText(axis.eras, record.day), {
                            review = DayOrderChange(axis, record.day, null)
                        })
                    }
                    if (valid && existing == null && !preview) {
                        ReignHint(tr(R.string.point_unknown), true)
                        ReignHint(tr(R.string.point_try))
                    }
                    if (!valid) ReignHint(tr(R.string.point_invalid_date), true)
                    if (stale) {
                        ReignHint(tr(R.string.order_stale), true)
                        groups.forEachIndexed { i, group -> OrderGroup(index, i, group) }
                    }
                    if (preview && proposed == null) ReignHint(tr(R.string.point_invalid), true)
                    if (proposed != null && !stale) ReignHint(tr(R.string.point_grouped))
                    if (selected != null) ReignLink(tr(R.string.point_detail) + " · " + selected.pointLabel()) { inspected = id }
                }
                if (valid && !stale) items(groups.size, key = { "trial:" + groupKey(groups[it]) }) { i ->
                    val group = groups[i]
                    Text(tr(R.string.point_group, i + 1), style = MaterialTheme.typography.titleSmall)
                    if (group.size > 1 && (preview || existing != null)) ReignHint(tr(R.string.point_together))
                    for (entry in group) if (entry in byId) key(entry) {
                        val event = byId.getValue(entry)
                        ReignLink(event.pointLabel()) { inspected = entry }
                        if (event.action.isNotBlank()) ReignHint(event.action)
                        if (preview && proposed != null) {
                            OcFilterChip(focus == entry, { focus = entry }, { Text(tr(R.string.point_start)) })
                        } else if (!preview && group.size > 1) {
                            TextButton(tr(R.string.point_split), { groups = groups.toMutableList().apply {
                                set(i, group - entry)
                                add(i + 1, listOf(entry))
                            } }, Modifier.testTag("order-split-$entry"))
                        }
                    }
                    if (!preview && groups.size > 1) Actions {
                        if (i > 0) TextButton(tr(R.string.point_up), {
                            groups = groups.toMutableList().apply { add(i - 1, removeAt(i)) }
                        })
                        if (i < groups.lastIndex) TextButton(tr(R.string.point_down), {
                            groups = groups.toMutableList().apply { add(i + 1, removeAt(i)) }
                        })
                        if (i > 0) TextButton(tr(R.string.point_join), { groups = groups.toMutableList().apply {
                            set(i - 1, get(i - 1) + removeAt(i))
                        } })
                    }
                    HorizontalDivider()
                }
                if (valid && !stale && (!preview || proposed != null)) {
                    item {
                        Text(tr(R.string.point_compare), style = MaterialTheme.typography.titleSmall)
                        if (preview) byId[focus]?.let { ReignHint(it.pointLabel()) }
                        if (involved.isEmpty()) ReignHint(tr(R.string.point_no_people))
                    }
                    items(involved.size, key = { "person:" + involved[it].id }) { i ->
                        val oc = involved[i]
                        ReignLink(oc.name + " · #" + oc.id.take(8)) { person = oc.id }
                    }
                }
            }
        }, confirmButton = {
            if (valid && !stale && rows.size > 1) Actions {
                TextButton(tr(if (preview) R.string.label_back else R.string.point_preview), { preview = !preview })
                if (proposed != null && existing != groups) TextButton(tr(R.string.point_review), {
                    review = DayOrderChange(axis, day, groups)
                })
            }
        }, dismissButton = { TextButton(tr(R.string.label_close), dismiss, Modifier.testTag("order-close")) })
    review?.let { change ->
        DayOrderConfirmation(axis, change, { review = null }, close) { saved -> save(change, saved) }
    }
    inspected?.let { target ->
        EventDetails(active, people, target, edit = if (edit == null || stale) null else { event ->
            inspected = null
            repair = event
            leave()
        }) { inspected = null }
    }
    person?.let { oc -> key(oc, active) {
        val read = observe(oc)
        val archive = (read as? ArchiveRead.Ready)?.archive
        val hide = { person = null }
        if (stale || archive == null || archive.timeline.copy(updatedAt = axis.updatedAt) != axis) {
            ReignDialog(tr(R.string.point_compare), hide) {
                ReignHint(tr(if (read == ArchiveRead.Loading) R.string.slice_loading else R.string.point_changed))
            }
        } else {
            val exact = focus.takeIf { DayIndex(active).groups(day) != null }
            CompareMoments(archive.copy(timeline = active), tables, SliceAnchor(day, eventId = exact), hide,
                original = archive.takeIf { proposed != null })
        }
    } }
}

@Composable
internal fun DayOrderConfirmation(axis: Timeline, change: DayOrderChange, cancel: () -> Unit,
    close: () -> Unit, save: ((OrderResult) -> Unit) -> Unit) = OpaqueTheme {
    var saving by remember(change) { mutableStateOf(false) }
    var failed by remember(change) { mutableStateOf<OrderResult?>(null) }
    val removing = change.groups == null
    val stale = axis != change.shown || failed == OrderResult.Stale || failed == OrderResult.Conflict
    val reviewed = change.shown
    val index = remember(reviewed) { DayIndex(reviewed) }
    val previous = remember(change) { index.filed(change.day) }
    val enabled = remember(change) { change.apply(reviewed) != null }
    val back = { if (!saving) cancel() }
    OcDialog(onDismissRequest = back, title = {
        Text(tr(if (removing) R.string.point_remove else R.string.point_review) + " · " + stampText(reviewed.eras, change.day))
    }, text = {
        LazyColumn(Modifier.fillMaxWidth().heightIn(max = 420.dp), verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
            item {
                ReignHint(tr(if (removing) R.string.point_remove_hint else R.string.point_save_hint))
                if (removing) {
                    val groups = previous.flatMap { it.groups }
                    ReignHint(tr(R.string.order_extent, groups.size, groups.flatten().distinct().size), true)
                }
                ReignHint(tr(R.string.point_sync_hint))
            }
            previous.forEachIndexed { record, order ->
                item("old:$record") { Text(tr(R.string.point_original), style = MaterialTheme.typography.titleSmall) }
                // Old declarations can be corrupt, even containing two identical groups.
                items(order.groups.size, key = { "old:$record:$it:" + groupKey(order.groups[it]) }) { i ->
                    OrderGroup(index, i, order.groups[i])
                }
            }
            change.groups?.let { groups ->
                item("proposal") { Text(tr(R.string.point_proposed), style = MaterialTheme.typography.titleSmall) }
                items(groups.size, key = { "new:" + groupKey(groups[it]) }) { i -> OrderGroup(index, i, groups[i]) }
            }
        }
    }, confirmButton = {
        val canSave = !saving && !stale && enabled
        val submit = {
            if (!saving && !stale && enabled) {
                saving = true
                failed = null
                save { result ->
                    saving = false
                    if (result == OrderResult.Saved) close() else failed = result
                }
            }
        }
        Column {
            val message = when {
                saving -> R.string.order_saving
                failed == OrderResult.Conflict -> R.string.order_conflict
                stale -> R.string.order_stale
                failed == OrderResult.Storage -> R.string.order_storage
                !enabled -> R.string.point_invalid
                else -> null
            }
            if (message != null) ReignHint(tr(message), !saving)
            if (removing) OcTextButtonEx(tr(R.string.point_remove_confirm), submit,
                Modifier.testTag("order-remove"), enabled = canSave, contentColor = MaterialTheme.colorScheme.error)
            else Button(submit, Modifier.testTag("order-save"), enabled = canSave) { Text(tr(R.string.point_save)) }
        }
    }, dismissButton = { TextButton(tr(R.string.tl_cancel), back, Modifier.testTag("order-cancel"), enabled = !saving) })
}

@Composable
private fun OrderGroup(index: DayIndex, i: Int, ids: List<String>) {
    Text(tr(R.string.point_group, i + 1))
    if (ids.size > 1) ReignHint(tr(R.string.point_together))
    for (id in ids) ReignHint(index.event(id)?.pointLabel() ?: "#$id")
}
