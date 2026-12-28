package com.whitemoon319.ocvault.ui.time

import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.whitemoon319.ocvault.R
import com.whitemoon319.ocvault.data.model.Timeline
import com.whitemoon319.ocvault.data.time.*
import com.whitemoon319.ocvault.ui.VaultViewModel
import com.whitemoon319.ocvault.ui.design.Actions
import com.whitemoon319.ocvault.ui.design.Text
import com.whitemoon319.ocvault.ui.design.TextButton
import com.whitemoon319.ocvault.ui.text.tr
import kotlinx.coroutines.CancellationException

@Composable internal fun LaneFilter(lanes: List<StoryLane>, selected: Set<String>, choose: (Set<String>) -> Unit) {
    Actions {
        Pick(tr(R.string.mt_all_events), selected.isEmpty(), "lanes-all") { choose(emptySet()) }
        for (lane in lanes) {
            val on = lane.id in selected
            Pick(lane.label, on, "lane-${lane.id}") { choose(if (on) selected - lane.id else selected + lane.id) }
        }
    }
}

@Composable internal fun LanePanel(c: DeskContext) {
    val lanes = c.book.lanesHere()
    var label by rememberSaveable { mutableStateOf("") }
    var target by rememberSaveable { mutableStateOf(c.event?.id) }
    val selected = c.events.singleOrNull { it.id == target }
    val index = remember(c.events) { c.events.associateBy { it.id } }
    var removing by remember { mutableStateOf<StoryLane?>(null) }
    Small(tr(R.string.mt_lane_hint))
    Input(label, tr(R.string.mt_lane_name), "lane-name") { label = it }
    Apply(R.string.mt_lane_new, "lane-add", !c.busy && c.book.canNameLane(label)) {
        val name = label
        c.vm.projectLines.run(c.book, { label = "" }) { it.applyChange(c.book, c.main, c.book.addLane(name)) }
    }
    if (lanes.isEmpty()) return
    Section(tr(R.string.mt_lane_event))
    EventPicks(c.line, c.main, selected, "lane-event") { target = it.id }
    for (lane in lanes) {
        Section(lane.label + " · " + tr(R.string.folio_amount_events, lane.occurrenceIds.count(index::containsKey)))
        if (selected != null) {
            val attach = selected.id !in lane.occurrenceIds
            TextButton(tr(if (attach) R.string.mt_lane_attach else R.string.mt_lane_detach) + " · " + selected.caption(c.line.axis(c.main)), {
                c.commit { c.book.linkLane(c.main, lane, selected.id, attach) }
            }, enabled = !c.busy)
        }
        for (id in lane.occurrenceIds.filterNot(index::containsKey)) {
            val frozen = c.line.clips.flatMap { it.events }.firstOrNull { it.id == id }
            Small((frozen?.title ?: id.take(12)) + " · " + tr(if (frozen == null) R.string.mt_changed else R.string.mt_cut_note))
            TextButton(tr(R.string.mt_lane_detach), { c.commit { c.book.linkLane(c.main, lane, id, false) } }, enabled = !c.busy)
        }
        if (removing == lane) {
            Small(tr(R.string.mt_lane_remove_hint, lane.occurrenceIds.size))
            Actions {
                TextButton(tr(R.string.trial_cancel), { removing = null })
                TextButton(tr(R.string.mt_lane_remove), { c.commit { c.book.removeLane(lane) } }, enabled = !c.busy)
            }
        } else TextButton(tr(R.string.mt_lane_remove), { removing = lane }, enabled = !c.busy)
    }
}

