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

    fun timeline() = original.copy(eras = remaining,
        dayOrders = original.dayOrders.map { it.copy(day = move(it.day)) },
        events = original.events.map {
            it.copy(stamp = move(it.stamp), duration = it.duration?.let { d -> d.copy(until = d.until?.let(::move)) })
        })

    fun migrate(o: Oc) = o.copy(
        birth = o.birth?.let(::move), death = o.death?.let(::move),
        playVisibility = o.playVisibility.mapValues { (_, rule) ->
            rule.copy(from = rule.from?.let(::move), until = rule.until?.let(::move))
        },
    )
    fun migrate(n: WorldNote) = n.copy(since = n.since?.let(::move), until = n.until?.let(::move))
    fun migrate(r: Relation) = r.copy(since = r.since?.let(::move), until = r.until?.let(::move),
        phases = r.phases.map { it.copy(since = it.since?.let(::move)) })
    fun migrate(view: RelationView) = view.copy(atStamp = view.atStamp?.let(::move))
    fun migrate(w: WorldEntry) = w.copy(founded = w.founded?.let(::move), ended = w.ended?.let(::move))
    fun migrate(a: Article) = a.copy(stamp = a.stamp?.let(::move))
    // 来源事件发生变化时保留原摘要，仍需作者复核。
    fun migrate(n: KnowledgeNote) = n.copy(fact = n.fact.copy(
        from = move(n.fact.from), until = n.fact.until?.let(::move)))
}

/** An era edit can move an event without changing its Stamp. Preview exactly the migration we save. */
internal class EraChange private constructor(
    val shown: Timeline, val next: Timeline, val migration: EraMigration?,
) {
    companion object {
        fun edit(shown: Timeline, era: Era): EraChange? {
            if (era.id.isBlank() || shown.eras.count { it.id == era.id } > 1 ||
                Stamp(era.id, 1, 12, 31).reignRange(listOf(era)) == null) return null
            val eras = shown.eras.toMutableList()
            val i = eras.indexOfFirst { it.id == era.id }
            if (i < 0) eras.add(era) else eras[i] = era
            return EraChange(shown, shown.copy(eras = eras), null)
        }

        fun remove(shown: Timeline, id: String): EraChange? {
            if (shown.eras.size <= 1 || shown.eras.count { it.id == id } != 1) return null
            val migration = EraMigration(shown, id)
            return EraChange(shown, migration.timeline(), migration)
        }
    }

    val affectedDays by lazy { shown.invalidatedDays(next) }

    data class Problems(val events: List<TimelineEvent>, val relations: List<Relation>) {
        val empty get() = events.isEmpty() && relations.isEmpty()
    }

    /** Existing broken links stay repairable. Both transforms preserve the order and IDs of events. */
    fun problems(relations: List<Relation>): Problems {
        val oldTimes = DurationIndex(shown)
        val newTimes = DurationIndex(next)
        val events = shown.events.filterIndexed { i, e ->
            e.duration != null && oldTimes.period(e)?.issue == null && newTimes.period(next.events[i])?.issue != null
        }
        val oldBonds = BondIndex(shown)
        val newBonds = BondIndex(next)
        return Problems(events, relations.filter { r ->
            r.projectId == shown.projectId && oldBonds.history(r).issue == null &&
                newBonds.history(migration?.migrate(r) ?: r).issue != null
        })
    }
}
