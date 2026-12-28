package com.whitemoon319.ocvault.ui.time

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.Alignment
import com.whitemoon319.ocvault.ui.folio.Mark
import com.whitemoon319.ocvault.ui.folio.Glyph
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.whitemoon319.ocvault.BuildConfig
import com.whitemoon319.ocvault.R
import com.whitemoon319.ocvault.data.model.*
import com.whitemoon319.ocvault.data.time.*
import com.whitemoon319.ocvault.ui.VaultViewModel
import com.whitemoon319.ocvault.ui.design.*
import com.whitemoon319.ocvault.ui.text.tr
import com.whitemoon319.ocvault.ui.timeline.stampText

internal enum class Desk(val title: Int) {
    Home(R.string.mt_home), Clock(R.string.mt_clock), Reset(R.string.mt_reset), Cast(R.string.mt_cast),
    Link(R.string.mt_link), Cut(R.string.mt_cut), Scene(R.string.mt_scene), Chat(R.string.mt_chat), File(R.string.mt_file)
}

internal class DeskContext(val vm: VaultViewModel, val book: ProjectLines, val main: Timeline,
    val names: Map<String, String>, val articles: List<Article>, val relations: List<Relation>,
    val focus: String?, val busy: Boolean, val leave: () -> Unit) {
    val line get() = book.active
    val studio get() = book.studio
    val events = line.axis(main).chronological()
    val event get() = events.firstOrNull { it.id == focus } ?: events.lastOrNull()
    fun commit(close: Boolean = false, action: () -> ProjectLines) {
        vm.projectLines.run(book, { if (close) leave() }) { it.applyChange(book, main, action()) }
    }
    fun select(id: String) = vm.projectLines.run(book, leave) { it.select(book, id) }
}

@Composable internal fun Small(text: String) {
    Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}
@Composable internal fun Section(text: String) {
    Text(text, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
}
@Composable internal fun Pick(text: String, selected: Boolean, tag: String = "", onClick: () -> Unit) {
    OcFilterChip(selected, onClick, { Text(text) }, if (tag.isEmpty()) Modifier else Modifier.testTag(tag))
}
@Composable internal fun Apply(label: Int, tag: String, enabled: Boolean = true, click: () -> Unit) {
    Button(onClick = click, modifier = Modifier.testTag(tag), enabled = enabled) { Text(tr(label)) }
}
@Composable internal fun Input(text: String, label: String, tag: String, change: (String) -> Unit) {
    TextField(text, change, Modifier.fillMaxWidth().testTag(tag), label = label, maxLines = 4)
}
@Composable internal fun TimelineEvent.caption(axis: Timeline): String =
    title.ifBlank { stampText(axis.eras, stamp) }

@Composable internal fun EventPicks(line: ProjectLine, main: Timeline, current: TimelineEvent?, tag: String,
    click: (TimelineEvent) -> Unit) {
    val axis = line.axis(main)
    val options = axis.chronological()
    if (options.isEmpty()) Small(tr(R.string.mt_no_event))
    else Actions {
        for ((i, event) in options.withIndex()) Pick("${i + 1} · ${event.caption(axis)}", event == current,
            "$tag-${event.id}") { click(event) }
    }
}
