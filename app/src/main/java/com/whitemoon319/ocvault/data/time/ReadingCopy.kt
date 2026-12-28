package com.whitemoon319.ocvault.data.time

import com.whitemoon319.ocvault.data.model.*
import java.io.InputStream

/** The reader receives one committed history. Never traverse an external link or include editor notes,
 * author-only viewpoint names, private memory, hidden overrides, earlier endings or a chapter body. */
internal fun ProjectLines.readingCopy(mainAxis: Timeline, heading: String, includeEnding: Boolean): String {
    val axis = active.axis(mainAxis)
    val rows = axis.chronological()
    require(rows.size == axis.events.size && rows.distinctBy { it.id }.size == rows.size)
    return buildString {
        appendLine(heading)
        for (event in rows) {
            val date = event.stamp
            val era = requireNotNull(TimelineMath.eraOf(axis.eras, date.eraId))
            require(date.reignRange(axis.eras) != null)
            appendLine()
            append(era.name).append(' ').append(date.year)
            if (date.month != 0) append('-').append(date.month.toString().padStart(2, '0'))
            if (date.day != 0) append('-').append(date.day.toString().padStart(2, '0'))
            append(" · ").appendLine(event.title)
            if (event.action.isNotBlank()) appendLine(event.action)
        }
        if (includeEnding) active.ending?.let { appendLine(); appendLine(it.text) }
    }
}

internal fun InputStream.matchesReadingCopy(bytes: ByteArray): Boolean {
    val buffer = ByteArray(8192)
    var pos = 0
    while (pos < bytes.size) {
        val n = read(buffer, 0, minOf(bytes.size - pos, buffer.size))
        if (n <= 0) return false
        for (i in 0 until n) if (buffer[i] != bytes[pos++]) return false
    }
    return read() == -1
}

/** Manuscript order is independent of event order. Only public scene labels and revealed names
 * enter the reader text. Resolve each identity on its own history and at its actual occurrence. */
internal fun ProjectLines.readerOutline(project: Project, mainAxis: Timeline, articles: List<Article>,
    people: List<Oc>, chapterId: String, through: String? = null, route: String? = null): String {
    require(project.id == projectId && mainAxis.projectId == projectId)
    val selected = articles.single { it.id == chapterId && it.projectId == projectId }
    val work = selected.workId
    require(work == null || project.work(work) != null)
    val chapters = articles.filter { it.projectId == projectId && it.workId == work }
        .inManuscriptOrder(project.directory(work, articles))
    val limit = if (through == null) chapters.lastIndex else chapters.indexOfFirst { it.id == through }.also { require(it >= 0) }
    val scenes = studio.scenes.groupBy { it.article }
    require(!scenes[chapterId].isNullOrEmpty())
    val names = mutableMapOf<Focus, Map<String, String>>()
    return buildString {
        for (chapter in chapters.take(limit + 1)) {
            val rows = scenes[chapter.id].orEmpty().filter { route == null || it.at.line == route }
            if (rows.isEmpty()) continue
            if (isNotEmpty()) appendLine()
            appendLine(chapter.title)
            for ((index, scene) in rows.withIndex()) {
                require(scene.at.current(this@readerOutline, mainAxis))
                require(scene.original == null || scene.original in chapter.scenes)
                append(index + 1).append(". ").append(scene.title)
                if (scene.revealed && scene.viewpoint != null && (scene.revealChapter == null ||
                    chapters.indexOfFirst { it.id == scene.revealChapter } in 0..limit)) {
                    val cast = names.getOrPut(scene.at) {
                        localNames(mainAxis,line(scene.at.line),scene.at.event,people)
                    }
                    append(" · ").append(requireNotNull(cast[scene.viewpoint]))
                } else if (scene.observedAs.isNotBlank()) append(" · ").append(scene.observedAs)
                appendLine()
            }
        }
    }
}

internal fun TimePacket.readerOutline(mainAxis: Timeline, chapterId: String, through: String? = null, route: String? = null): String {
    val rows = source.map { it.entity() }
    val current = readMainline(Treaty.owner, book.projectId, rows, emptySet()) as? MainlineRead.Ready ?: throw TrialConflict()
    if (!current.matches(mainAxis)) throw TrialConflict()
    val project = trialJson.decodeFromString<Project>(source.single { it.kind == Kind.Project.wire }.payload)
    val articles = source.filter { it.kind == Kind.Article.wire }.map { trialJson.decodeFromString<Article>(it.payload) }
    val people = source.filter { it.kind == Kind.Oc.wire }.map { trialJson.decodeFromString<Oc>(it.payload) }
    return book.readerOutline(project, mainAxis, articles, people, chapterId, through, route)
}