@Composable internal fun ParentNotice(controller: ProjectLineController, book: ProjectLines, main: Timeline, busy: Boolean) {
    var review by remember(book, main) { mutableStateOf<ParentReview?>(null) }
    var failed by remember(book, main) { mutableStateOf(false) }
    LaunchedEffect(book, main) {
        try { review = controller.review(book, main) }
        catch (cancel: CancellationException) { throw cancel }
        catch (_: Exception) { failed = true }
    }
    if (failed) Small(tr(R.string.mt_parent_blocked))
    val change = review ?: return
    var show by remember(change) { mutableStateOf(false) }
    TextButton(tr(R.string.mt_parent_review), { show = true })
    if (!show) return
    LineDialog(tr(R.string.mt_parent_review), { show = false }) {
        Section(book.active.origin(book))
        for (event in change.removed) Small("− " + event.caption(main))
        for (event in change.added) Small("+ " + event.caption(main))
        for ((old, new) in change.changed) {
            Text(old.caption(main) + " → " + new.caption(main))
            if (old.action != new.action) Small(old.action + " → " + new.action)
            if (old.note != new.note) Small(old.note + " → " + new.note)
            if (old.overrides != new.overrides) Small("${old.overrides} → ${new.overrides}")
        }
        val prior = requireNotNull(change.original.base)
        val incoming = change.next
        if (incoming != null) {
            Small(tr(R.string.mt_parent_counts, prior.past.pendingEvents.size, incoming.past.pendingEvents.size,
                prior.people.size, incoming.people.size))
            val old = prior.facts
            val fresh = incoming.facts
            if (fresh != null && fresh != old) {
                Small(tr(R.string.mt_slice_delta, old?.people.orEmpty().size, fresh.people.size,
                    old?.worlds.orEmpty().size, fresh.worlds.size, old?.relations.orEmpty().size, fresh.relations.size))
                Small(tr(R.string.mt_slice_delta_more, old?.notes.orEmpty().size, fresh.notes.size,
                    old?.reigns.orEmpty().size, fresh.reigns.size, old?.chapters.orEmpty().size, fresh.chapters.size))
                for (world in fresh.worlds - old?.worlds.orEmpty().toSet()) Small("+ " + world.title)
                for (world in old?.worlds.orEmpty() - fresh.worlds.toSet()) Small("− " + world.title)
                for (person in fresh.people - old?.people.orEmpty().toSet()) Small("+ " + person.name)
                for (person in old?.people.orEmpty() - fresh.people.toSet()) Small("− " + person.name)
            }
            for (person in prior.people.keys + incoming.people.keys) {
                val before = prior.people[person]
                val after = incoming.people[person]
                if (before != after) Text((before?.name ?: "—") + " → " + (after?.name ?: "—"))
            }
        }
        Small(tr(if (change.safe) R.string.mt_parent_hint else R.string.mt_parent_blocked))
        if (change.safe) Apply(R.string.mt_parent_update, "adopt-parent", !busy) {
            controller.run(book, { show = false }) { it.refresh(book, main, change) }
        }
    }
}

@Composable internal fun StoragePanel(vm: VaultViewModel, book: ProjectLines, fileBusy: Boolean) {
    val controller = vm.projectLines
    val state by controller.state.collectAsStateWithLifecycle()
    val status = state.storage
    var confirm by remember(book, status) { mutableStateOf(false) }
    var preview by remember(book) { mutableStateOf<ProjectLines?>(null) }
    var reverting by remember(book) { mutableStateOf(false) }
    val ready = !state.busy && !fileBusy && state.book == book
    LaunchedEffect(book) {
        try { preview = controller.undoPreview(book) }
        catch (cancel: CancellationException) { throw cancel }
        catch (_: Exception) { preview = null }
    }
    Section(tr(R.string.mt_storage))
    Small(tr(when (status) {
        LineStorage.Local -> R.string.mt_storage_local
        LineStorage.Pending -> R.string.mt_storage_pending
        LineStorage.Synced -> R.string.mt_storage_synced
        LineStorage.Conflict -> R.string.mt_storage_conflict
        LineStorage.Separate -> R.string.mt_storage_separate
    }))
    if (status == LineStorage.Local || status == LineStorage.Separate) {
        if (!confirm) TextButton(tr(R.string.mt_enroll), { confirm = true }, enabled = ready)
        else {
            Small(tr(R.string.mt_enroll_hint))
            Actions {
                TextButton(tr(R.string.trial_cancel), { confirm = false })
                Apply(R.string.mt_enroll_confirm, "time-enroll", ready) { controller.run(book) { it.enroll(book) } }
            }
        }
    }
    val before = preview
    if (before != null && status != LineStorage.Conflict) {
        if (!reverting) TextButton(tr(R.string.mt_undo), { reverting = true }, enabled = ready)
        else Column {
            Section(before.active.label())
            Small(tr(R.string.mt_undo_hint, book.lines.size, before.lines.size, book.studio.acts.size, before.studio.acts.size))
            for (line in book.lines.filter { it !in before.lines }) Small("· " + line.label())
            Actions {
                TextButton(tr(R.string.trial_cancel), { reverting = false })
                Apply(R.string.mt_undo, "time-undo", ready) { controller.run(book) { it.undo(book, before) } }
            }
        }
    }
}
