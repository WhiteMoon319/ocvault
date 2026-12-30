package com.whitemoon319.ocvault.data.repo

import com.whitemoon319.ocvault.data.model.Kind
import com.whitemoon319.ocvault.data.model.allTags
import com.whitemoon319.ocvault.data.model.matchedDetail
import com.whitemoon319.ocvault.data.model.matchingSection
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * 全局搜索：跨企划、跨类型。
 *
 * ── 为什么放在 Repo，而不是让 VM 去筛它那三个 Flow ──────────────
 *
 * VM 里 `ocs` / `worlds` / `relations` 都是**当前企划**的 Flow。搜索要的是
 * 全部 ——「我记得写过一条叫『血月』的设定，忘了在哪个企划」正是搜索存在的
 * 理由。所以这里一次性读全量（`listKind` 不订阅），解码放在 Default 线程，
 * 返回已排好序的命中；VM 只负责把关键词传下来、把结果发出去。
 *
 * 关键词为空返回空列表，不做「列出全部」：一屏几百条结果没有意义，
 * 而且那会让「搜索」退化成「又一份列表」。
 */
internal suspend fun VaultReader.searchAll(keyword: String, limitPerKind: Int): List<SearchHit> =
    withContext(Dispatchers.Default) {
        val q = keyword.trim()
        if (q.isEmpty()) return@withContext emptyList()

        val projectNames = listProjects().associate { it.id to it.name }
        fun proj(id: String) = projectNames[id].orEmpty()

        val ocRows = items.listKind(uid, Kind.Oc.wire).mapNotNull { decodeOc(it) }.filter { it.projectId in projectNames }
        val ocNames = ocRows.associate { it.id to it.name }

        val ocHits = ocRows.asSequence()
            .mapNotNull { oc ->
                val hitField = oc.fields.firstOrNull { it.value.contains(q, true) }
                when {
                    oc.name.contains(q, true) ->
                        SearchHit(oc.id, Kind.Oc.wire, oc.name, oc.subtitle, proj(oc.projectId), oc.projectId)
                    oc.subtitle.contains(q, true) ->
                        SearchHit(oc.id, Kind.Oc.wire, oc.name, oc.subtitle, proj(oc.projectId), oc.projectId)
                    oc.tags.any { it.contains(q, true) } ->
                        SearchHit(oc.id, Kind.Oc.wire, oc.name, oc.tags.joinToString(" · "), proj(oc.projectId), oc.projectId)
                    hitField != null ->
                        SearchHit(
                            oc.id, Kind.Oc.wire, oc.name,
                            "${hitField.name}：${clip(hitField.value, q)}",
                            proj(oc.projectId), oc.projectId,
                        )
                    else -> null
                }
            }
            .take(limitPerKind)
            .toList()

        val worldHits = items.listKind(uid, Kind.World.wire).mapNotNull { decodeWorld(it) }.filter { it.projectId in projectNames }
            .asSequence()
            .mapNotNull { w ->
                val section = w.matchingSection(q)
                when {
                    w.title.contains(q, true) ->
                        SearchHit(w.id, Kind.World.wire, w.title, w.category, proj(w.projectId), w.projectId)
                    section != null ->
                        SearchHit(w.id, Kind.World.wire, w.title,
                            section.title + " · " + clip(section.body, q), proj(w.projectId), w.projectId)
                    w.category.contains(q, true) ->
                        SearchHit(w.id, Kind.World.wire, w.title, w.category, proj(w.projectId), w.projectId)
                    w.content.contains(q, true) ->
                        SearchHit(w.id, Kind.World.wire, w.title, clip(w.content, q), proj(w.projectId), w.projectId)
                    w.tags.any { it.contains(q, true) } ->
                        SearchHit(w.id, Kind.World.wire, w.title, w.tags.joinToString(" · "), proj(w.projectId), w.projectId)
                    else -> null
                }
            }
            .take(limitPerKind)
            .toList()

        val relHits = items.listKind(uid, Kind.Relation.wire).mapNotNull { decodeRelation(it) }.filter { it.projectId in projectNames }
            .asSequence()
            .mapNotNull { r ->
                val a = ocNames[r.fromId].orEmpty()
                val b = ocNames[r.toId].orEmpty()
                /*
                 * 关系没有「标题」。用「甲 — 类型 → 乙」当标题：搜出来的
                 * 结果必须能一眼看出这是谁和谁，否则两行「宿敌」没法区分。
                 */
                val title = if (a.isNotBlank() || b.isNotBlank()) {
                    "${a.ifBlank { "?" }} — ${r.type} → ${b.ifBlank { "?" }}"
                } else {
                    r.type
                }
                when {
                    r.typeList.any { it.contains(q, true) } ->
                        SearchHit(r.id, Kind.Relation.wire, title, r.note, proj(r.projectId), r.projectId)
                    r.note.contains(q, true) ->
                        SearchHit(r.id, Kind.Relation.wire, title, clip(r.note, q), proj(r.projectId), r.projectId)
                    else -> r.matchedDetail(q)?.let { detail ->
                        SearchHit(r.id, Kind.Relation.wire, title, clip(detail, q), proj(r.projectId), r.projectId)
                    }
                }
            }
            .take(limitPerKind)
            .toList()
        /*
         * 文章。原来 searchAll 只扫角色 / 世界 / 关系 —— 搜索结果里
         * 一篇文章都不出现，而文章恰恰是写得最多、最需要被找回来的东西。
         * 但它一出现就要考虑「正文可能很长」：预览必须用 clip() 取命中词
         * 前后一小截，整段塞进列表行会撑爆。
         */
        val articleHits = items.listKind(uid, Kind.Article.wire)
            .mapNotNull { decodeArticle(it) }.filter { it.projectId in projectNames }
            .asSequence()
            .filter {
                it.title.contains(q, true) ||
                    it.body.contains(q, true) ||
                    it.allTags.any { t -> t.contains(q, true) }
            }
            .map { a ->
                SearchHit(
                    a.id,
                    Kind.Article.wire,
                    /* 标题空的时候拿正文开头顶上，否则搜索结果是一条空行 */
                    a.title.ifBlank { a.body.trim().take(16) },
                    clip(a.body, q),
                    proj(a.projectId), a.projectId,
                )
            }
            .take(limitPerKind)
            .toList()
        ocHits + worldHits + relHits + articleHits
    }

/** 取命中词前后各一小截，别把整段背景故事塞进列表 */
private fun clip(text: String, q: String, radius: Int = 24): String {
    val at = text.indexOf(q, ignoreCase = true)
    if (at < 0) return text.take(radius * 2).replace('\n', ' ')
    val from = (at - radius).coerceAtLeast(0)
    val to = (at + q.length + radius).coerceAtMost(text.length)
    val body = text.substring(from, to).replace('\n', ' ')
    return (if (from > 0) "…" else "") + body + (if (to < text.length) "…" else "")
}

/**
 * 一条搜索命中。
 *
 * `kind` 决定点进去跳到哪个编辑页；`title` 是列表主文案（关系没有标题，用
 * 「甲 — 类型 → 乙」拼）；`snippet` 是命中片段，已经裁到 ~50 字。
 *
 * 三样东西都在 Repo 里算好，UI 只负责摆：把「主标题 + 一行说明 + 一个类型标签」
 * 这种排版逻辑复制三遍（角色/设定/关系各一份）是 bug 的温床。
 */
data class SearchHit(
    val id: String,
    val kind: String,
    val title: String,
    val snippet: String,
    val project: String,
    val projectId: String,
)
