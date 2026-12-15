package com.whitemoon319.ocvault.data.model

import kotlinx.serialization.Serializable

/** 同企划作品共享 OC 和事件。卷名只在一本作品中有意义。 */
@Serializable
data class StoryWork(
    val id: String = newId(),
    val title: String,
    val outline: String = "",
    val volumes: List<Volume> = emptyList(),
)

internal fun Project.work(id: String?): StoryWork? = works.firstOrNull { it.id == id }

internal fun Project.directory(workId: String?, articles: List<Article>): List<Volume> {
    val stored = if (workId == null) volumes else work(workId)?.volumes.orEmpty()
    val names = stored.map { it.name }.toSet()
    val extra = articles.asSequence().filter { it.projectId == id && it.workId == workId }
        .map { it.book.trim() }.filter { it.isNotEmpty() && it !in names }
        .distinct().sorted().map { Volume(it) }
    return stored + extra.toList()
}

internal fun Project.withVolumes(workId: String?, next: List<Volume>): Project =
    if (workId == null) copy(volumes = next)
    else copy(works = works.map { if (it.id == workId) it.copy(volumes = next) else it })

internal fun Project.withWork(next: StoryWork): Project {
    if (next.title.isBlank() || works.any { it.id != next.id && it.title == next.title }) return this
    val old = work(next.id) ?: return copy(works = works + next)
    return copy(works = works.map { if (it.id == old.id) old.copy(title = next.title, outline = next.outline) else it })
}

internal fun Article.inVolume(project: String, work: String?, volume: String): Boolean =
    projectId == project && workId == work && book.trim() == volume.trim()

internal fun Article.pathIn(project: Project?): String =
    listOfNotNull(project?.takeIf { it.id == projectId }?.work(workId)?.title,
        book.takeIf { it.isNotBlank() }).joinToString(" › ")
