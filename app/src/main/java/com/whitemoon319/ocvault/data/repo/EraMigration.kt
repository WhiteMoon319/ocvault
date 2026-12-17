package com.whitemoon319.ocvault.data.repo

import com.whitemoon319.ocvault.data.model.*
import com.whitemoon319.ocvault.data.roleplay.KnowledgeNote

/** 延续时间轴的删除规则：保留年月日，改用剩余的首个纪元。空 ID 指原首纪元。 */
internal class EraMigration(private val original: Timeline, private val removed: String) {
    private val remaining = original.eras.filterNot { it.id == removed }
    init {
        require(remaining.isNotEmpty() && remaining.size == original.eras.size - 1)
    }

    private fun move(date: Stamp): Stamp =
        if (TimelineMath.eraOf(original.eras, date.eraId)?.id == removed)
            date.copy(eraId = remaining.first().id) else date

    fun timeline() = original.copy(eras = remaining, events = original.events.map {
        it.copy(stamp = move(it.stamp))
    })

    fun migrate(o: Oc) = o.copy(
        birth = o.birth?.let(::move), death = o.death?.let(::move),
        playVisibility = o.playVisibility.mapValues { (_, rule) ->
            rule.copy(from = rule.from?.let(::move), until = rule.until?.let(::move))
        },
    )
    fun migrate(n: WorldNote) = n.copy(since = n.since?.let(::move), until = n.until?.let(::move))
    fun migrate(r: Relation) = r.copy(since = r.since?.let(::move), until = r.until?.let(::move))
    fun migrate(w: WorldEntry) = w.copy(founded = w.founded?.let(::move), ended = w.ended?.let(::move))
    fun migrate(a: Article) = a.copy(stamp = a.stamp?.let(::move))
    // 来源事件发生变化时保留原摘要，仍需作者复核。
    fun migrate(n: KnowledgeNote) = n.copy(fact = n.fact.copy(
        from = move(n.fact.from), until = n.fact.until?.let(::move)))
}
