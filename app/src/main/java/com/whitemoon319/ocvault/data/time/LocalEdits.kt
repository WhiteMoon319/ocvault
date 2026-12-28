package com.whitemoon319.ocvault.data.time

import com.whitemoon319.ocvault.data.model.*
import kotlinx.serialization.Serializable

/** Private to one history. The frozen parent and the legacy timeline are never mutated. */
@OptIn(kotlinx.serialization.ExperimentalSerializationApi::class)
@Serializable internal data class LineEdits(
    val pending: List<PendingEvent>? = null,
    val days: List<DayOrder>? = null,
    val reigns: List<CountryReigns>? = null,
    val replacements: Map<String,TimelineEvent> = emptyMap(),
    val archived: Boolean = false,
    @kotlinx.serialization.EncodeDefault(kotlinx.serialization.EncodeDefault.Mode.NEVER)
    val reviewedParent: String? = null,
)

internal fun ProjectLine.localFacts(): HistoryFacts? = base?.facts?.let { it.copy(reigns=local.reigns ?: it.reigns) }

internal fun ProjectLines.pendingLocal(draft: PendingEvent, date: Stamp? = null): ProjectLines {
    val line = active
    require(line.base != null && line.clips.isEmpty() && draft.title.validStoryText())
    val view = line.raw(line.base.past)
    require(view.events.none { it.id == draft.id } && SceneIndex(view).problem(draft.order,date) == null)
    val kept = view.pendingEvents.filterNot { it.id == draft.id }
    val base = line.copy(local=line.local.copy(pending=if (date==null) kept+draft else kept))
    return edit(if (date == null) base else base.withEvent(null,
        TimelineEvent(draft.id,date,draft.title,orderBounds=draft.order.takeUnless { it == EventOrder() })))
}

internal fun ProjectLines.appendOnDay(after: TimelineEvent, title: String): ProjectLines {
    val line = active
    require(line.base != null && line.clips.isEmpty() && title.validStoryText())
    val view = line.raw(line.base.past)
    val day = after.stamp
    require(after in view.events && day.day > 0)
    val order = requireNotNull(DayIndex(view).groups(day))
    val insert = order.indexOfFirst { after.id in it } + 1
    require(insert > 0)
    val event = TimelineEvent(stamp=day,title=title.trim())
    val groups = order.toMutableList().apply { add(insert,listOf(event.id)) }
    val next = view.copy(events=view.events + event)
    val checked = requireNotNull(DayIndex(next).preview(day,groups))
    val lineWithDay = line.copy(added=line.added+event,local=line.local.copy(days=checked.dayOrders))
    lineWithDay.withEvent(event,event)
    return edit(lineWithDay)
}

internal fun ProjectLines.revisePeriod(table: CountryReigns, period: ReignPeriod, day: Stamp): ProjectLines {
    val line = active
    val base = requireNotNull(line.base)
    val tables = requireNotNull(line.localFacts()).reigns
    require(table in tables && period in table.periods && !period.draft)
    val prior = table.periods.singleOrNull { it.id != period.id && it.until == period.start && !it.office && !period.office }
    val updated = table.replace(period.copy(start=day,sourceId=null),prior?.id)
    val check = ReignIndex(updated,base.past.eras)
    require(check.invalid.isEmpty() && check.canSaveOver(table))
    return edit(line.copy(local=line.local.copy(reigns=tables.map { if (it == table) updated else it })))
}

internal fun ProjectLines.reviseInherited(original: TimelineEvent, next: TimelineEvent): ProjectLines {
    val line=active
    val past = requireNotNull(line.base).past
    require(line.clips.isEmpty() && original in line.raw(past).events && past.events.any { it.id == original.id })
    require(original.id == next.id && original.stamp == next.stamp && next.title.validStoryText())
    require(next.copy(title=original.title,action=original.action,note=original.note) == original)
    return edit(line.copy(local=line.local.copy(replacements=line.local.replacements + (original.id to next))))
}

internal fun ProjectLines.archiveLine(id: String, archive: Boolean): ProjectLines {
    val line = line(id)
    require(line != main && line.local.archived != archive)
    val next = at(id).edit(line.copy(local=line.local.copy(archived=archive)))
    return next.at(if (archive && selected==id) main.id else selected)
}

/** Reuse the old scene headings and dates as drafts. Never duplicate effects, knowledge or identities. */
internal fun ProjectLines.repeatFramework(axis: Timeline): ProjectLines {
    val line=active
    val prior=line(requireNotNull(line.round).parent)
    val view=line.raw(axis)
    val templates = prior.axis(axis).chronological().filter { event -> view.events.none { it.id == event.id } }
    require(templates.isNotEmpty())
    val pending=templates.map { PendingEvent(title=it.title.ifBlank { it.action.take(120) }.ifBlank { it.id }) }
    return edit(line.copy(local=line.local.copy(pending=view.pendingEvents + pending)))
}
