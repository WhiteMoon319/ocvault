package com.whitemoon319.ocvault.data.roleplay

import com.whitemoon319.ocvault.data.ai.Prompts
import com.whitemoon319.ocvault.data.model.*
import com.whitemoon319.ocvault.data.net.LintRequest

/** 只供作者校对。保留双向评价、未来事件和私密信息，绝不流入 knownAt。 */
internal data class ArchiveLintPlan(
    val requests: List<LintRequest>,
    val characters: Int,
    val eventCount: Int,
    val incomplete: Boolean,
)

private const val PAGE = 12000
private const val COMMON = 3000

internal fun CharacterArchive.lintPlan(story: Set<StoryEdge> = emptySet()): ArchiveLintPlan {
    val eras = timeline.eras
    val oc = subject
    val labels = cast.values.groupBy { it.name }.values.flatMap { group ->
        group.sortedBy { it.id }.mapIndexed { index, o ->
            val name = o.name.ifBlank { "未命名" }
            o.id to if (group.size == 1) name else "$name #${index + 1}"
        }
    }.toMap()
    val worldNames = worlds.associate { it.id to it.title }
    val sources = knowledge.mapNotNull { it.fact.eventId }.toSet()
    val byId = timeline.events.associateBy { it.id }
    val related = TimelineMath.sorted(eras, timeline.events.filter { ev ->
        oc.id in ev.actorIds || ev.id in sources || oc.id in ev.overrides || ev.overrides.keys.any { it in worldNames }
    })
    val visible = related.mapTo(hashSetOf()) { it.id }
    val incoming = story.filter { it.from in visible && it.to in visible }.groupBy({ it.to }, { it.from })
    var partial = incomplete
    fun stamp(s: Stamp?): String {
        if (s == null) return "未标"
        if (SliceClock(eras, SliceAnchor(s)).cutoff == null) {
            partial = true
            return "时间无效"
        }
        return TimelineMath.timelineStampLabel(eras, s)
    }
    fun period(start: Stamp?, end: Stamp?) = "[${stamp(start)}, ${stamp(end)})"
    fun field(targetId: String, key: String) = when {
        key.startsWith(WorldSection.PREFIX) -> worlds.firstOrNull { it.id == targetId }
            ?.sections?.firstOrNull { it.key == key }?.title ?: "已移除分区"
        key.startsWith("f:") || key.startsWith("-") -> {
            val id = key.removePrefix("f:").removePrefix("-")
            val i = oc.fields.indexOfFirst { it.id == id }
            val label = if (i < 0) id.removePrefix("ov-") else "#${i + 1} ${oc.fields[i].name}"
            if (key.startsWith("-")) "删除 $label" else label
        }
        else -> key
    }
    val profile = buildString {
        appendLine("角色基线 ${labels[oc.id]} · ${oc.role} · ${oc.subtitle}")
        appendLine("出生 ${stamp(oc.birth)}，去世 ${stamp(oc.death)}，标签 ${oc.tags.joinToString()}")
        oc.fields.forEachIndexed { index, f ->
            if (f.value.isNotBlank()) appendLine("#${index + 1} ${f.name}：${f.value}")
        }
        eras.forEach { appendLine("纪元 ${it.name} 元年对应绝对年 ${it.startAbsolute}") }
    }
    val pages = mutableListOf<String>()
    val buffer = StringBuilder()
    fun flush() {
        if (buffer.isNotEmpty()) pages += buffer.toString()
        buffer.clear()
    }
    // Keep short records together. Repeat source labels on long segments and never split a UTF-16 pair.
    fun record(label: String, body: String) {
        val header = "【$label】\n"
        val prefix = if (header.length > 240) "【长标题资料】\n" else header
        val value = if (prefix == header) body else header + body
        if (buffer.length + prefix.length + value.length + 1 > PAGE) flush()
        var start = 0
        do {
            var end = minOf(value.length, start + PAGE - prefix.length - 1)
            if (end < value.length && value[end - 1].isHighSurrogate()) end--
            buffer.append(prefix).append(value, start, end).append('\n')
            start = end
            if (start < value.length) flush()
        } while (start < value.length)
    }
    record("基线", profile)
    record("企划 ${project.name}", project.summary)
    related.forEachIndexed { i, e ->
        record("事件 ${i + 1} · ${stamp(e.stamp)} · ${e.title}", buildString {
            appendLine("分组 ${e.group}，参与 ${e.actorIds.mapNotNull(labels::get).joinToString()}，行动 ${e.action}")
            appendLine("作者备注 ${e.note}")
            val declared = incoming[e.id].orEmpty()
            for (source in declared) {
                val origin = byId.getValue(source)
                appendLine("作者已声明跨时因果，允许结果先于起因。起因 ${stamp(origin.stamp)} ${origin.title}")
            }
            for (id in e.causeIds.distinct()) if (id !in declared) {
                val cause = byId[id]
                if (cause == null) {
                    appendLine("普通前因缺失，待复核")
                    partial = true
                } else appendLine("前因 ${stamp(cause.stamp)} ${cause.title}")
            }
            e.overrides.forEach { (id, changes) ->
                val target = when (id) {
                    oc.id -> "本人"
                    "_free" -> "事件补充"
                    else -> worldNames[id] ?: return@forEach
                }
                changes.forEach { (key, value) -> appendLine("$target ${field(id, key)} = $value") }
            }
        })
    }
    relations.forEachIndexed { i, r ->
        val span = TimelineMath.relationSpan(timeline.eras, timeline.events, r)
        val spanNote = listOfNotNull(
            span.startEventTitle?.let { "起于事件 $it" },
            span.endEventTitle?.let { "终于事件 $it" },
            if (span.staleStart || span.staleEnd) "所绑事件已删或无效（待确认）" else null,
        ).joinToString("，")
        record("关系 ${i + 1} · ${period(span.since, span.until)}" + if (spanNote.isNotBlank()) " · $spanNote" else "", """
            ${labels[r.fromId]} → ${labels[r.toId]}，${r.typeList.joinToString()}，强度 ${r.intensity}
            起点评价 ${r.fromView}
            终点评价 ${r.toView}
            备注 ${r.note}
        """.trimIndent())
    }
    worlds.forEach { w ->
        record("世界 · ${w.category} · ${w.title} · ${period(w.founded, w.ended)}",
            "上级 ${worldNames[w.parentId].orEmpty()} · ${w.tags.joinToString()}\n${w.describedText()}")
    }
    knowledge.forEach { note ->
        val f = note.fact
        val status = if (f.validFor(timeline)) "" else "待复核，已停用"
        val type = when (f.effectiveMode) {
            KnowledgeMode.Known -> "已知"
            KnowledgeMode.Belief -> "主观判断"
            KnowledgeMode.Rumor -> "传闻"
            KnowledgeMode.Secret -> "隐瞒"
        }
        record("$type · $status · ${period(f.from, f.until)} · ${byId[f.eventId]?.title.orEmpty()}", f.text)
    }
    answers.forEachIndexed { i, a ->
        record("问答 ${i + 1} · 未标故事时间", "${a.questionText}\n${a.answer}")
    }
    articles.forEachIndexed { i, a ->
        record("文章 ${i + 1} · ${stamp(a.stamp)} · ${a.category} · ${a.book} · ${a.title}",
            "${a.tags.joinToString()}\n${a.body}")
    }
    flush()
    val common = profile.take(COMMON).dropLastWhile { it.isHighSurrogate() }
    val requests = pages.mapIndexed { i, page ->
        LintRequest(mode = "archive", entry = mapOf("资料 ${i + 1}/${pages.size}" to page),
            digest = if (i == 0) emptyMap() else mapOf("基线节选" to common),
            rules = listOf(Prompts.ARCHIVE_GUIDE))
    }
    return ArchiveLintPlan(requests, pages.sumOf { it.length } + (pages.size - 1) * common.length,
        related.size, partial)
}
