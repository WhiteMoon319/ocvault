package com.whitemoon319.ocvault.data.model

import kotlinx.serialization.Serializable

/** 同企划作品共享 OC 和事件。卷名只在一本作品中有意义。 */
@Serializable
data class StoryWork(
    val id: String = newId(),
    val title: String,
    val outline: String = "",
    val volumes: List<Volume> = emptyList(),
    val synopsis: String = "",
    // 手动收入的素材可以先于章节存在。章节中的引用另行汇总，不回写到这里。
    val ocIds: List<String> = emptyList(),
    val eventIds: List<String> = emptyList(),
    val plans: List<WorkPlan> = emptyList(),
    val clues: List<WorkClue> = emptyList(),
)

@Serializable
data class WorkPlan(
    val id: String = newId(),
    val title: String = "",
    val text: String = "",
    val ocId: String? = null,
    val eventId: String? = null,
)

@Serializable
data class WorkClue(
    val id: String = newId(),
    val title: String = "",
    val text: String = "",
    val setupId: String? = null,
    val payoffId: String? = null,
    val intentionalReverse: Boolean = false,
)

/** 修改数据库中的最新作品，避免用旧页面覆盖其他页刚写入的卷或大纲。 */
internal fun Project.editWork(id: String, edit: (StoryWork) -> StoryWork): Project =
    work(id)?.let { current ->
        val next = edit(current)
        if (next.id != id || next.title.isBlank() || works.any { it.id != id && it.title == next.title }) this
        else copy(works = works.map { if (it.id == id) next else it })
    } ?: this

internal fun StoryWork.withSource(isEvent: Boolean, id: String, include: Boolean): StoryWork {
    fun update(ids: List<String>) = if (include) (ids + id).distinct() else ids - id
    return if (isEvent) copy(eventIds = update(eventIds)) else copy(ocIds = update(ocIds))
}

/** 同一 OC 可同时来自手动选择、人物大纲、出场章节、时间轴参与者。只持久化引用。 */
internal class WorkSources(work: StoryWork?, articles: List<Article>, timeline: Timeline, workId: String? = work?.id) {
    private val chapters = articles.filter { it.projectId == timeline.projectId && it.workId == workId }
    private val byEvent = ChapterTimeline(timeline).byEvent(chapters)
    val eventIds = buildSet {
        addAll(work?.eventIds.orEmpty())
        work?.plans?.mapNotNullTo(this) { it.eventId }
        chapters.mapNotNullTo(this) { it.eventId }
        byEvent.forEach { (id, matched) -> if (matched.isNotEmpty()) add(id) }
    }
    val events = TimelineMath.sorted(timeline.eras, timeline.events.filter { it.id in eventIds })
    val ocIds = buildSet {
        addAll(work?.ocIds.orEmpty())
        work?.plans?.mapNotNullTo(this) { it.ocId }
        chapters.forEach { addAll(it.linkedOcIds) }
        events.forEach { addAll(it.actorIds) }
    }
    private val placed = byEvent.values.asSequence().flatten().map { it.id }.toSet()
    val unplaced = chapters.filter { it.eventId == null && it.id !in placed }
    fun chaptersAt(id: String) = byEvent[id] ?: chaptersById[id].orEmpty()
    private val chaptersById = chapters.groupBy { it.eventId }
}

internal fun Project.work(id: String?): StoryWork? = works.firstOrNull { it.id == id }

internal fun Project.directory(workId: String?, articles: List<Article>): List<Volume> {
    // Imported directories may contain duplicate/blank keys or untrimmed names.
    val stored = (if (workId == null) volumes else work(workId)?.volumes.orEmpty())
        .map { it.copy(name = it.name.trim()) }.filter { it.name.isNotEmpty() }.distinctBy { it.name }
    val names = stored.map { it.name }.toSet()
    val extra = articles.asSequence().filter { it.projectId == id && it.workId == workId }
        .map { it.book.trim() }.filter { it.isNotEmpty() && it !in names }
        .distinct().sorted().map { Volume(it) }
    return stored + extra.toList()
}

internal fun List<Article>.inManuscriptOrder(volumes: List<Volume>): List<Article> {
    val ranks = volumes.map { it.name }.withIndex().associate { it.value to it.index }
    return sortedWith(compareBy({ ranks[it.book.trim()] ?: Int.MAX_VALUE }, { it.order }, { -it.updatedAt }))
}

internal fun WorkClue.resolvedIn(chapterIds: Set<String>) = setupId in chapterIds && payoffId in chapterIds

internal fun Project.withVolumes(workId: String?, next: List<Volume>): Project =
    if (workId == null) copy(volumes = next)
    else copy(works = works.map { if (it.id == workId) it.copy(volumes = next) else it })

internal fun Project.withWork(next: StoryWork): Project {
    if (next.title.isBlank() || works.any { it.id != next.id && it.title == next.title }) return this
    val old = work(next.id) ?: return copy(works = works + next)
    return copy(works = works.map { if (it.id == old.id) old.copy(title = next.title, synopsis = next.synopsis, outline = next.outline) else it })
}

internal fun Article.inVolume(project: String, work: String?, volume: String): Boolean =
    projectId == project && workId == work && book.trim() == volume.trim()

internal fun Article.pathIn(project: Project?): String =
    listOfNotNull(project?.takeIf { it.id == projectId }?.work(workId)?.title,
        book.takeIf { it.isNotBlank() }).joinToString(" › ")

