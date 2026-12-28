package com.whitemoon319.ocvault.ui.time

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.material3.FilterChip
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.whitemoon319.ocvault.R
import com.whitemoon319.ocvault.data.time.*
import com.whitemoon319.ocvault.ui.text.tr

@Composable
internal fun TreatyTrial(model: TrialController = viewModel(), onExit: (() -> Unit)? = null) {
    val page = model.page
    val book = model.book
    val busy = model.busy
    val active = book?.let { it.find(model.selected.orEmpty()) ?: it.main }
    BackHandler(busy || page != Page.Story && page != Page.Edit) {
        if (!busy) model.go(if (page == Page.Preview || page == Page.Dav) Page.Copies else Page.Story)
    }
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
        Column(Modifier.safeDrawingPadding().imePadding().fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            if (onExit != null && page == Page.Story) {
                TextButton(onClick = onExit, enabled = !busy, modifier = Modifier.align(Alignment.Start).testTag("previous-back")) {
                    Text(tr(R.string.lines_sample_back))
                }
            }
            if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            if (model.notice != 0) {
                Surface(color = MaterialTheme.colorScheme.secondaryContainer, modifier = Modifier.fillMaxWidth()) {
                    Text(tr(model.notice), Modifier.padding(horizontal = 18.dp, vertical = 10.dp)
                        .semantics { liveRegion = LiveRegionMode.Polite }.testTag("notice"), style = MaterialTheme.typography.bodyMedium)
                }
            }
            if (book == null || active == null) {
                if (!busy) Button(onClick = model::reload) { Text(tr(R.string.trial_retry)) }
                return@Column
            }
            val tabs = listOf(Page.Story to R.string.trial_story, Page.Compare to R.string.trial_compare, Page.Copies to R.string.trial_copies)
            if (tabs.any { it.first == page }) Row(Modifier.widthIn(max = 900.dp).fillMaxWidth().padding(10.dp, 6.dp)) {
                for ((target, label) in tabs) {
                    val colors = MaterialTheme.colorScheme
                    Surface(onClick = { model.go(target) }, enabled = !busy,
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("tab-$target"),
                        color = if (page == target) colors.primaryContainer else colors.surface,
                        shape = RoundedCornerShape(18.dp)) {
                        Box(Modifier.padding(6.dp), contentAlignment = Alignment.Center) {
                            Text(tr(label), style = MaterialTheme.typography.titleSmall)
                        }
                    }
                }
            }
            key(page, active.id) {
                val scroll = rememberScrollState()
                Column(Modifier.widthIn(max = 900.dp).fillMaxWidth().verticalScroll(scroll)
                    .padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 32.dp), Arrangement.spacedBy(14.dp)) {
                    when (page) {
                        Page.Story -> Story(book, active, model)
                        Page.Compare -> Compare(book, active, model)
                        Page.Fork -> ForkForm(book, model)
                        Page.Edit -> EndingEditor(active, model)
                        Page.Versions -> Versions(active, model)
                        Page.Copies -> Copies(book, model)
                        Page.Dav -> DavForm(book, model)
                        Page.Preview -> model.preview?.let { Preview(it, model) }
                    }
                }
            }
        }
    }
}

@Composable
private fun Masthead() {
    val colors = MaterialTheme.colorScheme
    Box(Modifier.fillMaxWidth().background(colors.primary, RoundedCornerShape(24.dp))) {
        Canvas(Modifier.matchParentSize()) {
            val w = size.width
            val h = size.height
            val ink = colors.onPrimary.copy(alpha = .2f)
            drawCircle(ink, 24.dp.toPx(), Offset(w * .84f, h * .28f))
            for (direction in listOf(-1, 1)) {
                val y = h * (.37f + direction * .14f)
                drawPath(Path().apply {
                    moveTo(w * .58f, h * .37f)
                    cubicTo(w * .8f, h * .37f, w * .74f, y, w, y)
                }, ink, style = Stroke(1.5.dp.toPx()))
                drawCircle(ink, 4.dp.toPx(), Offset(w * .94f, y))
            }
        }
        Column(Modifier.padding(20.dp), Arrangement.spacedBy(5.dp)) {
            Text(tr(R.string.trial_title) + "  /  3.0.0-alpha.1", color = colors.onPrimary, style = MaterialTheme.typography.labelMedium)
            Text(tr(R.string.trial_name), color = colors.onPrimary, style = MaterialTheme.typography.headlineMedium)
            Text(tr(R.string.trial_subtitle), color = colors.onPrimary, style = MaterialTheme.typography.bodySmall)
            Text(tr(R.string.trial_trial), color = colors.onPrimary.copy(alpha = .86f), style = MaterialTheme.typography.labelMedium)
        }
    }
}

@Composable
internal fun Panel(content: @Composable ColumnScope.() -> Unit) {
    Surface(Modifier.fillMaxWidth(), shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.surfaceContainerLow) {
        Column(Modifier.padding(16.dp), Arrangement.spacedBy(10.dp), content = content)
    }
}

