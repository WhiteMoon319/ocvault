package com.whitemoon319.ocvault.ui.article

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.shape.CircleShape
import com.whitemoon319.ocvault.ui.theme.Spacing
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
    title: String, words: Int, hasWork: Boolean, missing: Boolean, tab: WorkTab, select: (WorkTab) -> Unit,
    onBack: () -> Unit, add: () -> Unit, search: () -> Unit, manage: () -> Unit,
    details: () -> Unit, filtered: Boolean, export: (() -> Unit)?, trash: () -> Unit,
    reverse: Boolean, reverseOrder: () -> Unit, proof: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    var more by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth().statusBarsPadding().padding(top = Spacing.md)) {
        Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(horizontal = Spacing.sm),
            verticalAlignment = Alignment.CenterVertically) {
            IconButton(onBack, Modifier.size(48.dp)) {
                Icon(Icons.AutoMirrored.Outlined.ArrowBack, tr(R.string.ed_back))
            }
            Column(Modifier.weight(1f).heightIn(min = 48.dp).clickable(enabled = hasWork, onClick = details),
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(tr(R.string.art_words_n, words), style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant)
            }
            if (!missing) IconButton(add, Modifier.size(48.dp)) {
                Icon(Icons.Outlined.Add, tr(if (!hasWork && (tab == WorkTab.Cast || tab == WorkTab.Plot)) R.string.chapter_new else tab.action), tint = colors.primary)
            } else Spacer(Modifier.size(48.dp))
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = Spacing.sm), verticalAlignment = Alignment.CenterVertically) {
            Row(Modifier.weight(1f).horizontalScroll(rememberScrollState()).selectableGroup(),
                horizontalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                WorkTab.entries.forEach { item ->
                    if (missing && item != WorkTab.Chapters || item == WorkTab.Clues && !hasWork) return@forEach
                    val active = item == tab
                    val reveal = remember(item) { BringIntoViewRequester() }
                    LaunchedEffect(active, reveal) { if (active) reveal.bringIntoView() }
                    Column(Modifier.bringIntoViewRequester(reveal).selectable(active, role = Role.Tab, onClick = { select(item) })
                        .sizeIn(minWidth = 48.dp, minHeight = 48.dp).padding(horizontal = Spacing.sm),
                        verticalArrangement = Arrangement.Bottom, horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(tr(item.label), style = MaterialTheme.typography.titleMedium,
                            fontWeight = if (active) FontWeight.Bold else FontWeight.Normal,
                            color = if (active) colors.onSurface else colors.onSurfaceVariant)
                        Spacer(Modifier.height(Spacing.sm))
                        Spacer(Modifier.width(Spacing.lg).height(3.dp)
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
                    if (!missing) WorkAction(R.string.work_volumes) { more = false; manage() }
                    if (!missing) WorkAction(R.string.proof_menu) { more = false; proof() }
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
    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
}

@Composable
internal fun WorkFilters(labels: List<Int>, selected: Int, change: (Int) -> Unit) {
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())
            .padding(horizontal = Spacing.listHorizontal, vertical = Spacing.sm).selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
    ) {
        labels.forEachIndexed { i, label ->
            OcFilterChip(selected = i == selected, onClick = { change(i) }, label = { Text(tr(label)) })
        }
    }
}

@Composable
internal fun WorkEmpty(
    label: Int, action: Int? = null, hint: Int? = null,
    icon: androidx.compose.ui.graphics.vector.ImageVector = Icons.Outlined.AutoStories,
    add: () -> Unit = {},
) {
    val colors = MaterialTheme.colorScheme
    Column(Modifier.fillMaxWidth().padding(horizontal = Spacing.lg, vertical = Spacing.xxl),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
        Icon(icon, null, Modifier.size(48.dp), tint = colors.primary)
        if (hint != null) Text(tr(hint), style = MaterialTheme.typography.titleMedium,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        Text(tr(label), color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        if (action != null) TextButton(tr(action), onClick = add)
    }
}
