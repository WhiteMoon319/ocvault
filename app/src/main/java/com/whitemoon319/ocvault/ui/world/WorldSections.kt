package com.whitemoon319.ocvault.ui.world

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import kotlinx.coroutines.launch
import com.whitemoon319.ocvault.ui.VaultViewModel
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.whitemoon319.ocvault.R
import com.whitemoon319.ocvault.data.model.*
import com.whitemoon319.ocvault.ui.design.*
import com.whitemoon319.ocvault.ui.text.tr
import com.whitemoon319.ocvault.ui.theme.OpaqueTheme
import com.whitemoon319.ocvault.ui.theme.Spacing

internal fun LazyListScope.worldSections(
    entry: WorldEntry, baseline: Boolean, timeline: Timeline, vm: VaultViewModel, root: String?, templates: List<WorldNote>, update: (WorldEntry) -> Unit,
) {
    item("section-tools") {
        Column {
            Text(tr(R.string.section_heading), style = MaterialTheme.typography.titleMedium)
            if (baseline) {
                SectionTools(entry, update)
                Templates(vm, entry, root, templates, update)
            }
            else Text(tr(R.string.section_moment), style = MaterialTheme.typography.bodySmall)
        }
    }
    itemsIndexed(entry.sections, key = { _, section -> section.key }) { index, section ->
        var folded by rememberSaveable(section.id) { mutableStateOf(false) }
        var editing by remember(section.id) { mutableStateOf(false) }
        Column {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                Row(Modifier.weight(1f).clickable { folded = !folded }.padding(vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Icon(if (folded) Icons.Outlined.ExpandMore else Icons.Outlined.ExpandLess,
                        contentDescription = tr(if (folded) R.string.section_open else R.string.section_fold))
                    Text(section.title, modifier = Modifier.padding(start = Spacing.xs),
                        style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                if (baseline) {
                    IconButton(onClick = { update(entry.moveSection(section.id, -1)) }, enabled = index > 0) {
                        Icon(Icons.Outlined.KeyboardArrowUp, contentDescription = tr(R.string.ed_move_up))
                    }
                    IconButton(onClick = { update(entry.moveSection(section.id, 1)) }, enabled = index < entry.sections.lastIndex) {
                        Icon(Icons.Outlined.KeyboardArrowDown, contentDescription = tr(R.string.ed_move_down))
                    }
                    IconButton(onClick = { editing = true }) {
                        Icon(Icons.Outlined.Edit, contentDescription = tr(R.string.section_change))
                    }
                }
            }
            if (!folded) {
                TextField(value = section.body,
                    onValueChange = { update(entry.editSection(section.copy(body = it))) },
                    label = tr(R.string.section_body, section.title), useLabelAsPlaceholder = true,
                    modifier = Modifier.fillMaxWidth(), minLines = 3, maxLines = 16)
            }
        }
        if (editing && baseline) SectionDialog(entry, section, timeline.sectionInUse(entry.id, section.key),
            dismiss = { editing = false }, update = update)
    }
}

@Composable
private fun SectionTools(entry: WorldEntry, update: (WorldEntry) -> Unit) {
    var custom by remember { mutableStateOf(false) }
    var country by remember { mutableStateOf(false) }
    val labels = tr(R.string.section_presets).split('、')
    val available = labels.filter { title -> entry.sections.none { it.title.equals(title, true) } }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
        OcAssistChip({ custom = true }, { Text(tr(R.string.section_add)) })
        if (available.isNotEmpty()) OcAssistChip({ country = true }, { Text(tr(R.string.section_country)) })
    }
    if (custom) SectionDialog(entry, null, false, { custom = false }, update)
    if (country) {
        var chosen by remember { mutableStateOf(available.take(4)) }
        OpaqueTheme {
            OcDialog(
                onDismissRequest = { country = false },
                title = { Text(tr(R.string.section_country)) },
                text = {
                    Column(Modifier.heightIn(max = 360.dp).verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                        Text(tr(R.string.section_choose))
                        if (entry.sections.isEmpty()) CompatibilityNote()
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                            available.forEach { name ->
                                val on = name in chosen
                                OcFilterChip(on, { chosen = if (on) chosen - name else chosen + name }, { Text(name) })
                            }
                        }
                    }
                },
                confirmButton = {
                    TextButton(tr(R.string.section_apply), onClick = {
                        update(entry.addSections(available.filter { it in chosen }))
                        country = false
                    }, enabled = chosen.isNotEmpty())
                },
                dismissButton = { TextButton(tr(R.string.label_cancel), onClick = { country = false }) },
            )
        }
    }
}

