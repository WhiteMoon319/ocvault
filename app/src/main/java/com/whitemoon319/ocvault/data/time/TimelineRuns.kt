package com.whitemoon319.ocvault.data.time

import com.whitemoon319.ocvault.data.model.*
import kotlinx.serialization.Serializable

@Serializable internal data class CarriedField(val person: String, val key: String, val value: String, val event: String)

@OptIn(kotlinx.serialization.ExperimentalSerializationApi::class)
@Serializable
internal data class RoundStart(
    val parent: String, val number: Int, val trigger: TimelineEvent,
    val memories: Map<String, String>, val looping: Boolean, val exitRule: String, val exited: Boolean = false,
    @kotlinx.serialization.EncodeDefault(kotlinx.serialization.EncodeDefault.Mode.NEVER)
    val kept: List<CarriedField> = emptyList(),
)

@OptIn(kotlinx.serialization.ExperimentalSerializationApi::class)
@Serializable
internal data class CutPiece(val id: String, val events: List<TimelineEvent>, val references: List<String>,
    @kotlinx.serialization.EncodeDefault(kotlinx.serialization.EncodeDefault.Mode.NEVER)
    val placed: List<TimelineEvent> = emptyList(),
    @kotlinx.serialization.EncodeDefault(kotlinx.serialization.EncodeDefault.Mode.NEVER)
    val followed: Set<String> = emptySet(),
    @kotlinx.serialization.EncodeDefault(kotlinx.serialization.EncodeDefault.Mode.NEVER)
    val routes: List<ClipRoute> = emptyList())

internal fun Timeline.excluding(ids: Set<String>): Timeline {
    if (ids.isEmpty()) return this
    return copy(events = events.filterNot { it.id in ids }.map { e ->
        if (e.duration?.endEventId in ids) e.copy(duration = EventDuration()) else e
    }, dayOrders = dayOrders.mapNotNull { order ->
        val groups = order.groups.map { it - ids }.filter { it.isNotEmpty() }
        if (groups.isEmpty()) null else order.copy(groups = groups)
    }, dateRevisions = emptyList())
}

internal fun ProjectLines.line(id: String) = lines.single { it.id == id }
internal fun ProjectLines.byHistory(history: HistoryRef) = lines.single { it.history == history }
internal fun ProjectLines.latest(includeArchived: Boolean = false) = lines.groupBy { it.history.trackId }.values
    .map { it.last() }.filter { includeArchived || !it.local.archived }
internal fun ProjectLines.at(id: String) = copy(selected = line(id).id)

internal fun ProjectLines.parallel(axis: Timeline, name: String): ProjectLines {
    require(axis.projectId == projectId && accepts(name))
    val root = main.history
    val start = TimeAnchor(root, Stamp(axis.eras.first().id, 1), before = true)
    val line = ProjectLine(root.copy(trackId = newId()), name.trim(),
        ForkBase(start, Timeline(projectId, axis.eras, updatedAt = 0), emptyMap()), independent = true)
    return copy(lines = lines + line, selected = line.id).checked(projectId)
}

/** A reset takes an immutable prefix, never the other lines' current clocks or future facts. */
internal fun ProjectLines.rewind(mainAxis: Timeline, start: TimelineEvent, trigger: TimelineEvent,
    before: Boolean, memories: Map<String, String>, repeat: Boolean, rule: String): ProjectLines {
    val axis = active.axis(mainAxis)
    val cut = requireNotNull(axis.cutAt(start, before))
    val ordered = axis.chronological()
    require(trigger in ordered && ordered.indexOf(start) <= ordered.indexOf(trigger))
    val prefix = requireNotNull(MainlineRead.Ready(axis, null, emptyList(), emptySet()).frozenPast(cut))
    require(trigger !in prefix.events && prefix.events.none { it.id == trigger.id })
    require(rule.length <= 300)
    val index = lines.count { it.history.trackId == active.history.trackId } + 1
    val history = active.history.copy(runId = newId())
    val next = ProjectLine(history, active.name, ForkBase(cut.copy(history = active.history),
        prefix, emptyMap(), start.id, carries = active.freezeIdentities(prefix)), start.title,
        round = RoundStart(selected, index, trigger, memories, repeat, rule.trim()))
    val now = studio.tick(selected)
    val updated = studio.beginRun(next, now)
    return copy(lines = lines + next, selected = next.id, studio = updated).checked(projectId)
}

internal fun ProjectLines.exitLoop(): ProjectLines {
    val state = requireNotNull(active.round)
    require(state.looping && !state.exited)
    return edit(active.copy(round = state.copy(exited = true)))
}

internal fun ProjectLines.clip(mainAxis: Timeline, ids: Set<String>, refs: List<String>): ProjectLines {
    val selectedEvents = active.axis(mainAxis).chronological().filter { it.id in ids }
    require(ids.isNotEmpty() && selectedEvents.size == ids.size)
    require(studio.transfers.none { (key, target) ->
        target == selected && line(key.substringBefore('/')).clips.single { it.id == key.substringAfter('/') }
            .events.any { it.id in ids }
    })
    val piece = CutPiece(newId(), selectedEvents, refs.distinct())
    return edit(active.copy(clips = active.clips + piece))
}