/** 事件改期时跟随。删除或尚未同步时保留 ID 与旧日期用于修复，不能误挂到同日另一件事。 */
internal class ChapterTimeline(private val timeline: Timeline) {
    private val scenes = SceneIndex(timeline)
    private val events = timeline.events.filter { scenes.event(it.id) != null }.associateBy { it.id }

    fun event(article: Article): TimelineEvent? =
        if (article.projectId == timeline.projectId) events[article.eventId] else null

    fun moment(article: Article): Stamp? = when {
        article.projectId != timeline.projectId -> null
        article.eventId == null -> article.stamp
        else -> event(article)?.stamp
    }

    /** 稳定排序，同刻保持原章序，未标时或失效的放在末尾。 */
    fun chronology(chapters: List<Article>, ocId: String? = null): List<Article> =
        chapters.filter { it.projectId == timeline.projectId && (ocId == null || ocId in it.linkedOcIds) }
            .sortedBy { article ->
                moment(article)?.let { TimelineMath.orderKey(timeline.eras, it) } ?: Long.MAX_VALUE
            }

    fun byEvent(articles: List<Article>): Map<String, List<Article>> {
        val own = articles.filter { it.projectId == timeline.projectId }
        val byDate = events.values.groupBy { it.stamp }
        val result = events.keys.associateWith { mutableListOf<Article>() }
        // Walk the directory once so legacy and explicit links keep their relative order.
        for (article in own) {
            val linked = article.scenes.mapNotNullTo(linkedSetOf()) { it.eventId }
            if (article.eventId != null) linked += article.eventId
            else byDate[article.stamp]?.mapTo(linked) { it.id }
            for (id in linked) result[id]?.add(article)
        }
        return result
    }
}

internal fun Article.atEvent(event: TimelineEvent?): Article =
    copy(eventId = event?.id, stamp = event?.stamp)

internal fun Timeline.replaceWorkEvent(original: TimelineEvent?, next: TimelineEvent?): Timeline? {
    if (next == null) {
        if (original == null || events.singleOrNull { it.id == original.id } != original) return null
        return copy(events = events - original, updatedAt = nowMs())
    }
    if (original != null && original.id != next.id) return null
    val matches = events.filter { it.id == next.id }
    if (pendingEvents.any { it.id == next.id }) return null
    if (next.id.isBlank() || matches.size > 1 || matches.singleOrNull() != original ||
        next.stamp.reignRange(eras) == null) return null
    next.orderBounds?.let { order ->
        if (next.id == order.afterId || next.id == order.beforeId || SceneIndex(this).problem(order, next.stamp) != null)
            return null
    }
    val previous = DurationIndex(this)
    if (next.duration != null && previous.period(next)?.issue != null) return null
    if (original != null && original.stamp != next.stamp) {
        if (invalidatedOrders(next.id, next.stamp).isNotEmpty()) return null
        val proposed = DurationIndex(eras, events.map { if (it.id == next.id) next else it })
        if (events.any { it.duration?.endEventId == next.id && previous.period(it)?.issue == null &&
                proposed.period(it)?.issue != null }) return null
    }
    val changed = next.copy(updatedAt = nowMs())
    val result = if (original == null) events + changed else events.map { if (it.id == next.id) changed else it }
    return copy(events = result, updatedAt = nowMs())
}

/** Apply a local edit only where the corresponding saved value still matches its baseline. */
internal fun StoryWork.applyDraft(base: StoryWork, draft: StoryWork): StoryWork? {
    if (id != base.id || id != draft.id) return null
    fun <T> field(old: T, new: T, current: T): T? = when {
        old == new -> current
        current == old || current == new -> new
        else -> null
    }
    fun <T> entries(old: List<T>, new: List<T>, current: List<T>, key: (T) -> String): List<T>? {
        val before = old.associateBy(key)
        val after = new.associateBy(key)
        val live = current.associateBy(key)
        val changed = (before.keys + after.keys).filter { before[it] != after[it] }.toSet()
        if (changed.any { live[it] != before[it] && live[it] != after[it] }) return null
        return current.mapNotNull { if (key(it) in changed) after[key(it)] else it } +
            new.filter { key(it) in changed && key(it) !in live }
    }
    return copy(
        title = field(base.title, draft.title, title) ?: return null,
        synopsis = field(base.synopsis, draft.synopsis, synopsis) ?: return null,
        outline = field(base.outline, draft.outline, outline) ?: return null,
        volumes = field(base.volumes, draft.volumes, volumes) ?: return null,
        ocIds = field(base.ocIds, draft.ocIds, ocIds) ?: return null,
        eventIds = field(base.eventIds, draft.eventIds, eventIds) ?: return null,
        plans = entries(base.plans, draft.plans, plans) { it.id } ?: return null,
        clues = entries(base.clues, draft.clues, clues) { it.id } ?: return null,
    )
}

/** Book order is scoped to a work and then a volume. Keep orphaned works visible at the end. */
internal fun Project.writingOrder(all: List<Article>): List<Article> {
    val groups = all.filter { it.projectId == id }.groupBy { it.workId }
    return (works.map { it.id } + listOf(null) + groups.keys).distinct().flatMap { work ->
        val chapters = groups[work].orEmpty()
        chapters.inManuscriptOrder(directory(work, chapters))
    }
}
