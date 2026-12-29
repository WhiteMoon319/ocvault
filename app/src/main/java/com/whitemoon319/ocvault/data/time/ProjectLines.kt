package com.whitemoon319.ocvault.data.time

import com.whitemoon319.ocvault.data.model.*
import kotlinx.serialization.Serializable

/** A branch keeps its inherited prefix separate from the events written after the cut.
 * The main line always uses the regular Timeline. Its entry holds only ending drafts. */
@OptIn(kotlinx.serialization.ExperimentalSerializationApi::class)
@Serializable
internal data class ProjectLine(
    val history: HistoryRef,
    val name: String = "",
    val base: ForkBase? = null,
    val originTitle: String = "",
    val added: List<TimelineEvent> = emptyList(),
    val versions: List<EndingVersion> = emptyList(),
    val round: RoundStart? = null,
    val independent: Boolean = false,
    val clips: List<CutPiece> = emptyList(),
    val revisions: List<String> = emptyList(),
    @kotlinx.serialization.EncodeDefault(kotlinx.serialization.EncodeDefault.Mode.NEVER)
    val local: LineEdits = LineEdits(),
) {
    val id get() = if (round == null) history.trackId else history.runId
    val ending get() = versions.lastOrNull()?.value
    fun axis(main: Timeline): Timeline {
        val original = raw(main)
        if (clips.isEmpty()) return original
        val frozen = clips.flatMap { it.events }.associateBy { it.id }
        return original.excluding(original.events.filter { frozen[it.id] == it }.mapTo(hashSetOf()) { it.id })
    }
    fun raw(main: Timeline): Timeline {
        require(main.projectId == history.projectId)
        val past = base?.past ?: return main
        val inherited = if (local.replacements.isEmpty()) past.events else past.events.map { local.replacements[it.id] ?: it }
        return past.copy(events = inherited + added, pendingEvents = local.pending ?: past.pendingEvents,
            dayOrders = local.days ?: past.dayOrders)
    }

    fun withEvent(original: TimelineEvent?, event: TimelineEvent?): ProjectLine {
        val fork = requireNotNull(base)
        val prefix = fork.past
        require(original == null || clips.none { clip -> clip.events.any { it.id == original.id } })
        val all = raw(prefix)
        if (original != null) require(original in added)
        val changed = requireNotNull(all.replaceWorkEvent(original, event))
        val future = changed.events.drop(prefix.events.size)
        require(changed.events.take(prefix.events.size) == all.events.take(prefix.events.size))
        val keys = changed.events.associate { it.id to requireNotNull(TimelineMath.orderKey(prefix.eras, it.stamp)) }
        val cutKey = requireNotNull(TimelineMath.orderKey(prefix.eras, fork.cut.stamp))
        for (row in future) {
            val key = keys.getValue(row.id)
            require(independent || key >= cutKey)
            val day = DayIndex(changed)
            if (changed.events.any { it.id != row.id && keys[it.id] == key }) {
                require(day.rank(row.id) != null)
                val previous = prefix.events.filter { keys[it.id] == key }
                require(previous.all { requireNotNull(day.rank(it.id)) < requireNotNull(day.rank(row.id)) })
            }
            require(row.causeIds.all { cause -> keys[cause]?.let { it < key || it == key &&
                requireNotNull(day.rank(cause)) < requireNotNull(day.rank(row.id)) } == true })
            require(row.duration?.endEventId?.let(keys::containsKey) != false)
        }
        val orders = if (original != null && event == null && local.days != null)
            all.excluding(setOf(original.id)).dayOrders else local.days
        return copy(added = future,local=local.copy(days=orders))
    }
}

/** A coarse year or month can be cut as a whole. Never invent an order for tied dates. */
internal fun Timeline.cutAt(event: TimelineEvent, before: Boolean): TimeAnchor? {
    if (events.singleOrNull { it.id == event.id } != event) return null
    val key = TimelineMath.orderKey(eras, event.stamp) ?: return null
    val point = when {
        DayIndex(this).boundary(event.stamp, event.id, before) != null -> event.id
        event.stamp.day == 0 && events.count { TimelineMath.orderKey(eras, it.stamp) == key } == 1 -> null
        else -> return null
    }
    return TimeAnchor(HistoryRef.main(projectId), event.stamp, before, point)
}

