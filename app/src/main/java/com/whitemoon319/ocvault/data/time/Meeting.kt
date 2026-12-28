package com.whitemoon319.ocvault.data.time

import com.whitemoon319.ocvault.data.model.*
import com.whitemoon319.ocvault.data.roleplay.*
import kotlinx.serialization.Serializable

/** The author chooses which words become public. Never copy a biography or chat to a viewer. */
@Serializable internal data class Projection(val range: List<TimelineEvent> = emptyList(),
    val subject: String? = null, val identity: String = "", val expires: TimelineEvent? = null,
    val learned: Map<String, TimelineEvent> = emptyMap(), val parent: String? = null)

@Serializable internal data class Consequence(val person: String, val fact: String = "", val peer: String? = null,
    val relation: String = "", val address: String = "") {
    fun check() {
        require(person.isNotBlank() && fact.length <= 2000 && address.length <= 100 && relation.length <= 100)
        require(peer == null && relation.isEmpty() || peer != null && peer != person && relation.isNotBlank())
    }
}

internal fun Encounter.isCurrent(book: ProjectLines, main: Timeline): Boolean {
    var link = this
    val visited = hashSetOf<String>()
    while (true) {
        if (!visited.add(link.id) || !link.from.current(book,main) || !link.to.current(book,main)) return false
        val extra = link.image ?: return true
        val events = book.line(link.from.line).axis(main).chronological()
        if (extra.range.isNotEmpty()) {
            val i = events.indexOf(extra.range.first())
            if (i < 0 || events.drop(i).take(extra.range.size) != extra.range) return false
        }
        val target = book.line(link.to.line).axis(main).chronological()
        if (extra.expires != null && target.indexOf(extra.expires) <= target.indexOf(link.to.event)) return false
        val parentId = extra.parent ?: return true
        val prior = book.studio.links.singleOrNull { it.id == parentId } ?: return false
        if (!prior.projection || prior.to != link.from || !prior.viewers.containsAll(link.viewers) ||
            prior.caption != link.caption || prior.image?.expires != null) return false
        link = prior
    }
}

internal fun Encounter.shownAt(book: ProjectLines, main: Timeline, at: Focus, person: String): String? {
    if (!projection || person !in viewers || to.line != at.line || !isCurrent(book, main)) return null
    val events = book.line(to.line).axis(main).chronological()
    val index = events.indexOf(at.event)
    if (index < events.indexOf(to.event)) return null
    if (image?.expires?.let { index >= events.indexOf(it) } == true) return null
    return caption
}

internal fun ProjectLines.reviseLink(axis: Timeline, old: Encounter?, value: Encounter?): ProjectLines {
    require(old != null || value != null)
    if (old != null) require(old in studio.links && selected in listOf(old.from.line,old.to.line))
    if (value != null) {
        require(value.id == (old?.id ?: value.id) && value.isCurrent(this,axis))
        require(value.from.line == selected || old?.to?.line == selected)
    }
    val items = if (old == null) studio.links + requireNotNull(value) else studio.links.mapNotNull { if (it == old) value else it }
    return copy(studio = studio.copy(links = items)).checked(projectId)
}

/** Acknowledging a projection creates local author-visible knowledge only at the chosen event.
 * It never creates a grant, a real-body operation or an entry in the original archive. */
internal fun ProjectLines.learnImage(axis: Timeline, link: Encounter, who: String, at: Focus): ProjectLines {
    require(selected == link.to.line && link.shownAt(this,axis,at,who) != null)
    val image = link.image ?: Projection()
    return reviseLink(axis,link,link.copy(image = image.copy(learned = image.learned + (who to at.event))))
}

internal fun ProjectLines.withConsequences(mainAxis: Timeline, visible: List<TimelineEvent>, facts: HistoryFacts): HistoryFacts {
    if (studio.links.isEmpty()) return facts
    val cast = facts.people.associateBy { it.id }
    val positions = visible.withIndex().associate { it.value.id to it.index }
    val notes = facts.notes.toMutableList()
    val relations = facts.relations.toMutableList()
    val titles = mutableMapOf<String,String>()
    for (item in studio.links.filter { selected == it.from.line || selected == it.to.line }
        .sortedBy { positions[(if (selected == it.from.line) it.from else it.to).event.id] ?: Int.MAX_VALUE }) {
        val left = selected == item.from.line
        val at = if (left) item.from else item.to
        if (at.event !in visible || !item.isCurrent(this,mainAxis)) continue
        if (item.projection) {
            val image = item.image ?: continue
            if (left || image.expires in visible) continue
            for ((id, learned) in image.learned) {
                if (id !in cast || learned !in visible || item.shownAt(this,mainAxis,Focus(selected,learned),id) == null) continue
                notes += KnowledgeNote("${item.id}-$id",projectId,id,Perspective(item.caption,learned.stamp,
                    eventId=learned.id,eventDigest=learned.digest()))
            }
        } else {
            val effect = (if (left) item.sourceEffect else item.targetEffect) ?: continue
            if (effect.person !in cast) continue
            if (effect.fact.isNotBlank()) notes += KnowledgeNote("meet-${item.id}",projectId,effect.person,
                Perspective(effect.fact,at.event.stamp,eventId=at.event.id,eventDigest=at.event.digest()))
            val other = effect.peer
            if (other != null && other in cast) relations += Relation("meet-${item.id}",projectId,effect.person,other,
                type=effect.relation,startEventId=at.event.id,updatedAt=0)
            if (effect.address.isNotBlank()) titles[effect.person] = effect.address
        }
    }
    return facts.copy(notes=notes,relations=relations,people=facts.people.map { p -> titles[p.id]?.let { p.copy(subtitle=it) } ?: p })
}

internal fun ProjectLines.reviseScene(main: Timeline, old: LineScene, next: LineScene?): ProjectLines {
    require(old in studio.scenes)
    if (next != null) require(next.id == old.id && next.article == old.article && next.at.current(this,main))
    return copy(studio = studio.copy(scenes=studio.scenes.mapNotNull { if (it == old) next else it })).checked(projectId)
}

/** Check both endpoints using the transaction's own roster. A moved or retimed link cannot
 * grant access to an identity missing from the destination. */
internal fun ProjectLines.checkMeeting(axis: Timeline, live: List<Oc>, link: Encounter) {
    require(link.isCurrent(this,axis))
    fun people(point: Focus) = localNames(axis,line(point.line),point.event,live).keys
    val left = people(link.from)
    val right = people(link.to)
    require(right.containsAll(link.viewers))
    link.image?.let { image ->
        require(image.subject == null || image.subject in left)
        for ((who,event) in image.learned) {
            val point = Focus(link.to.line,event)
            require(link.shownAt(this,axis,point,who) != null && who in people(point))
        }
    }
    link.sourceEffect?.let { require(it.person in left && (it.peer == null || it.peer in left)) }
    link.targetEffect?.let { require(it.person in right && (it.peer == null || it.peer in right)) }
}
