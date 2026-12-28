package com.whitemoon319.ocvault.ui.time

import androidx.compose.runtime.*
import com.whitemoon319.ocvault.R
import com.whitemoon319.ocvault.data.model.TimelineEvent
import com.whitemoon319.ocvault.data.time.*
import com.whitemoon319.ocvault.ui.design.*
import com.whitemoon319.ocvault.ui.text.tr

@Composable internal fun CausePanel(c: DeskContext) {
    val b = c.book
    Small(tr(R.string.mt_story_hint))
    for (cause in c.studio.causes.filter { it.from.line == b.selected || it.to.line == b.selected }) key(cause.id) {
        HorizontalDivider()
        val current = remember(b, c.main) { cause.current(b, c.main) }
        for ((index, point) in listOf(cause.from, cause.to).withIndex()) {
            val line = b.line(point.line)
            val label = tr(if (index == 0) R.string.mt_story_from else R.string.mt_story_to)
            val title = "$label · ${line.label()} · ${point.event.caption(line.axis(c.main))}"
            if (current) TextButton(title, { c.vm.projectLines.locate(b, point, c.leave) }) else Small(title)
        }
        if (!current) Small(tr(R.string.mt_changed))
        Text(cause.text)
        var deleting by remember { mutableStateOf(false) }
        if (deleting) Actions {
            TextButton(tr(R.string.label_cancel), { deleting = false })
            Apply(R.string.mt_story_remove, "cause-remove-${cause.id}", !c.busy) { c.commit { b.removeCause(cause) } }
        } else TextButton(tr(R.string.label_delete), { deleting = true })
    }
    Section(tr(R.string.mt_story_from))
    var from by remember { mutableStateOf(c.event) }
    EventPicks(c.line, c.main, from, "cause-from") { from = it }
    val source = from ?: return
    Section(tr(R.string.mt_story_to))
    var lineId by remember { mutableStateOf(b.selected) }
    Actions { for (line in b.lines) Pick(line.label(), line.id == lineId, "cause-line-${line.id}") { lineId = line.id } }
    val line = b.lines.find { it.id == lineId } ?: return
    var to by remember(line.id) { mutableStateOf<TimelineEvent?>(null) }
    EventPicks(line, c.main, to, "cause-to") { to = it }
    val target = to ?: return
    val left = Focus(c.line.id, source)
    val right = Focus(line.id, target)
    val valid = remember(b, c.main, left, right) {
        StoryCause("", left, right, "").current(b, c.main) && b.studio.causes.none {
            it.from.line == left.line && it.to.line == right.line && it.from.event.id == source.id && it.to.event.id == target.id
        }
    }
    if (!valid) return Small(tr(R.string.mt_story_unavailable))
    var text by remember(left, right) { mutableStateOf("") }
    Input(text, tr(R.string.mt_story_body), "cause-text") { if (it.length <= 24000) text = it }
    Apply(R.string.mt_story_save, "cause-save", text.isNotBlank() && !c.busy) {
        val original = text
        c.commit { b.connectCause(c.main, left, right, original) }
    }
}
