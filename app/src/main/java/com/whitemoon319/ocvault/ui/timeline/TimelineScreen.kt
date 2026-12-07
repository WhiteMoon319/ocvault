package com.whitemoon319.ocvault.ui.timeline

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.DateRange
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.whitemoon319.ocvault.R
import com.whitemoon319.ocvault.data.model.Era
import com.whitemoon319.ocvault.data.model.Oc
import com.whitemoon319.ocvault.data.model.Stamp
import com.whitemoon319.ocvault.data.model.Timeline
import com.whitemoon319.ocvault.data.model.TimelineEvent
import com.whitemoon319.ocvault.data.model.TimelineMath
import com.whitemoon319.ocvault.data.model.WorldEntry
import com.whitemoon319.ocvault.data.model.newId
import com.whitemoon319.ocvault.ui.VaultViewModel
import com.whitemoon319.ocvault.ui.text.tr

/**
 * 时间轴。
 *
 * 结构上只有两层：一条竖线（时间），线上若干节点（事件点）。点开一个节点就能改
 * 「这一刻谁变了」——改的是覆盖，不是角色本体。
 *
 * 为什么不用横向时间线：手机上没有横向滚动的耐心，而且事件带的文字（谁变成了什么）
 * 一横排就挤成一团。竖排 + 卡片能好好写字。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TimelineScreen(vm: VaultViewModel) {
    val timeline by vm.timeline.collectAsStateWithLifecycle()
    val ocs by vm.ocs.collectAsStateWithLifecycle()
    val worlds by vm.worlds.collectAsStateWithLifecycle()
    var editing by remember { mutableStateOf<TimelineEvent?>(null) }
    var showEras by remember { mutableStateOf(false) }

    val ocById = remember(ocs) { ocs.associateBy { it.id } }
    val worldById = remember(worlds) { worlds.associateBy { it.id } }
    val events = remember(timeline) { TimelineMath.sorted(timeline.eras, timeline.events) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(tr(R.string.tab_timeline)) },
                actions = {
                    IconButton(onClick = { showEras = true }) {
                        Icon(Icons.Outlined.DateRange, contentDescription = tr(R.string.tl_eras))
                    }
                    IconButton(onClick = {
                        editing = TimelineEvent(
                            stamp = Stamp(eraId = timeline.eras.firstOrNull()?.id.orEmpty(), year = 1)
                        )
                    }) {
                        Icon(Icons.Outlined.Add, contentDescription = tr(R.string.tl_add))
                    }
                },
            )
        },
    ) { pad ->
        if (events.isEmpty()) {
            Box(Modifier.fillMaxSize().padding(pad).padding(32.dp), contentAlignment = Alignment.Center) {
                Text(
                    tr(R.string.tl_empty),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize().padding(pad),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(
                    start = 20.dp, end = 20.dp, top = 8.dp, bottom = 32.dp,
                ),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                items(events, key = { it.id }) { ev ->
                    EventCard(
                        event = ev,
                        eras = timeline.eras,
                        ocById = ocById,
                        worldById = worldById,
                        onEdit = { editing = ev },
                    )
                }
            }
        }
    }

    if (showEras) {
        EraDialog(
            eras = timeline.eras,
            onDismiss = { showEras = false },
            onUpsert = vm::upsertTimelineEra,
            onDelete = vm::deleteTimelineEra,
        )
    }

    editing?.let { ev ->
        TimelineEditDialog(
            initial = ev,
            eras = timeline.eras,
            ocs = ocs,
            worlds = worlds,
            onDismiss = { editing = null },
            onSave = { vm.upsertTimelineEvent(it); editing = null },
            onDelete = if (timeline.events.any { it.id == ev.id }) {
                { vm.deleteTimelineEvent(ev.id); editing = null }
            } else null,
        )
    }
}

/* ------------------------------ 一个事件 ------------------------------ */

