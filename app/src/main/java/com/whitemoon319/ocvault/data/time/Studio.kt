package com.whitemoon319.ocvault.data.time

import com.whitemoon319.ocvault.data.model.*
import kotlinx.serialization.Serializable

@Serializable
internal data class Focus(val line: String, val event: TimelineEvent) {
    fun current(book: ProjectLines, main: Timeline) = book.line(line).axis(main).events.any { it == event }
}

@Serializable
internal data class Node(val ticks: Map<String, Long>, val events: List<Focus> = emptyList())

@Serializable
internal data class Encounter(val id: String, val from: Focus, val to: Focus, val projection: Boolean,
    val caption: String, val left: String = "", val right: String = "", val viewers: Set<String> = emptySet()) {
    fun visible(book: ProjectLines, main: Timeline, who: String?): String? {
        if (who == null) return caption
        return caption.takeIf { who in viewers && from.current(book, main) && to.current(book, main) }
    }
}

@Serializable
internal data class LineScene(val id: String, val article: String, val at: Focus, val title: String,
    val viewpoint: String?, val revealed: Boolean, val original: ChapterScene? = null)

@Serializable
internal data class Studio(val nodes: List<Node> = emptyList(), val acts: List<TimeAct> = emptyList(),
    val links: List<Encounter> = emptyList(), val scenes: List<LineScene> = emptyList(),
    val chats: List<LineChat> = emptyList(), val transfers: Map<String, String> = emptyMap(),
    val revisions: List<String> = emptyList()) {
    val end get() = nodes.size
    fun tick(id: String, index: Int = end): Long? = if (index == 0) 0 else nodes[index - 1].ticks[id]
    fun validate(book: ProjectLines) {
        require(revisions.toSet().size == revisions.size)
        val labels = book.lines.map { it.id }.toSet()
        val ids = mutableSetOf<String>()
        fun checkRef(ref: Focus) { require(ref.line in labels && ref.event.id.isNotBlank()) }
        val last = mutableMapOf<String, Long>()
        for (node in nodes) {
            for ((id, n) in node.ticks) {
                require(id in labels && n >= (last[id] ?: 0))
                last[id] = n
            }
            require(node.events.distinctBy { it.line }.size == node.events.size)
            node.events.forEach { checkRef(it); require(it.line in node.ticks) }
        }
        links.forEach {
            checkRef(it.from); checkRef(it.to)
            require(ids.add(it.id) && it.caption.validStoryText() && it.from.line != it.to.line)
            require(!it.projection || it.left.isEmpty() && it.right.isEmpty())
        }
        scenes.forEach { checkRef(it.at); require(ids.add(it.id) && it.article.isNotBlank() && it.title.validStoryText()) }
        acts.forEach { action ->
            require(ids.add(action.id))
            action.at?.let(::checkRef)
            book.byHistory(action.body.history)
            action.other?.let { book.byHistory(it.history) }
        }
        if (acts.isNotEmpty()) replay(book)
        chats.forEach { checkRef(it.at); require(ids.add(it.room.id)); it.validate(book) }
        for ((key, target) in transfers) {
            val source = book.line(key.substringBefore('/'))
            val piece = source.clips.single { it.id == key.substringAfter('/') }
            require(target != source.id && book.line(target).added.containsAll(piece.events))
        }
    }

    // A new round starts on its own clock. Other clocks and prior transitions remain intact.
    fun beginRun(next: ProjectLine, now: Long?): Studio {
        if (nodes.isEmpty()) return this
        val head = nodes.last()
        val ticks = if (now == null) head.ticks else head.ticks + (next.id to 0L)
        return copy(nodes = nodes.dropLast(1) + head.copy(ticks = ticks))
    }
}

internal fun ProjectLines.suspended(at: Focus) = line(at.line).clips.any { piece ->
    piece.events.any { it.id == at.event.id }
}

internal fun ProjectLines.advance(deltas: Map<String, Long?>, anchors: List<Focus> = emptyList()): ProjectLines {
    require(anchors.all { it.line in deltas && deltas[it.line] != null })
    val ticks = mutableMapOf<String, Long>()
    for ((id, delta) in deltas) {
        line(id)
        if (delta == null) continue
        require(delta >= 0)
        val last = studio.nodes.asReversed().firstNotNullOfOrNull { it.ticks[id] } ?: 0L
        ticks[id] = Math.addExact(last, delta)
    }
    require(ticks.isNotEmpty() || deltas.isNotEmpty())
    return copy(studio = studio.copy(nodes = studio.nodes + Node(ticks, anchors))).checked(projectId)
}

internal fun ProjectLines.join(mainAxis: Timeline, left: Focus, right: Focus, projection: Boolean,
    caption: String, a: String = "", b: String = "", viewers: Set<String> = emptySet()): ProjectLines {
    require(left.line == selected && left.current(this, mainAxis) && right.current(this, mainAxis))
    val item = Encounter(newId(), left, right, projection, caption.trim(), a, b, viewers)
    return copy(studio = studio.copy(links = studio.links + item)).checked(projectId)
}

internal fun ProjectLines.bind(mainAxis: Timeline, at: Focus, article: Article, title: String,
    viewer: String?, revealed: Boolean, original: ChapterScene? = null): ProjectLines {
    require(original == null || original in article.scenes)
    require(article.projectId == projectId && at.line == selected && at.current(this, mainAxis))
    val scene = LineScene(newId(), article.id, at, title.trim(), viewer, revealed, original)
    return copy(studio = studio.copy(scenes = studio.scenes + scene)).checked(projectId)
}

internal fun ProjectLines.reorder(scene: LineScene, direction: Int): ProjectLines {
    val items = studio.scenes.toMutableList()
    val indices = items.indices.filter { items[it].article == scene.article }
    val i = items.indexOf(scene)
    val target = indices[indices.indexOf(i) + direction]
    items[i] = items[target]; items[target] = scene
    return copy(studio = studio.copy(scenes = items))
}
