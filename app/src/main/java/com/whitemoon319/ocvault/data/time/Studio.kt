package com.whitemoon319.ocvault.data.time

import com.whitemoon319.ocvault.data.model.*
import kotlinx.serialization.Serializable

@Serializable
internal data class Focus(val line: String, val event: TimelineEvent) {
    fun current(book: ProjectLines, main: Timeline) = book.line(line).axis(main).events.any { it == event }
}

@OptIn(kotlinx.serialization.ExperimentalSerializationApi::class)
@Serializable
internal data class Node(val ticks: Map<String, Long>, val events: List<Focus> = emptyList(),
    @kotlinx.serialization.EncodeDefault(kotlinx.serialization.EncodeDefault.Mode.NEVER)
    val label: String = "")

@OptIn(kotlinx.serialization.ExperimentalSerializationApi::class)
@Serializable
internal data class Encounter(val id: String, val from: Focus, val to: Focus, val projection: Boolean,
    val caption: String, val left: String = "", val right: String = "", val viewers: Set<String> = emptySet(),
    @kotlinx.serialization.EncodeDefault(kotlinx.serialization.EncodeDefault.Mode.NEVER)
    val image: Projection? = null,
    @kotlinx.serialization.EncodeDefault(kotlinx.serialization.EncodeDefault.Mode.NEVER)
    val sourceEffect: Consequence? = null,
    @kotlinx.serialization.EncodeDefault(kotlinx.serialization.EncodeDefault.Mode.NEVER)
    val targetEffect: Consequence? = null) {
    fun visible(book: ProjectLines, main: Timeline, who: String?): String? {
        if (who == null) return caption
        return caption.takeIf { who in viewers && isCurrent(book, main) }
    }
}

@OptIn(kotlinx.serialization.ExperimentalSerializationApi::class)
@Serializable
internal data class LineScene(val id: String, val article: String, val at: Focus, val title: String,
    val viewpoint: String?, val revealed: Boolean, val original: ChapterScene? = null,
    @kotlinx.serialization.EncodeDefault(kotlinx.serialization.EncodeDefault.Mode.NEVER)
    val revealChapter: String? = null,
    @kotlinx.serialization.EncodeDefault(kotlinx.serialization.EncodeDefault.Mode.NEVER)
    val observedAs: String = "",
    @kotlinx.serialization.EncodeDefault(kotlinx.serialization.EncodeDefault.Mode.NEVER)
    val witness: String? = null,
    @kotlinx.serialization.EncodeDefault(kotlinx.serialization.EncodeDefault.Mode.NEVER)
    val corrected: TimelineEvent? = null)

