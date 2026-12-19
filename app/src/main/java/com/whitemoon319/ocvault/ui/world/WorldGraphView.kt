package com.whitemoon319.ocvault.ui.world

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.whitemoon319.ocvault.R
import com.whitemoon319.ocvault.data.model.*
import com.whitemoon319.ocvault.data.roleplay.*
import com.whitemoon319.ocvault.ui.VaultViewModel
import com.whitemoon319.ocvault.ui.design.*
import com.whitemoon319.ocvault.ui.text.tr
import com.whitemoon319.ocvault.ui.theme.OpaqueTheme
import com.whitemoon319.ocvault.ui.theme.Spacing
import com.whitemoon319.ocvault.ui.timeline.StampField
import com.whitemoon319.ocvault.ui.timeline.stampText
import kotlinx.coroutines.launch

import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import com.whitemoon319.ocvault.ui.roleplay.Hint
import com.whitemoon319.ocvault.ui.graph.GraphEdgeDirection
import com.whitemoon319.ocvault.ui.graph.drawGraphEdge
import kotlin.math.*

@Composable
internal fun WorldGraphView(s: WorldSnapshot, focus: String, names: Map<String,String>, select: (String) -> Unit) {
    var label by remember(s) { mutableStateOf<String?>(null) }
    val labels = remember(s) { s.notes.filter { it.kind == NoteKind.Link }.associate { it.label to it.label } }
    val graph = remember(s, focus, label) { s.graph(focus,label) }
    val points = remember(graph) {
        buildMap<String,Offset> {
            put(focus, Offset.Zero)
            for (ring in 1..2) {
                val ids = graph.depth.filterValues { it == ring }.keys
                val radius = max(if (ring == 1) 140f else 300f, ids.size * 20f)
                ids.forEachIndexed { i, id ->
                    val angle = (i * 2 * PI / ids.size).toFloat()
                    put(id, Offset(cos(angle),sin(angle)) * radius)
                }
            }
        }
    }
    var zoom by remember(graph) { mutableFloatStateOf(0.85f) }
    var pan by remember(graph) { mutableStateOf(Offset.Zero) }
    HubPicker(tr(R.string.hub_filter), labels, label, true) { label = it }
    Actions {
        TextButton("−", { zoom = max(.2f, zoom / 1.3f) })
        TextButton("${(zoom*100).roundToInt()}%", { zoom = 1f; pan = Offset.Zero })
        TextButton("+", { zoom = min(3f, zoom * 1.3f) })
    }
    Hint(tr(if (graph.limited) R.string.hub_graph_cap else R.string.hub_graph_hint))
    val line = MaterialTheme.colorScheme.primary
    Box(Modifier.fillMaxWidth().height(384.dp).clipToBounds()
        .pointerInput(graph) {
            detectTransformGestures { _, delta, z, _ ->
                zoom = (zoom * z).coerceIn(.2f,3f)
                pan += delta
            }
        }, contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            for (n in graph.links) {
                fun position(id: String) = center + pan + points.getValue(id) * (density * zoom)
                val a = position(n.ownerId)
                val b = position(requireNotNull(n.targetId))
                val tint = line.copy(alpha = if (n.confirmed) .65f else .22f)
                drawGraphEdge(
                    start = a,
                    end = b,
                    direction = when {
                        n.mutual -> GraphEdgeDirection.Mutual
                        n.reverse -> GraphEdgeDirection.Reverse
                        else -> GraphEdgeDirection.Forward
                    },
                    color = tint,
                    strokeWidth = 1.5.dp.toPx(),
                    arrowLength = 8.dp.toPx(),
                    arrowWidth = 4.dp.toPx(),
                )
            }
        }
        for ((id, p) in points) {
            Text(names[id].orEmpty().ifBlank { tr(R.string.ed_untitled) },
                Modifier.offset {
                    val a = p * (density * zoom) + pan
                    IntOffset(a.x.roundToInt(), a.y.roundToInt())
                }.widthIn(max = 105.dp).background(if (id == focus) MaterialTheme.colorScheme.primaryContainer
                    else MaterialTheme.colorScheme.secondaryContainer, MaterialTheme.shapes.medium)
                    .clickable { select(id) }.padding(8.dp), maxLines = 1, overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.labelMedium)
        }
    }
}
