package com.whitemoon319.ocvault.ui.article

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.Sort
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.whitemoon319.ocvault.R
import com.whitemoon319.ocvault.ui.design.*
import com.whitemoon319.ocvault.ui.text.tr

internal enum class WorkTab(val label: Int, val action: Int) {
    Chapters(R.string.chapter_list, R.string.chapter_new),
    Outline(R.string.chapter_outlines, R.string.work_add_plan),
    Plot(R.string.work_plot, R.string.work_add_event),
    Cast(R.string.work_cast, R.string.work_add_oc),
    Clues(R.string.work_clues, R.string.work_add_clue),
}

@Composable
internal fun WorkHeader(
    title: String, words: Int, hasWork: Boolean, tab: WorkTab, select: (WorkTab) -> Unit,
    onBack: () -> Unit, add: () -> Unit, search: () -> Unit, manage: () -> Unit,
    details: () -> Unit, filtered: Boolean, export: (() -> Unit)?, trash: () -> Unit,
    reverse: Boolean, reverseOrder: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    var more by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth().statusBarsPadding().padding(top = 6.dp)) {
        Row(Modifier.fillMaxWidth().heightIn(min = 58.dp).padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically) {
            IconButton(onBack, Modifier.size(48.dp)) {
                Icon(Icons.AutoMirrored.Outlined.ArrowBack, tr(R.string.ed_back))
            }
            Column(Modifier.weight(1f).clickable(enabled = hasWork, onClick = details),
                horizontalAlignment = Alignment.CenterHorizontally) {
                Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(tr(R.string.art_words_n, words), style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant)
            }
            IconButton(add, Modifier.size(48.dp)) {
                Icon(Icons.Outlined.Add, tr(tab.action), Modifier.size(30.dp)
                    .background(colors.primary, CircleShape).padding(3.dp), tint = colors.onPrimary)
            }
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Row(Modifier.weight(1f).horizontalScroll(rememberScrollState()).selectableGroup()) {
                WorkTab.entries.forEach { item ->
                    if (item == WorkTab.Clues && !hasWork) return@forEach
                    val active = item == tab
                    Column(Modifier.selectable(active, role = Role.Tab, onClick = { select(item) })
                        .sizeIn(minWidth = 48.dp, minHeight = 48.dp).padding(horizontal = 7.dp),
                        verticalArrangement = Arrangement.Bottom, horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(tr(item.label), style = MaterialTheme.typography.titleMedium,
                            fontWeight = if (active) FontWeight.Bold else FontWeight.Normal,
                            color = if (active) colors.onSurface else colors.onSurfaceVariant)
                        Spacer(Modifier.height(9.dp))
                        Spacer(Modifier.width(16.dp).height(3.dp)
                            .background(if (active) colors.primary else Color.Transparent, CircleShape))
                    }
                }
            }
            if (tab == WorkTab.Chapters) IconButton(reverseOrder, Modifier.size(48.dp)) {
                Icon(Icons.AutoMirrored.Outlined.Sort, tr(if (reverse) R.string.work_forward else R.string.work_reverse),
                    Modifier.rotate(if (reverse) 180f else 0f), tint = if (reverse) colors.primary else colors.onSurface)
            }
            Box {
                IconButton({ more = true }, Modifier.size(48.dp)) {
                    Icon(Icons.Outlined.MoreHoriz, tr(R.string.proj_more_cd))
                }
                OcDropdownMenu(more, { more = false }) {
                    if (hasWork) WorkAction(R.string.work_settings) { more = false; details() }
                    WorkAction(R.string.work_find) { more = false; search() }
                    WorkAction(R.string.work_volumes) { more = false; manage() }
                    if (export != null) WorkAction(if (filtered) R.string.work_export_filtered else R.string.work_export) { more = false; export() }
                    WorkAction(R.string.work_trash) { more = false; trash() }
                }
            }
        }
        WorkDivider()
    }
}

@Composable
internal fun WorkAction(label: Int, action: () -> Unit) {
    OcDropdownMenuItem(text = { Text(tr(label)) }, onClick = action)
}

@Composable
internal fun WorkDivider() {
    HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = .5f))
}

@Composable
internal fun WorkFilters(labels: List<Int>, selected: Int, change: (Int) -> Unit) {
    val colors = MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp)
        .selectableGroup(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        labels.forEachIndexed { i, label ->
            val active = i == selected
            Box(Modifier.selectable(active, role = Role.RadioButton, onClick = { change(i) })
                .heightIn(min = 48.dp), contentAlignment = Alignment.Center) {
                Text(tr(label), Modifier.background(if (active) colors.inverseSurface else colors.surfaceVariant.copy(alpha = .48f),
                    RoundedCornerShape(6.dp)).padding(horizontal = 9.dp, vertical = 5.dp),
                    style = MaterialTheme.typography.labelMedium,
                    color = if (active) colors.inverseOnSurface else colors.onSurfaceVariant)
            }
        }
    }
}

@Composable
internal fun WorkEmpty(label: Int, action: Int, add: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Column(Modifier.fillMaxWidth().padding(horizontal = 28.dp, vertical = 64.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Box(Modifier.size(86.dp), contentAlignment = Alignment.Center) {
            Spacer(Modifier.size(76.dp).background(colors.primary.copy(alpha = .07f), CircleShape))
            Icon(Icons.Outlined.AutoStories, null, Modifier.size(40.dp), tint = colors.primary.copy(alpha = .65f))
            Icon(Icons.Outlined.AutoAwesome, null, Modifier.align(Alignment.TopEnd).size(21.dp), tint = colors.tertiary)
        }
        Text(tr(label), color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        TextButton(tr(action), onClick = add)
    }
}
