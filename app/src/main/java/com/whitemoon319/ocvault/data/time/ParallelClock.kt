package com.whitemoon319.ocvault.data.time

/** All ticks in a group use the same relative unit. A null local tick explicitly breaks alignment. */
internal data class ClockMark(val checkpoint: Long, val localTick: Long?, val interpolateToNext: Boolean = false)

/** A new run gets a new clock. Pauses are flat sections, never a reversal within one run. */
internal class HistoryClock(marks: List<ClockMark>) {
    private val points = marks.sortedBy { it.checkpoint }

    init {
        var previous: Long? = null
        for ((index, mark) in points.withIndex()) {
            require(index == 0 || points[index - 1].checkpoint != mark.checkpoint)
            if (mark.interpolateToNext) require(mark.localTick != null && points.getOrNull(index + 1)?.localTick != null)
            val tick = mark.localTick ?: continue
            require(previous == null || tick >= previous)
            previous = tick
        }
    }

    fun at(checkpoint: Long): Long? {
        val index = points.binarySearchBy(checkpoint) { it.checkpoint }
        if (index >= 0) return points[index].localTick
        val left = points.getOrNull(-index - 2)?.takeIf { it.interpolateToNext } ?: return null
        val right = points[-index - 1]
        // Subtract after widening. Even two valid Long endpoints can be more than Long.MAX_VALUE apart.
        val span = right.checkpoint.toBigInteger() - left.checkpoint.toBigInteger()
        val elapsed = checkpoint.toBigInteger() - left.checkpoint.toBigInteger()
        val start = requireNotNull(left.localTick).toBigInteger()
        val distance = requireNotNull(right.localTick).toBigInteger() - start
        val (ticks, remainder) = (elapsed * distance).divideAndRemainder(span)
        if (remainder.signum() != 0) return null
        return (start + ticks).toLong() // bounded by the two local marks
    }

    /** Reverse lookup returns every declared checkpoint during a pause, in story order. */
    fun checkpoints(localTick: Long): List<Long> = points.filter { it.localTick == localTick }.map { it.checkpoint }
}

/** One mapping per history, shared by all of its narrative lanes. No implicit calendar alignment. */
internal class ParallelClock(val projectId: String, mappings: Map<HistoryRef, HistoryClock>) {
    private val clocks = mappings.toMap()

    init { require(projectId.isNotBlank() && clocks.keys.all { it.projectId == projectId }) }

    fun at(history: HistoryRef, checkpoint: Long): Long? = clocks[history]?.at(checkpoint)
    fun positions(checkpoint: Long): Map<HistoryRef, Long?> = clocks.mapValues { it.value.at(checkpoint) }
}