/**
 * 国祚文案。
 *
 * 抽成一个 @Composable 小函数是因为 `tr()` 只能在 composable 作用域里调用，
 * 而它在 `buildString` 的 lambda 内部会被拒绝（calculation block）。
 * 提前算成字符串再拼，比在 lambda 里赌编译器宽容可靠。
 */
@Composable
private fun spanPart(years: Long): String = tr(R.string.tl_span, years)

@Composable
private fun EventCard(
    event: TimelineEvent,
    eras: List<Era>,
    ocById: Map<String, Oc>,
    worldById: Map<String, WorldEntry>,
    onEdit: () -> Unit,
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
        shape = MaterialTheme.shapes.medium,
        modifier = Modifier.fillMaxWidth().clickable { onEdit() },
    ) {
        Row(Modifier.fillMaxWidth()) {
            /* 左侧竖线 + 圆点：让「这是一条时间线」不用读文字就能看出来 */
            Box(Modifier.width(20.dp).heightIn(min = 72.dp), contentAlignment = Alignment.TopCenter) {
                Box(
                    Modifier
                        .padding(top = 18.dp)
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primary)
                )
            }
            Column(Modifier.weight(1f).padding(top = 12.dp, bottom = 12.dp, end = 12.dp)) {
                Text(
                    stampText(eras, event.stamp),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                )
                if (event.title.isNotBlank()) {
                    Text(
                        event.title,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Medium,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                /*
                 * 每个被改动的条目一行：「李世民 → 皇帝 · 24 岁」。
                 *
                 * `_free` 是编辑页存自由补充用的保留 key，它不对应任何条目 ——
                 * 原来这里 `baseName == null` 就 `return@forEach` 了，于是
                 * **用户填的自由补充在卡片上永远看不到**。单独渲染它。
                 */
                event.overrides.filterKeys { it != "_free" }.forEach { (targetId, fields) ->
                    val oc = ocById[targetId]
                    val world = worldById[targetId]
                    val baseName = oc?.name ?: world?.title
                    if (baseName == null) return@forEach
                    val shownName = fields["name"] ?: fields["title"] ?: baseName
                    val age = if (oc?.birth != null) TimelineMath.ageYears(eras, oc.birth, event.stamp) else null
                    /*
                     * 年龄文案在 buildString **外面**先算好。
                     *
                     * tr() 是 @Composable，而 buildString 的 lambda 虽然 inline、
                     * 编译器多数情况下能接受，但在 lambda 里调 Composable 是这类代码
                     * 最容易踩的雷（换了调用点就报「Composable calls are not allowed
                     * inside calculation blocks」）。提前算成字符串，一次都不会错。
                     */
                    val agePart = if (age != null) " · " + tr(R.string.tl_age, age) else ""
                    /*
                     * 世界条目的国祚。同样必须在 buildString 外面算 —— `tr()`（也就是
                     * spanPart）是 @Composable，进了 calculation block 就编译不过。
                     *
                     * 两端都填了才算；只填建立就不猜「至今几年」。
                     */
                    val spanText = if (world != null) {
                        val founded = world.founded
                        val ended = world.ended
                        if (founded != null && ended != null) {
                            val span = TimelineMath.yearsBetween(eras, founded, ended)
                            if (span != null && span > 0) spanPart(span) else ""
                        } else {
                            ""
                        }
                    } else {
                        ""
                    }
                    Text(
                        buildString {
                            append(shownName)
                            /* 改过名字时把原名放括号里 —— 不然过几天自己都不认识这是谁 */
                            if (shownName != baseName) append("（").append(baseName).append("）")
                            val summary = fields.entries
                                .filter { it.key != "name" && it.key != "title" }
                                .joinToString(" · ") { it.value }
                            if (summary.isNotBlank()) append(" · ").append(summary)
                            if (spanText.isNotBlank()) append(" · ").append(spanText)
                            append(agePart)
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (event.note.isNotBlank()) {
                    Text(
                        event.note,
                        style = MaterialTheme.typography.bodySmall,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                /* 自由补充：`曾用名 · 李二郎` */
                event.overrides["_free"]?.forEach { (key, value) ->
                    if (key.isBlank()) return@forEach
                    Text(
                        "$key · $value",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            IconButton(onClick = onEdit, modifier = Modifier.padding(top = 4.dp, end = 4.dp)) {
                Icon(
                    Icons.Outlined.Edit,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

/* ------------------------------ 纪元 ------------------------------ */

@Composable
private fun EraDialog(
    eras: List<Era>,
    onDismiss: () -> Unit,
    onUpsert: (Era) -> Unit,
    onDelete: (String) -> Unit,
) {
    var editing by remember { mutableStateOf<Era?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(tr(R.string.tl_eras)) },
        text = {
            Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState())) {
                eras.forEach { era ->
                    Row(
                        Modifier.fillMaxWidth().padding(vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(era.name, style = MaterialTheme.typography.bodyLarge)
                            Text(
                                "${tr(R.string.tl_era_start)}: ${era.startAbsolute}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        IconButton(onClick = { editing = era }) {
                            Icon(Icons.Outlined.Edit, contentDescription = null)
                        }
                        IconButton(
                            onClick = { onDelete(era.id) },
                            /* 只剩一个时按钮不出现 —— 而不是点了弹个「不能删」。能点却没用最烦人 */
                            enabled = eras.size > 1,
                        ) {
                            Icon(Icons.Outlined.Delete, contentDescription = tr(R.string.tl_delete))
                        }
                    }
                }
                if (editing == null) {
                    TextButton(onClick = { editing = Era(id = newId()) }) {
                        Icon(Icons.Outlined.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(tr(R.string.tl_eras))
                    }
                } else {
                    val draft = editing!!
                    var name by remember(draft.id) { mutableStateOf(draft.name) }
                    var start by remember(draft.id) { mutableStateOf(draft.startAbsolute.toString()) }
                    Column(Modifier.fillMaxWidth()) {
                        OutlinedTextField(
                            value = name,
                            onValueChange = { name = it },
                            label = { Text(tr(R.string.tl_era_name)) },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Spacer(Modifier.height(8.dp))
                        OutlinedTextField(
                            value = start,
                            onValueChange = { start = it.filter { c -> c.isDigit() || c == '-' } },
                            label = { Text(tr(R.string.tl_era_start)) },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Text(
                            tr(R.string.tl_era_start_hint),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            TextButton(onClick = { editing = null }) { Text(tr(R.string.tl_cancel)) }
                            TextButton(onClick = {
                                val year = start.toLongOrNull() ?: 1L
                                onUpsert(
                                    draft.copy(
                                        name = name.trim().ifBlank { "…" },
                                        startAbsolute = year,
                                    )
                                )
                                editing = null
                            }) { Text(tr(R.string.tl_save)) }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(tr(R.string.tl_save)) } },
    )
}

/* ------------------------------ 工具 ------------------------------ */

/**
 * 时间点的显示文本。月日为 0 时不显示那一段。
 *
 * 标 @Composable 是必须的：它内部调 `tr()`（本身是 @Composable，要读文风开关和
 * Locale）。少了这个标注就是「Composable calls are not allowed」的经典报错。
 */
@Composable
internal fun stampText(eras: List<Era>, stamp: Stamp): String {
    val era = TimelineMath.eraOf(eras, stamp.eraId) ?: return stamp.year.toString()
    return when {
        stamp.day > 0 -> tr(R.string.tl_d_ymd, era.name, stamp.year, stamp.month, stamp.day)
        stamp.month > 0 -> tr(R.string.tl_d_ym, era.name, stamp.year, stamp.month)
        else -> tr(R.string.tl_d_y, era.name, stamp.year)
    }
}