@OptIn(kotlinx.serialization.ExperimentalSerializationApi::class)
@Serializable
internal data class Studio(val nodes: List<Node> = emptyList(), val acts: List<TimeAct> = emptyList(),
    val links: List<Encounter> = emptyList(), val scenes: List<LineScene> = emptyList(),
    val chats: List<LineChat> = emptyList(), val transfers: Map<String, String> = emptyMap(),
    val revisions: List<String> = emptyList(),
    @kotlinx.serialization.EncodeDefault(kotlinx.serialization.EncodeDefault.Mode.NEVER)
    val lanes: List<StoryLane> = emptyList(),
    @kotlinx.serialization.EncodeDefault(kotlinx.serialization.EncodeDefault.Mode.NEVER)
    val direct: List<DirectScene> = emptyList(),
    @kotlinx.serialization.EncodeDefault(kotlinx.serialization.EncodeDefault.Mode.NEVER)
    val causes: List<StoryCause> = emptyList(),
    @kotlinx.serialization.EncodeDefault(kotlinx.serialization.EncodeDefault.Mode.NEVER)
    val retired: Set<String> = emptySet()) {
    val end get() = nodes.size
    fun tick(id: String, index: Int = end): Long? = if (index == 0) 0 else nodes[index - 1].ticks[id]
    fun validate(book: ProjectLines) {
        require(revisions.toSet().size == revisions.size)
        val labels = book.lines.map { it.id }.toSet()
        require(retired.none { it in labels || it.isBlank() })
        val ids = mutableSetOf<String>()
        val laneNames = mutableSetOf<Pair<HistoryRef, String>>()
        for (lane in lanes) {
            book.byHistory(lane.history)
            require(lane.id.isNotBlank() && ids.add(lane.id) && lane.label.validLaneName())
            require(laneNames.add(lane.history to lane.label.lowercase()))
            require(lane.occurrenceIds.none(String::isBlank) && lane.occurrenceIds.distinct().size == lane.occurrenceIds.size)
        }
        fun checkRef(ref: Focus) { require(ref.line in labels && ref.event.id.isNotBlank()) }
        val last = mutableMapOf<String, Long>()
        for (node in nodes) {
            require(node.label.length <= 80 && node.label.none(Char::isISOControl))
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
            require(!it.projection || it.left.isEmpty() && it.right.isEmpty() && it.sourceEffect == null && it.targetEffect == null)
            require(it.projection || it.image == null)
            it.image?.let { image ->
                require(it.viewers.containsAll(image.learned.keys) && image.parent != it.id)
                require(image.range.isEmpty() || image.range.last() == it.from.event)
            }
            it.sourceEffect?.check(); it.targetEffect?.check()
        }
        val pairs = mutableSetOf<Pair<Pair<String, String>, Pair<String, String>>>()
        for (cause in causes) {
            checkRef(cause.from); checkRef(cause.to)
            require(cause.id.isNotBlank() && ids.add(cause.id) && cause.text.length <= 24000 && cause.text.validStoryText())
            val source = cause.from.line to cause.from.event.id
            val target = cause.to.line to cause.to.event.id
            require(source != target && pairs.add(source to target))
        }
        for (scene in scenes) {
            checkRef(scene.at)
            require(ids.add(scene.id) && scene.article.isNotBlank() && scene.title.validStoryText())
            if (scene.witness != null) require(scene.witness.isNotBlank() && scene.viewpoint != null && scene.observedAs.validStoryText())
            if (scene.corrected != null) require(scene.witness != null && scene.corrected.id != scene.at.event.id)
        }
        acts.forEach { action ->
            require(ids.add(action.id))
            action.at?.let(::checkRef)
            action.arrival?.let { visit ->
                checkRef(visit.point)
                require(action.move == Move.Travel && action.at != null && action.at != visit.point &&
                    book.line(visit.point.line).history == action.destination && visit.publicName.validStoryText() &&
                    visit.publicName.length <= 100 && (visit.age == null || visit.age >= 0) &&
                    listOf(visit.socialRole,visit.relation,visit.ability).all { it.length <= 500 })
            }
            book.byHistory(action.body.history)
            action.other?.let { book.byHistory(it.history) }
        }
        val effects = acts.filter { it.meeting != null }.groupBy { it.meeting }
        require(effects.keys.all { key -> links.any { it.id == key && !it.projection } })
        for (link in links) require(link.bodyEffects(book) == effects[link.id].orEmpty().map {
            EffectAt(it.move,it.body,requireNotNull(it.at),it.note)
        })
        if (acts.isNotEmpty()) replay(book)
        chats.forEach { checkRef(it.at); require(ids.add(it.room.id)); it.validate(book) }
        direct.forEach { checkRef(it.at); require(ids.add(it.id)); it.validate(book) }
        for ((key, target) in transfers) {
            val source = book.line(key.substringBefore('/'))
            val piece = source.clips.single { it.id == key.substringAfter('/') }
            val placed = piece.placed.ifEmpty { piece.events }
            require(piece.routes.distinctBy { it.key }.size == piece.routes.size)
            for (route in piece.routes) {
                require(route.key.isNotBlank() && route.event.isNotBlank())
                require((route.choice == ClipChoice.Follow) == (route.destination != null))
                route.destination?.let { require(it.line == target); checkRef(it) }
            }
            require(placed.map { it.id } == piece.events.map { it.id })
            require(target != source.id && book.line(target).added.containsAll(placed))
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

internal fun ProjectLines.advance(deltas: Map<String, Long?>, anchors: List<Focus> = emptyList(), label: String = ""): ProjectLines {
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
    return copy(studio = studio.copy(nodes = studio.nodes + Node(ticks, anchors, label.trim()))).checked(projectId)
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

internal fun ProjectLines.references(mainAxis: Timeline, events: Set<String>, articles: List<Article>,
    relations: List<Relation>): List<String> = buildList {
    fun matches(ref: Focus) = ref.line == selected && ref.event.id in events
    for (lane in lanesHere()) if (lane.occurrenceIds.any { it in events }) add(lane.label)
    for (event in active.axis(mainAxis).events) {
        if (event.id in events) addAll(event.actorIds + event.overrides.keys)
        if (event.causeIds.any { it in events } || event.duration?.endEventId in events) add(event.title)
    }
    if (active == main) {
        for (chapter in articles) if (chapter.eventId in events || chapter.scenes.any { it.eventId in events }) add(chapter.title)
    } else active.base?.facts?.chapters?.filter { it.event in events }?.forEach { add(it.title) }
    for (edge in relations) if (edge.startEventId in events || edge.endEventId in events ||
        edge.phases.any { it.eventId in events }) add(edge.type)
    for (table in active.base?.facts?.reigns.orEmpty()) for (period in table.periods)
        if (period.sourceId in events) add(period.name)
    for (act in studio.acts) if (act.at?.let(::matches) == true || act.arrival?.point?.let(::matches) == true) {
        add(act.body.id)
        act.other?.let { add(it.id) }
        if (act.note.isNotBlank()) add(act.note)
    }
    for (item in studio.causes) if (matches(item.from) || matches(item.to))
        add(item.from.event.title + " → " + item.to.event.title)
    for (item in studio.links) if (matches(item.from) || matches(item.to)) add(item.caption)
    for (item in studio.scenes) if (matches(item.at)) add(item.title)
    for (item in studio.chats) if (matches(item.at)) add(item.room.title)
    for (item in studio.direct) if (matches(item.at)) add(item.name)
    for (item in studio.nodes.flatMap { it.events }) if (matches(item)) add(item.event.title)
    for (line in lines) if (line.base?.cut?.history == active.history &&
        (line.base.cut.occurrenceId in events || line.base.past.events.any { it.id in events } || line.round?.trigger?.id in events))
        add(line.name.ifBlank { line.round?.trigger?.title.orEmpty() })
}.distinct()
