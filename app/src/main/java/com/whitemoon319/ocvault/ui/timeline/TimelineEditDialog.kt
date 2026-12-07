package com.whitemoon319.ocvault.ui.timeline

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ArrowDropDown
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.whitemoon319.ocvault.R
import com.whitemoon319.ocvault.data.model.Era
import com.whitemoon319.ocvault.data.model.Oc
import com.whitemoon319.ocvault.data.model.Stamp
import com.whitemoon319.ocvault.data.model.TimelineEvent
import com.whitemoon319.ocvault.data.model.TimelineMath
import com.whitemoon319.ocvault.data.model.WorldEntry
import com.whitemoon319.ocvault.ui.text.tr

/**
 * 事件编辑。
 *
 * 覆盖面板分两段，这是刻意的：
 *
 *  1. **改现有字段** —— 名字、定位、角色定位，以及角色自己的自定义词条。
 *     点一下填好，存进 `overrides[id][字段名]`。好处是能直接对上角色本体：
 *     「这一刻他叫李二郎」改的就是 `name`，而不是另起一个自由字段让同一个东西
 *     出现两次。
 *  2. **自由补充** —— 任意键值。用来装「这个人的名字是新的，身份体系里还没这一栏」
 *     这种情况：`曾用名 / 李二郎`。它不会被误当成角色字段，显示时单独一行。
 *
 * 为什么不像其他编辑页那样自动保存：这里一次改动有三块（时间、标题、覆盖），
 * 自动保存会在拖动年份的过程中反复落库，而且没有「我填完了」这个明确时刻。
 * 显式的保存按钮在这个场景里更合适。
 */