internal fun ProjectLines.restorePiece(mainAxis: Timeline, clip: CutPiece): ProjectLines {
    require(clip in active.clips)
    val original = active.raw(mainAxis)
    if (!clip.events.all { it in original.events }) throw TrialConflict()
    val key = "$selected/${clip.id}"
    val target = studio.transfers[key]
    val base = if (target == null) this else {
        val prior = line(target)
        val remove = clip.events.map { it.id }.toSet()
        val installed = clip.placed.ifEmpty { clip.events }
        require(prior.added.containsAll(installed))
        val remaining = prior.copy(added = prior.added - installed.toSet())
        require(remaining.added.none { e -> e.causeIds.any { it in remove } || e.duration?.endEventId in remove ||
            e.orderBounds?.afterId in remove || e.orderBounds?.beforeId in remove })
        require(studio.acts.none { it.at?.line == target && it.at.event.id in remove })
        fun back(id: String, point: Focus): Focus {
            if (point.line != target || point.event !in installed) return point
            require(id in clip.followed)
            return Focus(selected, clip.events.single { it.id == point.event.id })
        }
        copy(lines = lines.map { if (it.id == target) remaining else it },
            studio = studio.copy(transfers = studio.transfers - key,
                causes = studio.causes.map { it.copy(from=back(it.id+"/from",it.from),to=back(it.id+"/to",it.to)) },
                scenes = studio.scenes.map { it.copy(at = back(it.id,it.at)) },
                links = studio.links.map { it.copy(from = back(it.id,it.from),to = back(it.id,it.to)) }))
    }
    return base.edit(active.copy(clips = active.clips - clip))
}

/** Copy only self-contained dependencies. The source clip and its original references stay available. */
internal fun ProjectLines.attach(clip: CutPiece, targetId: String, move: Boolean,
    dates: Map<String, Stamp> = emptyMap(), follow: Boolean = false,
    choices: Map<String,ClipChoice> = emptyMap(), reconnect: Map<String,String> = emptyMap()): ProjectLines {
    require(clip in active.clips && targetId != selected && targetId != main.id)
    var target = line(targetId)
    require("$selected/${clip.id}" !in studio.transfers)
    val ids = clip.events.associate { it.id to if (move) it.id else newId() }
    require(target.base != null && target.clips.none { item -> item.events.any { it.id in ids.values } })
    val prior = target.axis(requireNotNull(target.base).past)
    val available = prior.events.map { it.id }.toSet()
    val source = selected
    require(dates.keys.all { it in ids })
    val cast = target.base.facts?.people?.map { it.id }?.toSet()
    val external = clip.outside()
    require(reconnect.all { (key,value) -> key in external && value in available })
    val pending = external.filter { choices["external/$it"] == ClipChoice.Pending }.toSet()
    require(move || pending.isEmpty())
    fun remap(id: String): String? = if (id in pending) null else ids[id] ?: reconnect[id] ?: id.takeIf { it in available } ?: throw TrialConflict()
    // Validate the complete copy after remapping internal links, including forward duration references.
    val additions = clip.events.map { event ->
        val duration = event.duration
        if (cast != null) require(event.actorIds.all { it in cast })
        val date = dates[event.id] ?: event.stamp
        require(date.reignRange(prior.eras) != null)
        event.copy(id = ids.getValue(event.id), stamp = date, causeIds = event.causeIds.mapNotNull(::remap).distinct(),
            duration = duration?.takeUnless { it.endEventId in pending }?.copy(endEventId = duration.endEventId?.let(::remap)),
            orderBounds = event.orderBounds?.let { EventOrder(it.afterId?.let(::remap), it.beforeId?.let(::remap)) })
    }
    require(additions.none { it.id in available })
    target = target.copy(added = target.added + additions)
    for (e in additions) {
        require(e.stamp.eraId.isBlank() || prior.eras.any { it.id == e.stamp.eraId })
        target.withEvent(e, e)
    }
    val byOld = clip.events.zip(additions).associate { it.first.id to it.second }
    val routes = if (!move) emptyList() else clipRoutes(clip).map { route ->
        val choice = choices[route.key] ?: if (follow) ClipChoice.Follow else ClipChoice.Keep
        route.copy(choice=choice,destination=if (choice == ClipChoice.Follow) Focus(targetId,byOld.getValue(route.event)) else null)
    } + pending.map { ClipRoute("external/$it",it,it,ClipChoice.Pending) }
    require(choices.keys.all { key -> key.removePrefix("external/") in external || routes.any { it.key == key } })
    val followIds = routes.filter { it.choice == ClipChoice.Follow }.mapTo(hashSetOf()) { it.key }
    val prepared = if (move && (additions != clip.events || routes.isNotEmpty())) edit(active.copy(clips = active.clips.map {
        if (it == clip) clip.copy(placed = additions, followed = followIds, routes=routes) else it
    })) else this
    val moved = prepared.at(targetId).edit(target)
    fun mapped(key: String, point: Focus): Focus = if (key in followIds && point.line == source && point.event in clip.events)
        Focus(targetId,byOld.getValue(point.event.id)) else point
    return if (!move) moved else moved.copy(studio = moved.studio.copy(
        scenes = studio.scenes.map { it.copy(at = mapped(it.id,it.at)) },
        links = studio.links.map { it.copy(from = mapped(it.id,it.from), to = mapped(it.id,it.to)) },
        causes = studio.causes.map { it.copy(from=mapped(it.id+"/from",it.from),to=mapped(it.id+"/to",it.to)) },
        transfers = moved.studio.transfers + ("$source/${clip.id}" to targetId))).checked(projectId)
}

