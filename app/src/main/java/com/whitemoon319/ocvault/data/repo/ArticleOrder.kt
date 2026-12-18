package com.whitemoon319.ocvault.data.repo

import com.whitemoon319.ocvault.data.model.Article
import com.whitemoon319.ocvault.data.model.Project
import com.whitemoon319.ocvault.data.model.inVolume
import com.whitemoon319.ocvault.data.model.withVolumes
import com.whitemoon319.ocvault.data.model.work

/** Compare the dragged selection with the live directory, including filtered and tied slots. */
internal fun checkedReorder(live: List<Article>, expected: List<Article>, ids: List<String>): List<Article>? {
    val first = expected.firstOrNull() ?: return null
    val visible = expected.map { it.id }.toSet()
    if (ids.size != expected.size || ids.toSet() != visible || visible.size != expected.size) return null
    val volume = live.filter { it.inVolume(first.projectId, first.workId, first.book) }
    val current = volume.filter { it.id in visible }
        .sortedWith(compareBy<Article> { it.order }.thenByDescending { it.updatedAt })
    if (current != expected) return null
    return reorderedArticles(volume, ids)
}

/** Replace only visible slots. Normalize tied order values within each changed volume. */
internal fun reorderedArticles(articles: List<Article>, ids: List<String>): List<Article> {
    val rank = ids.withIndex().associate { it.value to it.index }
    return articles.groupBy { Triple(it.projectId, it.workId, it.book.trim()) }.values.flatMap { volume ->
        val sorted = volume.sortedWith(compareBy<Article> { it.order }.thenByDescending { it.updatedAt })
        val visible = sorted.filter { it.id in rank }
        val moved = visible.sortedBy { rank[it.id] }
        if (visible == moved) return@flatMap emptyList()
        val replacements = moved.iterator()
        sorted.mapIndexedNotNull { index, old ->
            val item = if (old.id in rank) replacements.next() else old
            if (item.order == index) null else item.copy(order = index)
        }
    }
}

internal fun Project.changeVolume(from: String, to: String, workId: String? = null): Project {
    val current = if (workId == null) volumes else work(workId)?.volumes ?: return this
    return withVolumes(workId, current.mapNotNull { volume ->
        when {
            volume.name.trim() != from -> volume
            to.isEmpty() -> null
            current.any { it.name.trim() == to } -> null
            else -> volume.copy(name = to)
        }
    })
}