internal fun Timeline.inheritedCount(cut: TimeAnchor): Int {
    val clock = com.whitemoon319.ocvault.data.roleplay.SliceClock(this,
        com.whitemoon319.ocvault.data.roleplay.SliceAnchor(cut.stamp, cut.before, cut.occurrenceId))
    return events.count { clock.includes(it.stamp, it.id) }
}

/** Report only the cycle, without exposing any event content or recursing through untrusted input. */
internal class InheritanceCycle(val path: List<String>) : IllegalArgumentException()

private fun List<ProjectLine>.invalidParent(start: ProjectLine): Nothing {
    val byHistory = associateBy { it.history }
    require(byHistory.size == size)
    val seen = linkedMapOf<HistoryRef, Int>()
    var current = start
    while (true) {
        val index = seen[current.history]
        if (index != null) {
            val path = seen.keys.drop(index).map { byHistory.getValue(it).id }
            throw InheritanceCycle(path + path.first())
        }
        seen[current.history] = seen.size
        val parent = current.base?.cut?.history ?: break
        current = byHistory[parent] ?: break
    }
    throw IllegalArgumentException("Missing or out-of-order parent")
}

@Serializable
internal data class ProjectLines(val lines: List<ProjectLine>, val selected: String, val studio: Studio = Studio()) {
    val active get() = lines.single { it.id == selected }
    val main get() = lines.first()
    val projectId get() = main.history.projectId

    companion object {
        fun initial(pid: String): ProjectLines {
            val main = ProjectLine(HistoryRef.main(pid))
            return ProjectLines(listOf(main), main.id)
        }

        fun sample(book: TrialBook, selected: String?): ProjectLines {
            val lines = book.checked().tracks.map { story ->
                if (story == book.main) ProjectLine(story.history, versions = story.versions)
                else ProjectLine(story.history, story.name, story.base,
                    if (story.base.cut.occurrenceId == Treaty.meeting.id) Treaty.meeting.title else Treaty.letter.title,
                    versions = story.versions)
            }
            return ProjectLines(lines, lines.find { it.id == selected }?.id ?: lines.first().id).checked(Treaty.project)
        }
    }