@Composable
internal fun StoryTrack.label() = if (history == Treaty.main) tr(R.string.trial_main) else name

@Composable
internal fun cutLabel(cut: TimeAnchor): String = tr(when (cut) {
    Treaty.cuts[0] -> R.string.trial_cut_bm
    Treaty.cuts[1] -> R.string.trial_cut_am
    Treaty.cuts[2] -> R.string.trial_cut_bl
    else -> R.string.trial_cut_al
})

@Composable
internal fun TrackState(track: StoryTrack) {
    val role = if (track.base.people.getValue("a").role == "盟使") R.string.trial_envoy else R.string.trial_clerk
    val bond = when {
        track.allied -> R.string.trial_allied
        "bond" in track.base.people.getValue("a").bonds -> R.string.trial_ended
        else -> R.string.trial_separate
    }
    val first = tr(if (track.alive) R.string.trial_living else R.string.trial_dead)
    val country = tr(if (track.countryExists) R.string.trial_exists else R.string.trial_fallen)
    val knowledge = tr(if (track.knowsLetter) R.string.trial_known else R.string.trial_unknown)
    Text("$first · ${tr(role)} · ${tr(bond)}\n$country · $knowledge", style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.testTag("state-${track.id}"))
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ChooseLine(tracks: List<StoryTrack>, active: StoryTrack, model: TrialController) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        for (track in tracks) FilterChip(selected = track.id == active.id,
            onClick = { model.select(track) }, enabled = !model.busy,
            label = { Text(track.label()) }, modifier = Modifier.testTag("line-${track.id}"))
    }
}

@Composable
private fun Story(book: TrialBook, active: StoryTrack, model: TrialController) {
    Masthead()
    if (book.tracks.size > 1) {
        Text(tr(R.string.trial_lines), style = MaterialTheme.typography.titleSmall)
        ChooseLine(book.tracks, active, model)
    }
    Panel {
        val root = active == book.main
        Text(active.label(), style = MaterialTheme.typography.titleLarge)
        Text(if (root) tr(R.string.trial_original) else cutLabel(active.base.cut) + " · " + tr(R.string.trial_fixed),
            color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelLarge)
        if (active.base.past.events.isEmpty()) Text(tr(R.string.trial_no_past))
        for (event in active.base.past.events) {
            val meet = event.id == "meet"
            HorizontalDivider()
            Text(tr(if (meet) R.string.trial_meet else R.string.trial_letter), style = MaterialTheme.typography.titleMedium)
            Text(tr(if (meet) R.string.trial_meet_desc else R.string.trial_letter_desc), style = MaterialTheme.typography.bodyMedium)
        }
        if (book.tracks.size == 1) Text(tr(R.string.trial_first), color = MaterialTheme.colorScheme.primary)
        OutlinedButton(onClick = { model.go(Page.Fork) }, enabled = !model.busy,
            modifier = Modifier.fillMaxWidth().testTag("fork")) { Text(tr(R.string.trial_fork)) }
    }
    EndingCard(active, model)
}

@Composable
internal fun EndingCard(track: StoryTrack, model: TrialController? = null) {
    Panel {
        Text(track.label(), style = MaterialTheme.typography.titleLarge)
        if (track.history != Treaty.main) Text(cutLabel(track.base.cut), style = MaterialTheme.typography.labelLarge)
        Text(tr(R.string.trial_ending), color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.titleSmall)
        Text(track.ending?.text ?: tr(R.string.trial_empty), Modifier.testTag("text-${track.id}"))
        HorizontalDivider()
        TrackState(track)
        if (model != null) {
            Button(onClick = { model.edit(track.ending) }, enabled = !model.busy,
                modifier = Modifier.fillMaxWidth().testTag("edit")) {
                Text(tr(if (track.ending == null) R.string.trial_write else R.string.trial_edit))
            }
            if (track.versions.size > 1) TextButton(onClick = { model.go(Page.Versions) }, enabled = !model.busy) {
                Text(tr(R.string.trial_history))
            }
        }
    }
}

@Composable
private fun Compare(book: TrialBook, active: StoryTrack, model: TrialController) {
    val branches = book.tracks.drop(1)
    if (branches.isEmpty()) {
        Text(tr(R.string.trial_first))
        Button(onClick = { model.go(Page.Fork) }) { Text(tr(R.string.trial_fork)) }
        return
    }
    val other = if (active == book.main) branches.first() else active
    Text(tr(R.string.trial_choose), style = MaterialTheme.typography.titleLarge)
    ChooseLine(branches, other, model)
    Text(tr(R.string.trial_both), style = MaterialTheme.typography.bodyMedium)
    BoxWithConstraints(Modifier.fillMaxWidth().testTag("comparison")) {
        if (maxWidth >= 568.dp) Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(Modifier.weight(1f)) { EndingCard(book.main) }
            Box(Modifier.weight(1f)) { EndingCard(other) }
        } else Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            EndingCard(book.main)
            EndingCard(other)
        }
    }
}
