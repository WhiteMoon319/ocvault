package com.whitemoon319.ocvault.ui.time

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.*
import androidx.compose.material3.FilterChip
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.whitemoon319.ocvault.R
import com.whitemoon319.ocvault.data.time.*
import com.whitemoon319.ocvault.ui.text.tr

@Composable
internal fun SubHeader(title: String, busy: Boolean, onBack: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(title, Modifier.weight(1f), style = MaterialTheme.typography.headlineSmall)
        TextButton(onClick = onBack, enabled = !busy, modifier = Modifier.testTag("back")) { Text(tr(R.string.trial_back)) }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ForkForm(book: TrialBook, model: TrialController) {
    val suggestion = tr(R.string.trial_suggest)
    var name by rememberSaveable { mutableStateOf("") }
    var point by rememberSaveable { mutableIntStateOf(Treaty.cuts.indexOf(Treaty.defaultCut)) }
    val cut = Treaty.cuts[point]
    val clean = name.trim()
    val valid = clean.validBranchName() && book.tracks.none { it.name == clean }
    SubHeader(tr(R.string.trial_fork), model.busy) { model.go(Page.Story) }
    Text(tr(R.string.trial_fork_intro))
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Treaty.cuts.forEachIndexed { index, anchor ->
            FilterChip(point == index, { point = index }, { Text(cutLabel(anchor)) },
                enabled = !model.busy, modifier = Modifier.testTag("cut-$index"))
        }
    }
    OutlinedTextField(name, { name = it }, Modifier.fillMaxWidth().testTag("name"),
        label = { Text(tr(R.string.trial_fork_name)) }, placeholder = { Text(suggestion) },
        singleLine = true, enabled = !model.busy, isError = name.isNotEmpty() && !valid)
    if (name.isNotEmpty() && !valid) Text(tr(R.string.trial_name_bad), color = MaterialTheme.colorScheme.error)
    Panel {
        Text(tr(R.string.trial_preview), style = MaterialTheme.typography.titleMedium)
        val base = Treaty.bases.getValue(cut)
        val past = base.past.events.map { tr(if (it.id == "meet") R.string.trial_meet else R.string.trial_letter) }
        Text(if (past.isEmpty()) tr(R.string.trial_no_past) else past.joinToString(" → "))
        TrackState(StoryTrack(Treaty.main.copy(trackId = "preview_only"), clean, base, emptyList()))
    }
    Button(onClick = { model.fork(book, clean, cut) }, enabled = valid && !model.busy,
        modifier = Modifier.fillMaxWidth().testTag("fork-confirm")) { Text(tr(R.string.trial_fork_ok)) }
}

@Composable
private fun Effect(label: String, checked: Boolean, tag: String, enabled: Boolean, change: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag(tag)
        .toggleable(value = checked, enabled = enabled, role = Role.Checkbox, onValueChange = change), verticalAlignment = Alignment.CenterVertically) {
        Checkbox(checked, null, enabled = enabled)
        Spacer(Modifier.width(12.dp))
        Text(label)
    }
}

@Composable
internal fun EndingEditor(track: StoryTrack, model: TrialController) {
    val old = model.editing ?: Outcome("", false, false, false)
    var text by rememberSaveable { mutableStateOf(old.text) }
    var death by rememberSaveable { mutableStateOf(old.death) }
    var ended by rememberSaveable { mutableStateOf(old.allianceEnds) }
    var fall by rememberSaveable { mutableStateOf(old.fall) }
    var discard by rememberSaveable { mutableStateOf(false) }
    val value = Outcome(text, death, ended, fall)
    val back = { if (value == old) model.go(Page.Story) else discard = true }
    BackHandler(!model.busy) { back() }
    SubHeader(track.label(), model.busy, back)
    Text(tr(R.string.trial_ending), color = MaterialTheme.colorScheme.primary)
    OutlinedTextField(text, { text = it }, Modifier.fillMaxWidth().testTag("ending-input"),
        label = { Text(tr(R.string.trial_field)) }, enabled = !model.busy, minLines = 5, maxLines = 14,
        isError = text.length > 12000, supportingText = { Text("${text.length} / 12000") })
    Panel {
        Text(tr(R.string.trial_effects), style = MaterialTheme.typography.titleMedium)
        Effect(tr(R.string.trial_death), death, "death", !model.busy) { death = it }
        if ("bond" in track.base.people.getValue("a").bonds)
            Effect(tr(R.string.trial_break), ended, "break", !model.busy) { ended = it }
        Effect(tr(R.string.trial_fall), fall, "fall", !model.busy) { fall = it }
    }
    Button(onClick = { model.write(track, value) }, modifier = Modifier.fillMaxWidth().testTag("save"),
        enabled = text.length <= 12000 && text.validStoryText() && !model.busy && value != track.ending) {
        Text(tr(R.string.trial_save, track.label()))
    }
    if (discard) AlertDialog(onDismissRequest = { discard = false }, title = { Text(tr(R.string.trial_discard)) },
        confirmButton = { TextButton(onClick = { model.go(Page.Story) }) { Text(tr(R.string.trial_leave)) } },
        dismissButton = { TextButton(onClick = { discard = false }) { Text(tr(R.string.trial_stay)) } })
}

@Composable
internal fun Versions(track: StoryTrack, model: TrialController) {
    SubHeader(tr(R.string.trial_history), model.busy) { model.go(Page.Story) }
    for (index in track.versions.indices.reversed()) {
        val version = track.versions[index]
        Panel {
            Text(tr(R.string.trial_revision, index + 1), style = MaterialTheme.typography.titleMedium)
            Text(version.value.text)
            TrackState(track.copy(versions = listOf(version)))
            OutlinedButton(onClick = { model.edit(version.value) }) { Text(tr(R.string.trial_use_old)) }
        }
    }
}
