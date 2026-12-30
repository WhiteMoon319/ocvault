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
import com.whitemoon319.ocvault.ui.design.OcDialog
import com.whitemoon319.ocvault.ui.design.LinearProgressIndicator
import com.whitemoon319.ocvault.ui.design.OcAssistChip
import com.whitemoon319.ocvault.ui.design.OcDropdownMenu
import com.whitemoon319.ocvault.ui.design.OcDropdownMenuItem
import com.whitemoon319.ocvault.ui.design.Icon
import com.whitemoon319.ocvault.ui.design.IconButton
import androidx.compose.material3.MaterialTheme
import com.whitemoon319.ocvault.ui.design.TextField
import com.whitemoon319.ocvault.ui.design.Text
import com.whitemoon319.ocvault.ui.design.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import com.whitemoon319.ocvault.ui.roleplay.guardedExit
import com.whitemoon319.ocvault.ui.roleplay.formValue
import com.whitemoon319.ocvault.data.model.DurationIndex
import com.whitemoon319.ocvault.data.model.EventOrder
import com.whitemoon319.ocvault.data.model.SceneIndex
import com.whitemoon319.ocvault.data.model.Timeline
import com.whitemoon319.ocvault.data.model.DayOrder
import com.whitemoon319.ocvault.data.model.invalidatedDays
import com.whitemoon319.ocvault.ui.article.eventOptions
import com.whitemoon319.ocvault.data.model.PendingEvent
import com.whitemoon319.ocvault.data.model.invalidatedOrders
import com.whitemoon319.ocvault.data.model.invalidatedBonds
import com.whitemoon319.ocvault.data.model.Relation
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.whitemoon319.ocvault.R
import com.whitemoon319.ocvault.ui.theme.OpaqueTheme
import com.whitemoon319.ocvault.ui.theme.Spacing
import com.whitemoon319.ocvault.ui.design.OcTextButtonEx
import com.whitemoon319.ocvault.data.model.Era
import com.whitemoon319.ocvault.data.model.Oc
import com.whitemoon319.ocvault.data.model.Stamp
import com.whitemoon319.ocvault.data.model.CountryReigns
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
    /** 全部事件：用来选「前置原因」，排除自己 */
    events: List<TimelineEvent>,
    worlds: List<WorldEntry>,
    onDismiss: () -> Unit,
    onSave: (TimelineEvent) -> Unit,
    onDelete: (() -> Unit)?,
    saving: Boolean = false,
    tables: List<CountryReigns> = emptyList(),
    relations: List<Relation> = emptyList(),
    pendingEvents: List<PendingEvent> = emptyList(),
    dayOrders: List<DayOrder> = emptyList(),
) = OpaqueTheme {
    var eraId by rememberSaveable(initial.id) {
        mutableStateOf(initial.stamp.eraId.ifBlank { eras.firstOrNull()?.id.orEmpty() })
    }
    var year by rememberSaveable(initial.id) { mutableStateOf(initial.stamp.year.toString()) }
    var month by rememberSaveable(initial.id) { mutableStateOf(initial.stamp.month.toString()) }
    var day by rememberSaveable(initial.id) { mutableStateOf(initial.stamp.day.toString()) }
    var title by rememberSaveable(initial.id) { mutableStateOf(initial.title) }
    var note by rememberSaveable(initial.id) { mutableStateOf(initial.note) }
    /* 「谁干了什么」—— 和下面的 overrides（谁变成了什么）是两件事 */
    var actorIds by rememberSaveable(initial.id) { mutableStateOf(initial.actorIds) }
    var action by rememberSaveable(initial.id) { mutableStateOf(initial.action) }
    var causeIds by rememberSaveable(initial.id) { mutableStateOf(initial.causeIds) }
    var group by rememberSaveable(initial.id) { mutableStateOf(initial.group) }

    /*
     * 覆盖表用普通的 MutableMap 包在 state 里，而不是 mutableStateMapOf：
     * 编辑期间它是一个整体（保存才生效），用不着逐键触发重组。
     */
    var overrides by rememberSaveable(initial.id) {
        mutableStateOf(initial.overrides.mapValues { it.value.toMutableMap() })
    }
    var freeRows by rememberSaveable(initial.id) {
        mutableStateOf(initial.overrides["_free"].orEmpty().toList())
    }
    var targetId by rememberSaveable(initial.id) { mutableStateOf("") }
    var editingField by rememberSaveable(initial.id) { mutableStateOf<String?>(null) }

    val stamp = Stamp(
        eraId = eraId,
        year = year.toLongOrNull() ?: 0L,
        month = month.toIntOrNull()?.coerceIn(0, 12) ?: 0,
        day = day.toIntOrNull()?.coerceIn(0, 31) ?: 0,
    )

    var duration by androidx.compose.runtime.key(initial.id) { formValue { initial.duration } }
    var bounds by androidx.compose.runtime.key(initial.id) { formValue { initial.orderBounds } }
    val axis = remember(eras, events, pendingEvents, dayOrders) {
        Timeline(eras = eras, events = events, pendingEvents = pendingEvents, dayOrders = dayOrders)
    }
    val affectedDays = remember(axis, initial, stamp, causeIds, overrides, freeRows) {
        val merged = overrides.filterValues { it.isNotEmpty() }.toMutableMap()
        val free = freeRows.filter { it.first.isNotBlank() }.associate { it.first to it.second }
        if (free.isNotEmpty()) merged["_free"] = free.toMutableMap() else merged.remove("_free")
        val next = initial.copy(stamp = stamp, causeIds = causeIds, overrides = merged)
        axis.invalidatedDays(axis.copy(events = events.filterNot { it.id == initial.id } + next))
    }
    val removedDays = remember(axis, initial) {
        axis.invalidatedDays(axis.copy(events = events.filterNot { it.id == initial.id }))
    }
    val orderIndex = remember(axis, initial.id) { SceneIndex(axis.copy(events = events.filterNot { it.id == initial.id })) }
    val orderIssue = bounds?.let { orderIndex.problem(it, stamp) }
    val affected = remember(axis, initial.id, stamp) { axis.invalidatedOrders(initial.id, stamp) }
    val durations = remember(eras, events) { DurationIndex(eras, events) }
    val period = durations.period(initial.copy(stamp = stamp, duration = duration))
    val invalidated = remember(initial.id, stamp, durations) {
        val proposed = DurationIndex(eras, events.map { if (it.id == initial.id) it.copy(stamp = stamp) else it })
        events.firstOrNull { it.duration?.endEventId == initial.id && durations.period(it)?.issue == null &&
            proposed.period(it)?.issue != null }
    }
    val bondIssues = remember(initial.id, stamp, durations, relations) {
        invalidatedBonds(eras, events, initial.id, stamp, relations)
    }
    var confirmDelete by rememberSaveable(initial.id) { mutableStateOf(false) }
    val dirty = bounds != initial.orderBounds || duration != initial.duration || title != initial.title || note != initial.note || action != initial.action ||
        actorIds != initial.actorIds || causeIds != initial.causeIds || group != initial.group ||
        overrides != initial.overrides || freeRows != initial.overrides["_free"].orEmpty().toList() ||
        eraId != initial.stamp.eraId.ifBlank { eras.firstOrNull()?.id.orEmpty() } ||
        year != initial.stamp.year.toString() || month != initial.stamp.month.toString() || day != initial.stamp.day.toString()
    val refs = remember(initial.id, events, tables, relations) { eventReferences(initial.id, events, tables, relations) }
    val close = guardedExit(dirty, saving, close = onDismiss)
    OcDialog(
        onDismissRequest = close,
        title = {
            Text(if (initial.title.isBlank()) tr(R.string.tl_add) else initial.title)
        },
        text = {
            if (saving) LinearProgressIndicator() else Column(
                Modifier.heightIn(max = 460.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(Spacing.sm),
            ) {
                Text(
                    stampText(eras, stamp),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                )

                ReignLookup(eras, tables, worlds, ocs) { date ->
                    eraId = date.eraId
                    year = date.year.toString()
                    month = date.month.toString()
                    day = date.day.toString()
                }
                /* ── 时间：纪元 + 年月日 ── */
                Row(verticalAlignment = Alignment.CenterVertically) {
                    var expanded by remember { mutableStateOf(false) }
                    val eraName = TimelineMath.eraOf(eras, eraId)?.name ?: tr(R.string.tl_eras)
                    Box {
                        OcTextButtonEx(eraName, onClick = { expanded = true })
                        OcDropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                            eras.forEach { era ->
                                OcDropdownMenuItem(
                                    text = { Text(era.name) },
                                    onClick = { eraId = era.id; expanded = false },
                                )
                            }
                        }
                    }
                    TextField(
                        value = year,
                        onValueChange = { year = it.filter(Char::isDigit) },
                        label = tr(R.string.tl_year),
                        singleLine = true,
                        modifier = Modifier.weight(1.3f),
                    )
                    Spacer(Modifier.width(Spacing.tight))
                    TextField(
                        value = month,
                        onValueChange = { month = it.filter(Char::isDigit).take(2) },
                        label = tr(R.string.tl_month),
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                    )
                    Spacer(Modifier.width(Spacing.tight))
                    TextField(
                        value = day,
                        onValueChange = { day = it.filter(Char::isDigit).take(2) },
                        label = tr(R.string.tl_day),
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                    )
                }

                val options = orderIndex.axis.eventOptions().filter { orderIndex.event(it.first) != null }
                if (options.isNotEmpty() || bounds != null) {
                    OrderFields(bounds ?: EventOrder(), options, !saving) {
                        bounds = it.takeUnless { order -> order == EventOrder() }
                    }
                    if (orderIssue != null) ReignHint(orderWarning(orderIssue), true)
                }
                OrderWarning(eras, affectedDays)
                if (affected.isNotEmpty()) {
                    ReignHint(tr(R.string.order_dependency), true)
                    affected.forEach { ReignHint(it, true) }
                }
                DurationControls(initial, eras, events, duration, period) { duration = it }
                EventDependents(initial.id, refs, ocs, bondIssues)
                if (invalidated != null) ReignHint(invalidated.title + " · " + tr(R.string.bond_reverse), true)
                TextField(
                    value = title,
                    onValueChange = { title = it },
                    label = tr(R.string.tl_event_title),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("timeline-title"),
                )
                /*
                 * ── 谁干了什么 ────────────────────────────────────────
                 *
                 * 这一块和下面的「覆盖」是两件事：
                 * 这里记动作（谁在场、做了什么），覆盖记状态（谁的哪个字段
                 * 变成了什么）。作者往往只需要前者 —— 一件事发生了，但谁的
                 * 档案字段都没改。
                 */
                TextField(
                    value = action,
                    onValueChange = { action = it },
                    label = tr(R.string.tl_event_action),
                    useLabelAsPlaceholder = true,
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                if (ocs.isNotEmpty()) {
                    Text(
                        tr(R.string.tl_event_actors),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Column {
                        ocs.forEach { oc ->
                            val on = oc.id in actorIds
                            OcAssistChip(
                                onClick = {
                                    actorIds = if (on) actorIds - oc.id else actorIds + oc.id
                                },
                                label = {
                                    Text(
                                        oc.name.ifBlank { tr(R.string.ed_untitled) } +
                                            if (on) " ✓" else ""
                                    )
                                },
                                modifier = Modifier.padding(end = Spacing.sm, bottom = Spacing.xs),
                            )
                        }
                    }
                }
                TextField(
                    value = group,
                    onValueChange = { group = it },
                    label = tr(R.string.tl_event_group),
                    useLabelAsPlaceholder = true,
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                val candidates = remember(events, eras, initial.id) {
                    TimelineMath.sorted(eras, events.filter { it.id != initial.id })
                }
                if (candidates.isNotEmpty()) {
                    Text(
                        tr(R.string.tl_event_cause),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Column {
                        candidates.forEach { ev ->
                            val on = ev.id in causeIds
                            OcAssistChip(
                                onClick = {
                                    causeIds = if (on) causeIds - ev.id else causeIds + ev.id
                                },
                                label = {
                                    Text(
                                        ev.title.ifBlank {
                                            TimelineMath.timelineStampLabel(eras, ev.stamp)
                                        } + if (on) " ✓" else ""
                                    )
                                },
                                modifier = Modifier.padding(end = Spacing.sm, bottom = Spacing.xs),
                            )
                        }
                    }
                }
TextField(
                    value = note,
                    onValueChange = { note = it },
                    label = tr(R.string.tl_event_note),
                    minLines = 2,
                    modifier = Modifier.fillMaxWidth(),
                )

                /*
                 * 字段覆盖面板已经搬走了。
                 *
                 * 某个时刻他叫什么、性格如何、经历过什么 —— 那是角色（或世界条目）
                 * 在那一刻的状态，应该在角色页选好时间点再改。放在这里等于逼用户
                 * 「先进到某个时间点，再去填一个人」，两处入口迟早会打架。
                 */
                Text(
                    tr(R.string.tl_edit_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = {
            TextButton(tr(R.string.tl_save), enabled = !saving && invalidated == null && bondIssues.isEmpty() &&
                affectedDays.isEmpty() && affected.isEmpty() && orderIssue == null && period?.issue == null && validStampInput(year, month, day, eras, eraId), onClick = {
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
                        duration = duration,
                        orderBounds = bounds,
                        title = title.trim(),
                        actorIds = actorIds,
                        action = action.trim(),
                        causeIds = causeIds,
                        group = group.trim(),
                        note = note,
                        overrides = merged,
                    )
                )
            })
        },
        dismissButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                if (onDelete != null) {
                    TextButton(tr(R.string.tl_delete), enabled = !saving, onClick = { confirmDelete = true })
                }
                TextButton(tr(R.string.tl_cancel), enabled = !saving, onClick = close)
            }
        },
    )

    if (confirmDelete && onDelete != null) {
        OcDialog(
            onDismissRequest = { confirmDelete = false }, title = { Text(tr(R.string.tl_delete)) },
            text = {
                val label = initial.title.ifBlank { tr(R.string.ed_untitled) } +
                    " · " + stampText(eras, initial.stamp) + " · #" + initial.id.take(8)
                Column(Modifier.heightIn(max = 400.dp).verticalScroll(rememberScrollState())) {
                    Text(tr(R.string.period_delete, label, refs.total, refs.endings.size, refs.reigns.size, refs.bonds.size))
                    OrderWarning(eras, removedDays)
                }
            },
            confirmButton = { TextButton(tr(R.string.tl_delete), { confirmDelete = false; onDelete() }, enabled = !saving && removedDays.isEmpty()) },
            dismissButton = { TextButton(tr(R.string.tl_cancel), { confirmDelete = false }) })
    }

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

        val original = overrides[targetId]?.get(field) ?: baseline
        var value by rememberSaveable(field, targetId) { mutableStateOf(original) }
        val cancelField = guardedExit(value != original, saving) { editingField = null }
        OcDialog(
            onDismissRequest = cancelField,
            title = { Text(field) },
            text = {
                Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState())) {
                    TextField(
                        value = value,
                        onValueChange = { value = it },
                        label = tr(R.string.tl_free_value),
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
                TextButton(tr(R.string.tl_save), onClick = {
                    val m = overrides[targetId]?.toMutableMap() ?: mutableMapOf()
                    m[field] = value
                    overrides = overrides + (targetId to m)
                    editingField = null
                })
            },
            dismissButton = {
                TextButton(tr(R.string.tl_cancel), onClick = cancelField)
            },
        )
    }
}
@Composable
internal fun OrderWarning(eras: List<Era>, days: List<Stamp>) {
    if (days.isEmpty()) return
    ReignHint(tr(R.string.order_review_first), true)
    for (day in days) Text(stampText(eras, day))
}
