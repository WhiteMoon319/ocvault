package com.whitemoon319.ocvault.data.repo

import com.whitemoon319.ocvault.data.model.Article

/** Replace only visible slots. Normalize tied order values within each changed volume. */
internal fun reorderedArticles(articles: List<Article>, ids: List<String>): List<Article> {
    val rank = ids.withIndex().associate { it.value to it.index }
    return articles.groupBy { it.book.trim() }.values.flatMap { volume ->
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

internal fun com.whitemoon319.ocvault.data.model.Project.changeVolume(from: String, to: String) =
    copy(volumes = volumes.mapNotNull { volume ->
        when {
            volume.name.trim() != from -> volume
            to.isEmpty() -> null
            volumes.any { it.name.trim() == to } -> null
            else -> volume.copy(name = to)
        }
    })
