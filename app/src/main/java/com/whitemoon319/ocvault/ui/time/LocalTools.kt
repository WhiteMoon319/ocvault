package com.whitemoon319.ocvault.ui.time

import androidx.compose.runtime.*
import com.whitemoon319.ocvault.R
import com.whitemoon319.ocvault.data.model.*
import com.whitemoon319.ocvault.data.time.*
import com.whitemoon319.ocvault.ui.design.*
import com.whitemoon319.ocvault.ui.text.tr
import com.whitemoon319.ocvault.ui.timeline.StampField
import com.whitemoon319.ocvault.ui.timeline.stampText

@Composable internal fun LocalTools(c: DeskContext) {
    val book = c.book
    val line = book.active
    Small(tr(R.string.mt_archive_warn))
    for (other in book.lines.drop(1)) key(other.id) {
        val action = tr(if (other.local.archived) R.string.mt_unarchive else R.string.mt_archive)
        var confirm by remember(other) { mutableStateOf(false) }
        if (!confirm) TextButton(other.label()+" · "+action, {
            if (other.local.archived) c.commit { book.archiveLine(other.id,false) } else confirm=true
        }, enabled=!c.busy) else {
            val references=book.studio.links.count { it.from.line==other.id || it.to.line==other.id } +
                book.studio.scenes.count { it.at.line==other.id } + book.lines.count { it.base?.cut?.history==other.history }
            Small(other.label()+" · "+tr(R.string.mt_archive_impact,references))
            Actions {
                TextButton(tr(R.string.label_cancel),{confirm=false})
                TextButton(action,{ c.commit { book.archiveLine(other.id,true) } },enabled=!c.busy)
            }
        }
    }
    val base = line.base ?: return Small(tr(R.string.mt_first))
    if (line.clips.isNotEmpty()) return Small(tr(R.string.mt_cut_note))
    Small(tr(R.string.mt_local_only))
    val axis = line.axis(c.main)
    fun attempt(op: () -> ProjectLines) = runCatching(op).getOrNull()
    if (line.round != null) {
        val copy = remember(book,c.main) { attempt { book.repeatFramework(c.main) } }
        if (copy != null) Apply(R.string.mt_use_framework,"reuse-round",!c.busy) { c.commit { copy } }
    }
    Section(tr(R.string.plan_pending))
    var text by remember(line.id,axis.pendingEvents.size) { mutableStateOf("") }
    Input(text,tr(R.string.plan_title),"local-pending") { text=it }
    var after by remember(line.id,axis.pendingEvents.size) { mutableStateOf<TimelineEvent?>(null) }
    var before by remember(line.id,axis.pendingEvents.size) { mutableStateOf<TimelineEvent?>(null) }
    var bounds by remember(line.id) { mutableStateOf(false) }
    Pick(tr(R.string.mt_bounds),bounds,"pending-bounds") { bounds=!bounds }
    if (bounds) {
        Small(tr(R.string.mt_after))
        EventPicks(line,c.main,after,"draft-after") { after=it.takeUnless { it==after } }
        Small(tr(R.string.mt_before))
        EventPicks(line,c.main,before,"draft-before") { before=it.takeUnless { it==before } }
    }
    val order=if (bounds) EventOrder(after?.id,before?.id) else EventOrder()
    val valid=SceneIndex(axis).problem(order)==null
    if (!valid) Small(tr(R.string.mt_invalid_edit))
    Apply(R.string.mt_local_pending,"save-pending",valid && text.isNotBlank() && !c.busy) {
        val draft=PendingEvent(title=text.trim(),order=order)
        c.commit { book.pendingLocal(draft) }
    }
    for (draft in axis.pendingEvents) key(draft.id) {
        var stamp by remember { mutableStateOf<Stamp?>(null) }
        StampField(draft.title,stamp,axis.eras) { stamp=it }
        if (stamp != null) {
            val checked = remember(book,draft,stamp) { attempt { book.pendingLocal(draft,stamp) } }
            if (checked == null) Small(tr(R.string.mt_invalid_edit))
            else Apply(R.string.mt_commit_pending,"promote-${draft.id}",!c.busy) { c.commit { checked } }
        }
    }
    for (table in line.localFacts()?.reigns.orEmpty()) for (period in table.periods.filterNot { it.draft }) key(table.id,period.id) {
        var date by remember(period) { mutableStateOf<Stamp?>(period.start) }
        StampField(period.name,date,axis.eras) { date=it }
        if (date != null && date != period.start) {
            val check = remember(book,date) { attempt { book.revisePeriod(table,period,requireNotNull(date)) } }
            Small(stampText(axis.eras,period.start)+" → "+stampText(axis.eras,requireNotNull(date)))
            if (check==null) Small(tr(R.string.mt_invalid_edit))
            else Apply(R.string.mt_local_reign,"reign-${period.id}",!c.busy) { c.commit { check } }
        }
    }
    var selected by remember(line) { mutableStateOf(c.event) }
    EventPicks(line,c.main,selected,"local-event") { selected=it }
    val event = selected ?: return
    if (event.stamp.day > 0) {
        var name by remember(event) { mutableStateOf("") }
        Input(name,tr(R.string.mt_after_event),"same-day") { name=it }
        val proposal = remember(book,event,name) { if (name.isBlank()) null else attempt { book.appendOnDay(event,name) } }
        if (name.isNotBlank() && proposal == null) Small(tr(R.string.mt_invalid_edit))
        Apply(R.string.mt_after_event,"append-same-day",!c.busy && proposal != null) { if (proposal!=null) c.commit { proposal } }
    }
    if (base.past.events.any { it.id==event.id }) {
        var title by remember(event) { mutableStateOf(event.title) }
        var action by remember(event) { mutableStateOf(event.action) }
        var note by remember(event) { mutableStateOf(event.note) }
        Section(tr(R.string.mt_local_edit))
        Input(title,tr(R.string.plan_title),"local-title") { title=it }
        Input(action,tr(R.string.mt_act),"local-action") { action=it }
        Input(note,tr(R.string.mt_note),"local-note") { note=it }
        val next=event.copy(title=title,action=action,note=note)
        Apply(R.string.mt_local_edit,"edit-inherited",!c.busy && next!=event && title.isNotBlank()) {
            c.commit { book.reviseInherited(event,next) }
        }
    }
}