    fun checked(pid: String): ProjectLines {
        val root = HistoryRef.main(pid)
        require(main.history == root && main.name.isEmpty() && main.base == null && main.added.isEmpty())
        val ids = mutableSetOf<String>()
        val names = mutableSetOf<String>()
        val rounds = mutableSetOf<Pair<String, Int>>()
        val parents = mutableMapOf<HistoryRef, ProjectLine>()
        require(!main.independent && main.round == null && main.local == LineEdits())
        for (line in lines) {
            require(ids.add(line.id) && line.history.projectId == pid && line.id != "#index")
            require(rounds.add(line.history.trackId to (line.round?.number ?: 1)))
            require(line.revisions.distinct().size == line.revisions.size)
            require(line.clips.map { it.id }.distinct().size == line.clips.size)
            if (line.round == null) require(line.history == root.copy(trackId = line.id))
            else {
                val parent = parents[line.base?.cut?.history] ?: lines.invalidParent(line)
                require(parent.id == line.round.parent)
                require(line.history.trackId == parent.history.trackId && line.history.runId != root.runId)
                require(!line.independent && line.round.number > (parent.round?.number ?: 1) && line.base?.cut?.history == parent.history)
                require(!line.round.exited || line.round.looping)
                require(line.round.trigger.id.isNotBlank() && line.round.exitRule.length <= 300)
                require(line.round.kept.distinctBy { it.person to it.key }.size == line.round.kept.size)
                require(line.round.kept.all { it.person.isNotBlank() && it.event.isNotBlank() && it.key in setOf("role","name","subtitle") })
                require(line.round.memories.all { (who, text) -> who.isNotBlank() && text.validStoryText() && text.length <= 2000 })
            }
            val removed = line.clips.flatMap { it.events }.map { it.id }
            require(removed.distinct().size == removed.size && line.clips.all { it.events.isNotEmpty() && ids.add(it.id) })
            if (line != main) {
                val base = requireNotNull(line.base)
                // Parents always precede children. A self-reference or a cycle cannot be reconstructed.
                if (base.cut.history !in parents) lines.invalidParent(line)
                require(base.past.projectId == pid)
                line.localFacts()?.checked(pid)
                for (boundary in base.carries) {
                    require(boundary.after == null || base.past.events.any { it.id == boundary.after })
                    require(boundary.fields.isNotEmpty() && boundary.fields.all {
                        it.person.isNotBlank() && it.event.isNotBlank() && it.key in setOf("name", "role", "subtitle")
                    })
                }
                require(line.local.replacements.all { (id,e) -> id==e.id && base.past.events.any { it.id == id && it.stamp == e.stamp } })
                line.local.pending?.let { draft ->
                    val used = (base.past.events + line.added).mapTo(hashSetOf()) { it.id }
                    require(draft.all { it.id.isNotBlank() && used.add(it.id) })
                }
                line.local.days?.let { days ->
                    val order = DayIndex(line.raw(base.past))
                    require(days.all { order.groups(it.day) == it.groups })
                }
                if (line.independent) require(base.cut.history == root && base.past.events.isEmpty() && base.people.isEmpty())
                if (line.round == null) require(line.name.validBranchName() && names.add(line.name.lowercase()))
                else require(line.name == lines.first { it.id == line.history.trackId }.name)
                val events = base.past.events + line.added
                require(events.map { it.id }.toSet().size == events.size)
            }
            require(parents.put(line.history, line) == null)
            var prev: String? = null
            for (v in line.versions) {
                require(ids.add(v.id) && v.previous == prev && v.value.text.validStoryText() && v.value.text.length <= 12000)
                prev = v.id
            }
        }
        require(lines.any { it.id == selected })
        studio.validate(this)
        return this
    }

    fun accepts(name: String) = name.trim().validBranchName() && lines.none { it.name.equals(name.trim(), true) }
    fun branch(base: ForkBase, title: String, name: String): ProjectLines {
        require(base.cut.history == active.history && accepts(name))
        val next = ProjectLine(main.history.copy(trackId = newId()), name.trim(), base, title)
        return copy(lines = lines + next, selected = next.id).checked(projectId)
    }
    fun edit(next: ProjectLine): ProjectLines {
        require(next.history == active.history && next.base == active.base)
        return copy(lines = lines.map { if (it.id == selected) next else it }).checked(projectId)
    }
    fun write(value: Outcome): ProjectLines {
        if (active.ending == value) return this
        val v = EndingVersion(newId(), active.versions.lastOrNull()?.id, value)
        return edit(active.copy(versions = active.versions + v))
    }
}

/** Offer the day after the latest event. A year/month-only date keeps its original precision. */
internal fun ProjectLine.nextStamp(): Stamp {
    val fork = requireNotNull(base)
    val eras = fork.past.eras
    val last = (added.map { it.stamp } + fork.cut.stamp).maxBy { TimelineMath.orderKey(eras, it) ?: Long.MIN_VALUE }
    if (added.isEmpty() && fork.cut.before && fork.past.events.none {
            TimelineMath.orderKey(eras, it.stamp) == TimelineMath.orderKey(eras, last)
        }) return last
    val days = when (last.month) { 2 -> 28; 4, 6, 9, 11 -> 30; else -> 31 }
    return when {
        last.day in 1 until days -> last.copy(day = last.day + 1)
        last.month in 1..11 -> last.copy(month = last.month + 1, day = last.day.coerceAtMost(1))
        else -> last.copy(year = if (last.year == -1L) 1 else last.year + 1,
            month = last.month.coerceAtMost(1), day = last.day.coerceAtMost(1))
    }
}
