package com.whitemoon319.ocvault.data.time

import com.whitemoon319.ocvault.data.model.*
import kotlinx.serialization.Serializable

@Serializable internal enum class ClipChoice { Keep, Follow, Pending }
@Serializable internal data class ClipRoute(val key: String, val label: String, val event: String, val choice: ClipChoice,
    val destination: Focus? = null)

/** Never rewrite an archived transcript or an authorization. Such links use a separate navigation
 * destination; editable scene, meeting and story-cause endpoints are actually moved. */
internal fun ProjectLines.clipRoutes(clip: CutPiece): List<ClipRoute> = buildList {
    fun ref(id: String, title: String, point: Focus?) {
        if (point != null && point.line == selected && point.event in clip.events)
            add(ClipRoute(id,title,point.event.id,ClipChoice.Keep))
    }
    for (row in studio.scenes) ref(row.id,row.title,row.at)
    for (row in studio.links) { ref(row.id,row.caption,row.from); ref(row.id,row.caption,row.to) }
    for (row in studio.causes) {
        ref(row.id + "/from",row.text.take(80),row.from)
        ref(row.id + "/to",row.text.take(80),row.to)
    }
    for (row in studio.chats) ref("chat/"+row.room.id,row.room.title,row.at)
    for (row in studio.direct) ref("direct/"+row.id,row.name,row.at)
    for (row in studio.acts) {
        ref("action/"+row.id,row.note.ifBlank { row.body.id },row.at)
        ref("arrival/"+row.id,row.arrival?.publicName.orEmpty(),row.arrival?.point)
    }
    for ((i,node) in studio.nodes.withIndex()) for (point in node.events)
        ref("node/$i",node.label.ifBlank { point.event.title },point)
    for (lane in lanesHere()) for (event in clip.events) if (event.id in lane.occurrenceIds)
        ref("lane/${lane.id}/${event.id}",lane.label,Focus(selected,event))
    for ((i,label) in clip.references.withIndex()) if (none { it.label == label })
        add(ClipRoute("source/$i",label,clip.events.first().id,ClipChoice.Keep))
}

internal fun CutPiece.outside(): Set<String> {
    val inner = events.mapTo(hashSetOf()) { it.id }
    return events.flatMap { e -> e.causeIds + listOfNotNull(e.duration?.endEventId,e.orderBounds?.afterId,e.orderBounds?.beforeId) }
        .filterNot { it in inner }.toSet()
}

/** Reconnect a single deferred external dependency. Validate the complete placed interval before
 * replacing either endpoint. A later edit at the destination makes the old preview unusable. */
internal fun ProjectLines.reconnect(clip: CutPiece, key: String, to: TimelineEvent): ProjectLines {
    require(clip in active.clips)
    val targetId = studio.transfers.getValue("$selected/${clip.id}")
    val target = line(targetId)
    val view = target.axis(requireNotNull(target.base).past)
    val installed = clip.placed.ifEmpty { clip.events }
    require(to in view.events && to !in installed && target.added.containsAll(installed))
    val prior = clip.routes.single { it.key == key && it.choice == ClipChoice.Pending }
    val dest = Focus(targetId,to)
    val routes = clip.routes.map { if (it == prior) it.copy(choice=ClipChoice.Follow,destination=dest) else it }
    val dependency = key.removePrefix("external/")
    val placed = if (!key.startsWith("external/")) installed else installed.map { event ->
        val original = clip.events.single { it.id == event.id }
        event.copy(causeIds=if (dependency in original.causeIds) (event.causeIds + to.id).distinct() else event.causeIds,
            duration=if (original.duration?.endEventId == dependency) original.duration.copy(endEventId=to.id) else event.duration,
            orderBounds=event.orderBounds?.let { order -> order.copy(
                afterId=if (original.orderBounds?.afterId == dependency) to.id else order.afterId,
                beforeId=if (original.orderBounds?.beforeId == dependency) to.id else order.beforeId) })
    }
    val nextTarget = target.copy(added=target.added.map { e -> placed.find { it.id == e.id } ?: e })
    for (row in placed) nextTarget.withEvent(row,row)
    fun refreshed(point: Focus) = if (point.line == targetId && point.event in installed)
        point.copy(event=placed.single { it.id == point.event.id }) else point
    val revised = clip.copy(routes=routes.map { it.copy(destination=it.destination?.let(::refreshed)) },placed=placed)
    val nextSource = active.copy(clips=active.clips.map { if (it == clip) revised else it })
    fun bind(id: String, point: Focus) = if (id == key && point.line == selected && point.event.id == prior.event) dest else refreshed(point)
    return copy(lines=lines.map { when(it.id) { selected -> nextSource; targetId -> nextTarget; else -> it } },
        studio=studio.copy(scenes=studio.scenes.map { it.copy(at=bind(it.id,it.at)) },
            links=studio.links.map { it.copy(from=bind(it.id,it.from),to=bind(it.id,it.to)) },
            causes=studio.causes.map { it.copy(from=bind(it.id+"/from",it.from),to=bind(it.id+"/to",it.to)) }))
        .checked(projectId)
}
