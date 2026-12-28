package com.whitemoon319.ocvault.data.time

import com.whitemoon319.ocvault.data.model.*
import kotlinx.serialization.encodeToString

/** A standalone ordinary project. Nested event IDs are local to its timeline. All database keys
 * are fresh. Do not copy grants, private knowledge, or links into the source project. */
internal fun TimePacket.singleHistory(name: String): TimePacket {
    require(name.trim().validBranchName())
    val rows = validate().source.map { it.entity() }
    val main = (readMainline(Treaty.owner,book.projectId,rows,emptySet()) as MainlineRead.Ready).axis
    val line = book.active
    val axis = line.axis(main)
    val project = Project(name=name.trim())
    val pid = project.id
    val facts = if (line == book.main) HistoryFacts.read(main,rows,emptySet()) else line.localFacts()
    val people = line.castBase(facts?.people.orEmpty())
    val places = facts?.worlds.orEmpty()
    val keys = (people.map { it.id } + places.map { it.id }).associateWith { newId() }
    val visible = axis.events.mapTo(hashSetOf()) { it.id }
    val bounds = visible + axis.pendingEvents.map { it.id }
    fun EventOrder.clean() = EventOrder(afterId?.takeIf { it in bounds },beforeId?.takeIf { it in bounds })
    val timeline = axis.copy(projectId=pid,updatedAt=nowMs(),dateRevisions=emptyList(),
        pendingEvents=axis.pendingEvents.map { it.copy(order=it.order.clean()) },
        events=axis.events.map { event ->
            val updates = event.overrides.filterKeys { it in keys }.mapKeys { keys.getValue(it.key) }
            event.copy(actorIds=event.actorIds.mapNotNull(keys::get),overrides=updates,
                causeIds=event.causeIds.filter { it in visible },orderBounds=event.orderBounds?.clean(),
                duration=event.duration?.takeUnless { it.endEventId != null && it.endEventId !in visible })
        })
    val source = buildList {
        add(SourceRow(pid,Kind.Project.wire,trialJson.encodeToString(project)))
        add(SourceRow("timeline-$pid",Kind.Timeline.wire,trialJson.encodeToString(timeline)))
        for (person in people) {
            val oc=Oc(keys.getValue(person.id),pid,person.name,person.subtitle,person.role,person.birth,person.death,person.colorArgb)
            add(SourceRow(oc.id,Kind.Oc.wire,trialJson.encodeToString(oc)))
        }
        for (place in places) {
            val world=WorldEntry(id=keys.getValue(place.id),projectId=pid,parentId=place.parentId?.let(keys::get),
                title=place.title,category=place.category,founded=place.founded,ended=place.ended)
            add(SourceRow(world.id,Kind.World.wire,trialJson.encodeToString(world)))
        }
    }.sortedBy { it.id }
    return TimePacket(source,ProjectLines.initial(pid)).validate()
}
