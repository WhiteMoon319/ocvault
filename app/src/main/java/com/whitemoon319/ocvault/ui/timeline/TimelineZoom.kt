package com.whitemoon319.ocvault.ui.timeline

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.flow.first
import kotlin.math.abs
import kotlin.math.roundToInt

/** Keep the same fraction of a measured row under the fingers, including after text wraps. */
internal data class RowAnchor(val key: Any, val fraction: Float, val y: Float) {
    fun delta(top: Int, height: Int) = top + height * fraction - y
}

@Stable
internal class TimelineZoom(val list: LazyListState, private val factor: MutableFloatState) {
    val scale get() = factor.floatValue
    val percent get() = (scale * 100).roundToInt()
    private var anchor: RowAnchor? = null
    private var previousLayout: Any? = null

    fun resize(value: Float, y: Float, start: Boolean) {
        val next = value.coerceIn(.65f, 1.75f).let { if (abs(it - 1f) < .005f) 1f else it }
        val info = list.layoutInfo
        if (start || anchor == null) {
            val row = info.visibleItemsInfo.firstOrNull { y >= it.offset && y < it.offset + it.size }
            anchor = row?.let { RowAnchor(it.key, (y - it.offset) / it.size, y) }
        }
        if (scale == next) return
        previousLayout = info
        factor.floatValue = next
        val ref = anchor ?: return
        val item = info.visibleItemsInfo.find { it.key == ref.key } ?: return
        // Request a remeasure in the same frame. Never transform the list's viewport.
        list.requestScrollToItem(item.index, (ref.fraction * item.size - ref.y).roundToInt())
    }

    suspend fun settle() {
        val ref = anchor ?: return
        val old = previousLayout ?: return
        val info = snapshotFlow { list.layoutInfo }.first { it !== old }
        val item = info.visibleItemsInfo.find { it.key == ref.key } ?: return
        val distance = ref.delta(item.offset, item.size)
        if (abs(distance) >= .5f) list.dispatchRawDelta(distance)
        previousLayout = null
    }
}

@Composable internal fun rememberTimelineZoom(list: LazyListState): TimelineZoom {
    val factor = rememberSaveable { mutableFloatStateOf(1f) }
    val zoom = remember(list) { TimelineZoom(list, factor) }
    LaunchedEffect(zoom, zoom.scale) { zoom.settle() }
    return zoom
}

// Keep targets and popups at the system density, even in the compact overview.
internal val LocalTimelineControls = staticCompositionLocalOf<Density?> { null }

@Composable internal fun ScaledEvent(zoom: TimelineZoom, content: @Composable () -> Unit) {
    val base = LocalDensity.current
    val adjusted = remember(base, zoom.scale) { Density(base.density * zoom.scale, base.fontScale) }
    CompositionLocalProvider(LocalTimelineControls provides base, LocalDensity provides adjusted, content = content)
}

internal fun Modifier.timelinePinch(zoom: TimelineZoom) = pointerInput(zoom) {
    val minimum = 24.dp.toPx()
    awaitEachGesture {
        awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
        var captured = false
        var start = true
        var initial = 0f
        var initialScale = 1f
        var focus = 0f
        do {
            val event = awaitPointerEvent(PointerEventPass.Initial)
            val down = event.changes.filter { it.pressed }
            if (down.size >= 2) captured = true
            if (captured) event.changes.forEach { it.consume() }
            if (down.size != 2 || down.any { !it.previousPressed }) {
                initial = 0f
                start = true
                continue
            }
            val (a, b) = down
            if (initial == 0f) {
                val span = (a.previousPosition - b.previousPosition).getDistance()
                if (span < minimum) continue
                initial = span
                initialScale = zoom.scale
                focus = (a.previousPosition.y + b.previousPosition.y) / 2f
            }
            val span = (a.position - b.position).getDistance()
            if (start && abs(span - initial) < viewConfiguration.touchSlop) continue
            zoom.resize(initialScale * span / initial, focus, start)
            start = false
        } while (event.changes.any { it.pressed })
    }
}
