package com.whitemoon319.ocvault.ui.article

import com.whitemoon319.ocvault.data.model.Article
import com.whitemoon319.ocvault.data.model.Oc

/** 手写引用只认同企划的唯一姓名。重名由选择器直接记录 ID。 */
internal class ArticleMentions(ocs: List<Oc>, projectId: String) {
    private val byId = ocs.filter { it.projectId == projectId }.associateBy { it.id }
    private val byName = ocs.filter { it.projectId == projectId && it.name.isNotBlank() }
        .groupBy { it.name }
    private val names = byName.keys.sortedByDescending { it.length }.groupBy { it.first() }

    private fun forEachMention(body: String, match: (Int, String) -> Unit) {
        var pos = body.indexOf('@')
        while (pos >= 0 && pos + 1 < body.length) {
            val start = pos + 1
            val name = names[body[start]]?.firstOrNull { body.startsWith(it, start) }
            if (name != null) match(pos, name)
            pos = body.indexOf('@', start + (name?.length ?: 0))
        }
    }

    fun resolve(article: Article): Article {
        if ('@' !in article.body) return article
        val linked = article.linkedOcIds.toMutableSet()
        forEachMention(article.body) { _, name -> byName[name]?.singleOrNull()?.let { linked.add(it.id) } }
        return article.copy(linkedOcIds = linked.toList())
    }

    fun confirmLinks(original: Article, draft: Article): Article {
        val removed = original.linkedOcIds - draft.linkedOcIds.toSet()
        return removed.fold(draft) { result, id ->
            byId[id]?.let { unlink(result, it) } ?: result
        }
    }

    fun unlink(article: Article, oc: Oc): Article {
        val remaining = article.linkedOcIds - oc.id
        val shared = byName[oc.name].orEmpty().any { it.id in remaining }
        val body = if (shared) article.body else buildString {
            var start = 0
            forEachMention(article.body) { at, name ->
                if (name == oc.name) {
                    append(article.body, start, at)
                    start = at + 1
                }
            }
            append(article.body, start, article.body.length)
        }
        return article.copy(body = body, linkedOcIds = remaining)
    }
}
