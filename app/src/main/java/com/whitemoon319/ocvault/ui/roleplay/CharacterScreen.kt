package com.whitemoon319.ocvault.ui.roleplay

import android.net.Uri
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.whitemoon319.ocvault.R
import com.whitemoon319.ocvault.data.model.*
import com.whitemoon319.ocvault.data.roleplay.*
import com.whitemoon319.ocvault.ui.VaultViewModel
import com.whitemoon319.ocvault.ui.design.*
import com.whitemoon319.ocvault.ui.settings.SettingsPageScaffold
import com.whitemoon319.ocvault.ui.text.tr
import com.whitemoon319.ocvault.ui.theme.Spacing
import com.whitemoon319.ocvault.ui.timeline.StampDialog
import com.whitemoon319.ocvault.ui.timeline.stampText
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json

private fun encode(stamp: Stamp?) = stamp?.let { Json.encodeToString(Stamp.serializer(), it) } ?: "base"

internal fun sliceRoute(project: String, id: String, stamp: Stamp?) =
    "slice/${Uri.encode(project)}/${Uri.encode(id)}/${Uri.encode(encode(stamp))}"

@Composable
internal fun CharacterScreen(
    vm: VaultViewModel, projectId: String, id: String, initial: String, onBack: () -> Unit,
) {
    val source = remember(projectId, id) { vm.characters.observe(projectId, id) }
    val read by source.collectAsStateWithLifecycle(ArchiveRead.Loading)
    val archive = (read as? ArchiveRead.Ready)?.archive
    if (archive == null) {
        SettingsPageScaffold(tr(R.string.slice_title), onBack) {
            item {
                Text(tr(when (read) {
                    ArchiveRead.Loading -> R.string.slice_loading
                    ArchiveRead.TimelineError -> R.string.slice_invalid
                    ArchiveRead.Conflict -> R.string.slice_conflict
                    else -> R.string.slice_missing
                }))
            }
        }
        return
    }
    var encoded by rememberSaveable(projectId, id) { mutableStateOf(initial) }
    var before by rememberSaveable(projectId, id) { mutableStateOf(false) }
    var picking by remember { mutableStateOf(false) }
    val at = remember(encoded) {
        if (encoded == "base") null else Json.decodeFromString(Stamp.serializer(), encoded)
    }
    val anchor = at?.let { SliceAnchor(it, before) }
    val timeline = archive.timeline
    val eras = timeline.eras
    val result by key(archive, anchor) {
        produceState<SliceResult?>(null) {
            value = withContext(Dispatchers.Default) { archive.resolve(anchor) }
        }
    }
    SettingsPageScaffold(tr(R.string.slice_title), onBack, archive.project.name) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                    OcFilterChip(at == null, { encoded = "base"; before = false },
                        { Text(tr(R.string.slice_baseline)) })
                    OcAssistChip(onClick = { picking = true }, label = {
                        Text(if (at == null) tr(R.string.slice_choose) else stampText(eras, at))
                    })
                }
                if (at != null) Row(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                    OcFilterChip(before, { before = true }, { Text(tr(R.string.slice_before)) })
                    OcFilterChip(!before, { before = false }, { Text(tr(R.string.slice_through)) })
                }
                Hint(tr(if (at == null) R.string.slice_base_hint else R.string.slice_hint))
            }
        }
        when (val state = result) {
            null -> item { Hint(tr(R.string.slice_loading)) }
            is SliceResult.Blocked -> item {
                Text(tr(when (state.reason) {
                    SliceError.INVALID_TIME -> R.string.slice_invalid
                    SliceError.BEFORE_BIRTH -> R.string.slice_unborn
                    SliceError.DECEASED -> R.string.slice_dead
                }))
            }
            is SliceResult.Ready -> {
                val slice = state.value
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                        Text(slice.name.ifBlank { tr(R.string.label_untitled) }, style = MaterialTheme.typography.headlineSmall)
                        Text(listOf(slice.role, slice.subtitle).filter(String::isNotBlank).joinToString(" · "))
                        slice.age?.let { Hint(tr(R.string.slice_age, it)) }
                        if (slice.incomplete) Text(tr(R.string.slice_partial), color = MaterialTheme.colorScheme.error)
                    }
                }
                section(R.string.slice_profile, slice.fields.filter { it.value.isNotBlank() }) {
                    Entry(it.name, it.value)
                }
                section(R.string.slice_relations, slice.relations) {
                    Entry(listOf(it.name, it.types.joinToString("、")).filter(String::isNotBlank).joinToString(" · "), it.view)
                }
                section(R.string.slice_world, slice.worlds) { Entry(it.title, it.content) }
                if (at != null) section(R.string.slice_events, slice.experiences) {
                    Entry(stampText(eras, it.stamp) + "  " + it.title, it.action)
                }
                section(R.string.slice_articles, slice.articleTitles) { Text(it.ifBlank { tr(R.string.label_untitled) }) }
                if (at != null) item {
                    Hint(tr(R.string.slice_unplaced, archive.articles.count { it.stamp == null }, archive.answers.size))
                }
            }
        }
    }
    if (picking) StampDialog(
        initial = at, eras = eras, suggestions = TimelineMath.sorted(eras, timeline.events),
        onDismiss = { picking = false }, onConfirm = { encoded = encode(it); picking = false },
    )
}

private fun <T> LazyListScope.section(title: Int, entries: List<T>, content: @Composable (T) -> Unit) {
    item {
        Column {
            Text(tr(title), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
            if (entries.isEmpty()) Hint(tr(R.string.slice_empty))
        }
    }
    items(entries) { content(it) }
}

@Composable
private fun Entry(title: String, body: String) {
    Column(verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
        Text(title.ifBlank { tr(R.string.label_untitled) }, style = MaterialTheme.typography.titleSmall)
        if (body.isNotBlank()) Text(body, style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
internal fun Hint(text: String) {
    Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}