/** Changes on different tracks can be exchanged independently. An edit has a unique ancestry. */
internal fun ProjectLines.recordEdit(prior: ProjectLines): ProjectLines {
    val previous = prior.lines.associateBy { it.id }
    val updated = lines.map { next ->
        val old = previous[next.id]
        if (old == next) next else next.copy(revisions = old?.revisions.orEmpty() + newId())
    }
    return copy(lines = updated, studio = if (studio == prior.studio) studio
        else studio.copy(revisions = prior.studio.revisions + newId()))
}

/** A preview is ephemeral. A new run never changes earlier bodies, scenes or clock readings. */
@Serializable internal data class RoundDraft(val start: TimelineEvent, val trigger: TimelineEvent, val before: Boolean,
    val memories: Map<String, String>, val looping: Boolean, val rule: String,
    val decisions: Map<BodyRef, CrossingChoice> = emptyMap(), val kept: List<CarriedField> = emptyList(),
    val byCrossing: Map<CrossingId, CrossingChoice> = emptyMap()) {
    /** V1 drafts were keyed by host. Only reuse an unambiguous decision. */
    fun choicesFor(rows: List<RunCrossing>): Map<CrossingId,CrossingChoice> {
        val counts = rows.groupingBy { it.host }.eachCount()
        return rows.mapNotNull { row ->
            val legacy = decisions[row.host]?.takeIf { counts[row.host] == 1 }
            (byCrossing[row.key] ?: legacy)?.let { row.key to it }
        }.toMap()
    }
}

/** Only explicitly authored, public identity changes between the boundary and trigger are offered. */
internal fun ProjectLine.carryOptions(axis: Timeline, start: TimelineEvent, trigger: TimelineEvent, before: Boolean): List<CarriedField> {
    val ordered = axis(axis).chronological()
    val from = ordered.indexOf(start)
    val to = ordered.indexOf(trigger)
    if (from < 0 || to < from) return emptyList()
    val fields = linkedMapOf<Pair<String,String>,CarriedField>()
    for (e in ordered.subList(if (before) from else from+1,to+1)) for ((id,values) in e.overrides) {
        for ((key,value) in values) if (key in setOf("role","name","subtitle"))
            fields[id to key] = CarriedField(id,key,value,e.id)
    }
    return fields.values.toList()
}

internal data class RoundPreview(val book: ProjectLines, val main: Timeline, val draft: RoundDraft,
    val source: HistoryFacts?, val retained: Int, val crossing: Int, val participants: Map<String, String>)

internal fun ProjectLines.previewRound(mainAxis: Timeline, facts: HistoryFacts?, draft: RoundDraft): RoundPreview {
    val (start, trigger, before, memories, loop, rule) = draft
    require(!loop || rule.isNotBlank())
    require(staleActs(mainAxis).isEmpty())
    val round = beginReviewedRound(mainAxis, draft)
    val base = requireNotNull(round.active.base)
    val atCut = resolveAt(mainAxis, base.cut, facts)
    val participants = atCut.facts.people.associate { it.id to it.name }
    require(memories.keys.all { it in participants } && draft.kept.all { it.person in participants })
    val frame = studio.replay(this)
    val crossing = frame.bodies().count { body ->
        val state = frame[body]
        val local = body.history == active.history
        val here = frame.location(body) == active.history
        local != here || (state.observers + listOfNotNull(state.controller)).any { (it.origin.history == active.history) != here }
    }
    return RoundPreview(this, mainAxis, draft.copy(memories = memories.toMap()), facts, base.past.events.size, crossing, participants)
}


/** Preserve the original events on a separate repair line before releasing a stale mainline cut. */
internal fun ProjectLines.recoverChanged(axis: Timeline, piece: CutPiece, label: String): ProjectLines {
    require(active == main && piece in active.clips && accepts(label))
    require(piece.events.any { it !in axis.events })
    val archived = piece.events.associateBy { it.id }
    val repaired = axis.copy(events = axis.events.filterNot { it.id in archived } + piece.events,
        dayOrders = axis.dayOrders.filterNot { day -> day.groups.flatten().any { it in archived } },
        dateRevisions = emptyList(), updatedAt = 0)
    val event = piece.events.last()
    require(repaired.events.all { it.stamp.reignRange(axis.eras) != null })
    val restored = restorePiece(repaired, piece)
    val cut = TimeAnchor(main.history,event.stamp)
    return restored.branch(ForkBase(cut, repaired, emptyMap()),event.title,label)
}
