package com.whitemoon319.ocvault.ui.world

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import com.whitemoon319.ocvault.ui.theme.Spacing
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.whitemoon319.ocvault.R
import com.whitemoon319.ocvault.data.model.*
import com.whitemoon319.ocvault.data.roleplay.WorldSnapshot
import com.whitemoon319.ocvault.ui.design.Text
import com.whitemoon319.ocvault.ui.design.TextButton
import com.whitemoon319.ocvault.ui.text.tr

/** Eight neighbours per page; the full searchable list below remains the accessible alternative. */
@Composable
internal fun WorldNetwork(s: WorldSnapshot, focus: String, onFocus: (String) -> Unit) {
    val rows = remember(s, focus) {
        s.adjacent[focus].orEmpty().filter { it.kind == NoteKind.Link && (it.ownerId == focus || it.targetId == focus) }
    }
    if (rows.isEmpty()) return
    val names = remember(s) {
        s.entries.mapValues { it.value.title } + s.eventNames + s.cast.associate { it.id to it.name } +
            s.docs.associate { it.id to it.title }
    }
    var expanded by remember { mutableStateOf(false) }
    TextButton(tr(if (expanded) R.string.hub_small_graph else R.string.hub_big_graph), { expanded = !expanded })
    if (expanded) {
        WorldGraphView(s, focus, names, onFocus)
        return
    }
    var page by remember(s, focus) { mutableIntStateOf(0) }
    val last = rows.lastIndex / 8
    val frame = rows.subList(page * 8, minOf(page * 8 + 8, rows.size))
    val line = MaterialTheme.colorScheme.outlineVariant
    val slots = listOf(0 to 1, 2 to 1, 1 to 0, 1 to 2, 0 to 0, 2 to 2, 2 to 0, 0 to 2)
    Column(verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
        if (last > 0) Row(horizontalArrangement = Arrangement.spacedBy(Spacing.sm), verticalAlignment = Alignment.CenterVertically) {
            TextButton("‹", { page-- }, enabled = page > 0)
            Text("${page + 1} / ${last + 1}")
            TextButton("›", { page++ }, enabled = page < last)
        }
        Box(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), contentAlignment = Alignment.Center) {
            Box(Modifier.size(336.dp, 228.dp)) {
                Canvas(Modifier.fillMaxSize()) {
                    frame.indices.forEach { i ->
                        val (x,y) = slots[i]
                        drawLine(line, center, Offset(size.width * (x + .5f) / 3f, size.height * (y + .5f) / 3f), 2.dp.toPx())
                    }
                }
                Text(names[focus].orEmpty().ifBlank { tr(R.string.ed_untitled) },
                    Modifier.align(Alignment.Center).widthIn(max = 100.dp)
                        .background(MaterialTheme.colorScheme.primaryContainer, MaterialTheme.shapes.medium).padding(10.dp),
                    maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleSmall)
                frame.forEachIndexed { i, n ->
                    val (x,y) = slots[i]
                    val peer = if (focus == n.ownerId) n.targetId!! else n.ownerId
                    val direction = if (n.mutual) "↔" else if ((focus == n.ownerId) != n.reverse) "→" else "←"
                    Column(Modifier.offset((x * 112 + 5).dp, (y * 76 + 8).dp).width(102.dp)
                        .background(MaterialTheme.colorScheme.secondaryContainer, MaterialTheme.shapes.medium)
                        .clickable { onFocus(peer) }.padding(8.dp)) {
                        Text(names[peer].orEmpty().ifBlank { tr(R.string.ed_untitled) }, maxLines = 1,
                            overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall)
                        Text(direction + " " + n.label, maxLines = 1, overflow = TextOverflow.Ellipsis,
                            style = MaterialTheme.typography.labelSmall)
                    }
                }
            }
        }
    }
}
