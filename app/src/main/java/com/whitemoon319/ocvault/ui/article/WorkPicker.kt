package com.whitemoon319.ocvault.ui.article

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Alignment
import androidx.compose.ui.semantics.Role
import com.whitemoon319.ocvault.ui.theme.Spacing
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.whitemoon319.ocvault.R
import com.whitemoon319.ocvault.data.model.*
import com.whitemoon319.ocvault.ui.design.*
import com.whitemoon319.ocvault.ui.text.tr

internal fun List<Pair<String, String>>.distinctLabels(): List<Pair<String, String>> {
    val counts = groupingBy { it.second }.eachCount()
    val suffixes = groupingBy { (id, title) -> title to id.takeLast(8) }.eachCount()
    return map { (id, title) ->
        val suffix = id.takeLast(8)
        id to when {
            counts[title] == 1 -> title
            suffixes[title to suffix] == 1 -> "$title · $suffix"
            else -> "$title · $id"
        }
    }
}

@Composable
internal fun List<Oc>.ocOptions(): List<Pair<String, String>> {
    val fallback = tr(R.string.ed_untitled)
    return map { it.id to listOf(it.name.ifBlank { fallback }, it.subtitle).filter(String::isNotBlank).joinToString(" · ") }.distinctLabels()
}

@Composable
internal fun Timeline.eventOptions(): List<Pair<String, String>> {
    val fallback = tr(R.string.art_moment_untitled)
    return TimelineMath.sorted(eras, events).map {
        it.id to (TimelineMath.timelineStampLabel(eras, it.stamp) + " · " + it.title.ifBlank { fallback })
    }.distinctLabels()
}

@Composable
internal fun List<Article>.chapterOptions(): List<Pair<String, String>> {
    val fallback = tr(R.string.art_untitled)
    return mapIndexed { i, a ->
        a.id to ("${i + 1}   " + listOf(a.book, a.title.ifBlank { fallback }).filter(String::isNotBlank).joinToString(" › "))
    }
}

@Composable
internal fun WorkPicker(
    label: Int, options: List<Pair<String, String>>, dismiss: () -> Unit,
    extra: Int? = null, create: () -> Unit = {},
    checked: List<String>? = null, details: Map<String, String> = emptyMap(),
    select: (String) -> Unit,
) {
    var query by rememberSaveable(label) { mutableStateOf("") }
    val filtered = options.filter { (id, name) ->
        name.contains(query.trim(), true) || details[id]?.contains(query.trim(), true) == true
    }
    OcDialog(onDismissRequest = dismiss, title = { Text(tr(label)) }, text = {
        Column(verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
            if (extra != null) TextButton(tr(extra), onClick = create)
            if (options.isNotEmpty() || query.isNotEmpty()) TextField(query, { query = it }, Modifier.fillMaxWidth(),
                label = tr(R.string.work_pick_search), singleLine = true, useLabelAsPlaceholder = true)
            LazyColumn(Modifier.weight(1f, fill = false).heightIn(max = 340.dp)) {
                if (filtered.isEmpty()) item { WorkEmpty(R.string.work_pick_none, icon = Icons.Outlined.SearchOff) }
                items(filtered, key = { it.first }) { (id, name) ->
                    val on = checked?.contains(id) == true
                    val tap = if (checked == null) Modifier.clickable { select(id) }
                        else Modifier.toggleable(on, role = Role.Checkbox) { select(id) }
                    Row(Modifier.fillMaxWidth().then(tap).heightIn(min = 48.dp).padding(vertical = Spacing.sm),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.md)) {
                        if (checked != null) Icon(if (on) Icons.Outlined.CheckBox else Icons.Outlined.CheckBoxOutlineBlank,
                            null, tint = if (on) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
                        Column(Modifier.weight(1f)) {
                            Text(name, style = MaterialTheme.typography.bodyLarge)
                            details[id]?.takeIf { it.isNotBlank() }?.let {
                                Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                    WorkDivider()
                }
            }
        }
    }, confirmButton = { TextButton(tr(if (checked == null) R.string.cancel else R.string.label_close), onClick = dismiss) })
}