@Composable
internal fun TimelineEditDialog(
    initial: TimelineEvent,
    eras: List<Era>,
    ocs: List<Oc>,
    worlds: List<WorldEntry>,
    onDismiss: () -> Unit,
    onSave: (TimelineEvent) -> Unit,
    onDelete: (() -> Unit)?,
) {
    var eraId by remember(initial.id) {
        mutableStateOf(initial.stamp.eraId.ifBlank { eras.firstOrNull()?.id.orEmpty() })
    }
    var year by remember(initial.id) { mutableStateOf(initial.stamp.year.toString()) }
    var month by remember(initial.id) { mutableStateOf(initial.stamp.month.toString()) }
    var day by remember(initial.id) { mutableStateOf(initial.stamp.day.toString()) }
    var title by remember(initial.id) { mutableStateOf(initial.title) }
    var note by remember(initial.id) { mutableStateOf(initial.note) }

    /*
     * 覆盖表用普通的 MutableMap 包在 state 里，而不是 mutableStateMapOf：
     * 编辑期间它是一个整体（保存才生效），用不着逐键触发重组。
     */
    var overrides by remember(initial.id) {
        mutableStateOf(initial.overrides.mapValues { it.value.toMutableMap() })
    }
    var freeRows by remember(initial.id) {
        mutableStateOf(initial.overrides["_free"].orEmpty().toList())
    }
    var targetId by remember(initial.id) { mutableStateOf("") }
    var editingField by remember(initial.id) { mutableStateOf<String?>(null) }

    val stamp = Stamp(
        eraId = eraId,
        year = year.toLongOrNull() ?: 0L,
        month = month.toIntOrNull()?.coerceIn(0, 12) ?: 0,
        day = day.toIntOrNull()?.coerceIn(0, 31) ?: 0,
    )

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(if (initial.title.isBlank()) tr(R.string.tl_add) else initial.title)
        },
        text = {
            Column(
                Modifier.heightIn(max = 460.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    stampText(eras, stamp),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                )

                /* ── 时间：纪元 + 年月日 ── */
                Row(verticalAlignment = Alignment.CenterVertically) {
                    var expanded by remember { mutableStateOf(false) }
                    val eraName = TimelineMath.eraOf(eras, eraId)?.name ?: tr(R.string.tl_eras)
                    Box {
                        TextButton(onClick = { expanded = true }) {
                            Text(eraName)
                            Icon(
                                Icons.Outlined.ArrowDropDown,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                            eras.forEach { era ->
                                DropdownMenuItem(
                                    text = { Text(era.name) },
                                    onClick = { eraId = era.id; expanded = false },
                                )
                            }
                        }
                    }
                    OutlinedTextField(
                        value = year,
                        onValueChange = { year = it.filter(Char::isDigit) },
                        label = { Text(tr(R.string.tl_year)) },
                        singleLine = true,
                        modifier = Modifier.width(96.dp),
                    )
                    Spacer(Modifier.width(6.dp))
                    OutlinedTextField(
                        value = month,
                        onValueChange = { month = it.filter(Char::isDigit).take(2) },
                        label = { Text(tr(R.string.tl_month)) },
                        singleLine = true,
                        modifier = Modifier.width(76.dp),
                    )
                    Spacer(Modifier.width(6.dp))
                    OutlinedTextField(
                        value = day,
                        onValueChange = { day = it.filter(Char::isDigit).take(2) },
                        label = { Text(tr(R.string.tl_day)) },
                        singleLine = true,
                        modifier = Modifier.width(76.dp),
                    )
                }

                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text(tr(R.string.tl_event_title)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = note,
                    onValueChange = { note = it },
                    label = { Text(tr(R.string.tl_event_note)) },
                    minLines = 2,
                    modifier = Modifier.fillMaxWidth(),
                )

                /* ── 覆盖：先选目标 ── */
                Text(tr(R.string.tl_overrides), style = MaterialTheme.typography.titleSmall)

                var pickOpen by remember { mutableStateOf(false) }
                Box {
                    TextButton(onClick = { pickOpen = true }) {
                        val picked = ocs.firstOrNull { it.id == targetId }?.name
                            ?: worlds.firstOrNull { it.id == targetId }?.title
                            ?: tr(R.string.tl_pick_target)
                        Text(picked, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Icon(
                            Icons.Outlined.ArrowDropDown,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                    DropdownMenu(expanded = pickOpen, onDismissRequest = { pickOpen = false }) {
                        ocs.forEach { oc ->
                            DropdownMenuItem(
                                text = { Text(oc.name.ifBlank { oc.subtitle.ifBlank { "…" } }) },
                                onClick = { targetId = oc.id; pickOpen = false },
                            )
                        }
                        worlds.forEach { w ->
                            DropdownMenuItem(
                                text = { Text("${w.category} · ${w.title.ifBlank { "…" }}") },
                                onClick = { targetId = w.id; pickOpen = false },
                            )
                        }
                    }
                }

                if (targetId.isNotBlank()) {
                    val oc = ocs.firstOrNull { it.id == targetId }
                    val world = worlds.firstOrNull { it.id == targetId }
                    /*
                     * 「无标题」这个兜底文案在 remember **外面**取。
                     *
                     * tr() 是 @Composable，而 remember 的 calculation 不是 composable
                     * 上下文 —— 在它内部调用会直接编译失败（Calculation block 里不允许
                     * Composable 调用）。这是这套代码里最常见的坑之一。
                     */
                    val untitled = tr(R.string.ed_untitled)
                    val candidates = remember(targetId, oc, world, untitled) {
                        buildList {
                            if (oc != null) {
                                add("name" to oc.name.ifBlank { untitled })
                                add("subtitle" to (oc.subtitle.ifBlank { "—" }))
                                add("role" to oc.role)
                                oc.fields.forEach { f -> if (f.name.isNotBlank()) add(f.name to f.value) }
                            }
                            if (world != null) {
                                add("title" to world.title)
                                add("category" to world.category)
                                add("content" to world.content.take(30))
                            }
                        }
                    }
                    val current = overrides[targetId].orEmpty()
                    /* 已经覆盖过的字段排在前面，一眼看出「这一刻变了什么」 */
                    val sorted = candidates.sortedBy { if (current.containsKey(it.first)) 0 else 1 }
                    sorted.forEach { (field, baseline) ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            AssistChip(
                                onClick = { editingField = field },
                                label = {
                                    Text(
                                        if (current.containsKey(field)) "$field = ${current[field]}"
                                        else field,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                },
                            )
                            if (current.containsKey(field)) {
                                IconButton(
                                    onClick = {
                                        val m = overrides[targetId]?.toMutableMap() ?: return@IconButton
                                        m.remove(field)
                                        overrides = overrides + (targetId to m)
                                    },
                                    modifier = Modifier.size(32.dp),
                                ) {
                                    Icon(
                                        Icons.Outlined.Close,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp),
                                    )
                                }
                            }
                            Spacer(Modifier.width(2.dp))
                            Text(
                                tr(R.string.tl_override_baseline, baseline),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }

                /* ── 自由补充 ── */
                Text(tr(R.string.tl_free), style = MaterialTheme.typography.titleSmall)
                freeRows.forEachIndexed { index, pair ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        OutlinedTextField(
                            value = pair.first,
                            onValueChange = { v ->
                                freeRows = freeRows.toMutableList().also { it[index] = v to pair.second }
                            },
                            label = { Text(tr(R.string.tl_free_key)) },
                            singleLine = true,
                            modifier = Modifier.width(120.dp),
                        )
                        Spacer(Modifier.width(6.dp))
                        OutlinedTextField(
                            value = pair.second,
                            onValueChange = { v ->
                                freeRows = freeRows.toMutableList().also { it[index] = pair.first to v }
                            },
                            label = { Text(tr(R.string.tl_free_value)) },
                            singleLine = true,
                            modifier = Modifier.weight(1f),
                        )
                        IconButton(onClick = {
                            freeRows = freeRows.toMutableList().also { it.removeAt(index) }
                        }) {
                            Icon(Icons.Outlined.Close, contentDescription = null, modifier = Modifier.size(16.dp))
                        }
                    }
                }
                TextButton(onClick = { freeRows = freeRows + ("" to "") }) {
                    Text(tr(R.string.tl_add_row))
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                /* 自由行落到 `_free` 这个保留 key 下，和真实条目 id 不会撞（id 是 uuid） */
                val merged = overrides
                    .filterValues { it.isNotEmpty() }
                    .toMutableMap()
                val free = freeRows.filter { it.first.isNotBlank() }
                    .associate { it.first to it.second }
                /* value 类型是 MutableMap，associate 给的是只读 Map —— 要 toMutableMap() */
                if (free.isNotEmpty()) merged["_free"] = free.toMutableMap() else merged.remove("_free")
                onSave(
                    initial.copy(
                        stamp = stamp,
                        title = title.trim(),
                        note = note,
                        overrides = merged,
                    )
                )
            }) { Text(tr(R.string.tl_save)) }
        },
        dismissButton = {
            Row {
                if (onDelete != null) {
                    TextButton(onClick = onDelete) { Text(tr(R.string.tl_delete)) }
                }
                TextButton(onClick = onDismiss) { Text(tr(R.string.tl_cancel)) }
            }
        },
    )

    /* 字段值输入。独立一个 dialog，避免在列表里塞一堆输入框把高度撑爆 */
    editingField?.let { field ->
        val baseline = ocs.firstOrNull { it.id == targetId }?.let { oc ->
            when (field) {
                "name" -> oc.name
                "subtitle" -> oc.subtitle
                "role" -> oc.role
                else -> oc.fields.firstOrNull { it.name == field }?.value.orEmpty()
            }
        } ?: worlds.firstOrNull { it.id == targetId }?.let { w ->
            when (field) {
                "title" -> w.title
                "category" -> w.category
                "content" -> w.content
                else -> ""
            }
        }.orEmpty()

        var value by remember(field, targetId) {
            mutableStateOf(overrides[targetId]?.get(field) ?: baseline)
        }
        AlertDialog(
            onDismissRequest = { editingField = null },
            title = { Text(field) },
            text = {
                Column {
                    OutlinedTextField(
                        value = value,
                        onValueChange = { value = it },
                        label = { Text(tr(R.string.tl_free_value)) },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Text(
                        tr(R.string.tl_override_baseline, baseline),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val m = overrides[targetId]?.toMutableMap() ?: mutableMapOf()
                    m[field] = value
                    overrides = overrides + (targetId to m)
                    editingField = null
                }) { Text(tr(R.string.tl_save)) }
            },
            dismissButton = {
                TextButton(onClick = { editingField = null }) { Text(tr(R.string.tl_cancel)) }
            },
        )
    }
}