@Composable
private fun CompatibilityNote() {
    Text(tr(R.string.section_compat), style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun SectionDialog(
    entry: WorldEntry, section: WorldSection?, protected: Boolean,
    dismiss: () -> Unit, update: (WorldEntry) -> Unit,
) {
    var name by remember { mutableStateOf(section?.title.orEmpty()) }
    var deleting by remember { mutableStateOf(false) }
    val duplicate = entry.sections.any { it.id != section?.id && it.title.equals(name.trim(), true) }
    OpaqueTheme {
        if (deleting && section != null) {
            OcDialog(
                onDismissRequest = dismiss,
                title = { Text(tr(R.string.ed_delete_title, section.title)) },
                text = { Text(tr(R.string.section_delete)) },
                confirmButton = {
                    OcTextButtonEx(tr(R.string.ed_delete), {
                        update(entry.copy(sections = entry.sections.filterNot { it.id == section.id }))
                        dismiss()
                    }, enabled = !protected, contentColor = MaterialTheme.colorScheme.error)
                },
                dismissButton = { TextButton(tr(R.string.label_cancel), onClick = dismiss) },
            )
        } else {
            OcDialog(
                onDismissRequest = dismiss,
                title = { Text(tr(if (section == null) R.string.section_add else R.string.section_change)) },
                text = {
                    Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                        TextField(name, { name = it }, Modifier.fillMaxWidth(), label = tr(R.string.section_title), singleLine = true)
                        if (duplicate) Text(tr(R.string.section_duplicate), color = MaterialTheme.colorScheme.error)
                        if (section == null && entry.sections.isEmpty()) CompatibilityNote()
                        if (section != null) {
                            if (protected) Text(tr(R.string.section_protected), style = MaterialTheme.typography.bodySmall)
                            else OcTextButtonEx(tr(R.string.ed_delete), { deleting = true }, contentColor = MaterialTheme.colorScheme.error)
                        }
                    }
                },
                confirmButton = {
                    TextButton(tr(R.string.section_apply), onClick = {
                        update(if (section == null) entry.addSections(listOf(name))
                            else entry.editSection(section.copy(title = name.trim())))
                        dismiss()
                    }, enabled = name.isNotBlank() && !duplicate)
                },
                dismissButton = { TextButton(tr(R.string.label_cancel), onClick = dismiss) },
            )
        }
    }
}

@Composable
private fun Templates(vm: VaultViewModel, entry: WorldEntry, root: String?, custom: List<WorldNote>, update: (WorldEntry) -> Unit) {
    val builtIn = tr(R.string.hub_presets).split('；').map { it.substringBefore(" · ") to it.substringAfter(" · ").split('、') }
    val options = builtIn + custom.map { it.label to it.fields() }
    var picking by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    var name by remember { mutableStateOf("") }
    var failed by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    FlowRow(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
        OcAssistChip({ picking = true }, { Text(tr(R.string.hub_templates)) })
        if (root != null && entry.sections.isNotEmpty()) OcAssistChip({ saving = true },
            { Text(tr(R.string.hub_save_template)) })
    }
    if (!picking && !saving) return
    OpaqueTheme {
        OcDialog(onDismissRequest = { if (!busy) { picking = false; saving = false } },
            title = { Text(tr(if (saving) R.string.hub_save_template else R.string.hub_templates)) },
            text = {
                LazyColumn(Modifier.heightIn(max = 360.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    item { Text(tr(R.string.hub_template_hint)) }
                    if (saving) item {
                        TextField(name, { name = it }, Modifier.fillMaxWidth(), label = tr(R.string.hub_heading), singleLine = true)
                        if (failed) Text(tr(R.string.hub_changed))
                    } else {
                        if (entry.sections.isEmpty()) item { CompatibilityNote() }
                        items(options.size) { i ->
                            val (label, titles) = options[i]
                            Column(Modifier.fillMaxWidth().clickable {
                                update(entry.addSections(titles))
                                picking = false
                            }.padding(vertical = 8.dp)) {
                                Text(label, color = MaterialTheme.colorScheme.primary)
                                Text(titles.joinToString(" · "), style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }
            },
            confirmButton = {
                if (saving && root != null) TextButton(tr(R.string.hub_save), {
                    busy = true
                    scope.launch {
                        val note = WorldNote(projectId = entry.projectId, rootId = root, ownerId = root,
                            kind = NoteKind.Template, label = name.trim(), text = entry.sections.joinToString("\n") { it.title })
                        failed = !runCatching { vm.changeWorldNote(null, note) }.getOrDefault(false)
                        busy = false
                        saving = failed
                        if (!failed) name = ""
                    }
                }, enabled = !busy && name.isNotBlank() && name.length <= 120 &&
                    options.none { it.first.equals(name.trim(), true) })
            }, dismissButton = { TextButton(tr(R.string.label_cancel), { saving = false; picking = false }, enabled = !busy) })
    }
}
