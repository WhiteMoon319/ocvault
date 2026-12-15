package com.whitemoon319.ocvault.ui.article

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.whitemoon319.ocvault.R
import com.whitemoon319.ocvault.data.model.*
import com.whitemoon319.ocvault.ui.design.*
import com.whitemoon319.ocvault.ui.text.tr

@Composable
internal fun List<Oc>.ocOptions(): List<Pair<String, String>> {
    val fallback = tr(R.string.ed_untitled)
    return map { it.id to listOf(it.name.ifBlank { fallback }, it.subtitle).filter(String::isNotBlank).joinToString(" · ") }
}

@Composable
internal fun Timeline.eventOptions(): List<Pair<String, String>> {
    val fallback = tr(R.string.art_moment_untitled)
    return TimelineMath.sorted(eras, events).map {
        it.id to (TimelineMath.timelineStampLabel(eras, it.stamp) + " · " + it.title.ifBlank { fallback })
    }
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
    extra: Int? = null, create: () -> Unit = {}, select: (String) -> Unit,
) {
    var query by remember { mutableStateOf("") }
    val filtered = options.filter { it.second.contains(query.trim(), true) }
    OcDialog(onDismissRequest = dismiss, title = { Text(tr(label)) }, text = {
        Column {
            if (extra != null) TextButton(tr(extra), onClick = create)
            if (options.size > 5) TextField(query, { query = it }, Modifier.fillMaxWidth(),
                label = tr(R.string.work_pick_search), singleLine = true, useLabelAsPlaceholder = true)
            LazyColumn(Modifier.heightIn(max = 340.dp)) {
                if (filtered.isEmpty()) item { WorkCaption(tr(R.string.work_pick_none)) }
                items(filtered, key = { it.first }) { (id, name) ->
                    Text(name, Modifier.fillMaxWidth().clickable { select(id) }.padding(vertical = 14.dp))
                    WorkDivider()
                }
            }
        }
    }, confirmButton = { TextButton(tr(R.string.cancel), onClick = dismiss) })
}
