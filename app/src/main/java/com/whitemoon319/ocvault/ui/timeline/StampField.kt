package com.whitemoon319.ocvault.ui.timeline

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ArrowDropDown
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.AlertDialog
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
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.AssistChip
import com.whitemoon319.ocvault.data.model.TimelineEvent
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.whitemoon319.ocvault.R
import com.whitemoon319.ocvault.data.model.Era
import com.whitemoon319.ocvault.data.model.Stamp
import com.whitemoon319.ocvault.data.model.TimelineMath
import com.whitemoon319.ocvault.ui.text.tr

/**
 * 一个时间点输入行：`生日   公元618年6月18日  ×`
 *
 * 抽出来是因为有三处要用（角色生日、世界建立、世界灭亡），而它们需要的行为完全一样：
 * 点一下改、留空表示不知道、能清掉。复制三遍就会有三份不一样的「留空」语义。
 *
 * `stamp == null` 表示未设置 —— 和「公元 0 年」不是一回事，也和「1 月 1 日」不是
 * 一回事。清除按钮直接给 `null`，不去造一个 `Stamp(year = 0)`。
 */
@Composable
internal fun StampField(
    label: String,
    stamp: Stamp?,
    eras: List<Era>,
    onPick: (Stamp?) -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    Row(
        Modifier.fillMaxWidth().padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.width(72.dp))
        /*
         * ── 这一行曾经把「清除」挤出屏幕 ──────────────────────────────
         *
         * 三个子项都没有 weight，Row 按顺序测量，后面的只能拿剩下的空间。
         * 算一下：标签 72 + 时间（「公元618年6月18日」约 196 + 按钮内边距 32）
         * + 清除（58 + 32）= 390dp，在 360dp 的屏上必然溢出 ——
         * 清除按钮被压成 0 宽，看上去就是「时间填了之后删不掉」。
         *
         * 所以：时间那个按钮吃掉剩下的宽度并允许省略，清除换成图标
         * （文字「清除」光 minWidth 就要 58dp，太贵）。
         */
        TextButton(
            onClick = { open = true },
            modifier = Modifier.weight(1f, fill = false),
        ) {
            Text(
                if (stamp == null) tr(R.string.stamp_unset) else stampText(eras, stamp),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (stamp != null) {
            IconButton(onClick = { onPick(null) }, modifier = Modifier.size(36.dp)) {
                Icon(
                    Icons.Outlined.Close,
                    contentDescription = tr(R.string.stamp_clear),
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
    if (open) {
        StampDialog(
            initial = stamp,
            eras = eras,
            onDismiss = { open = false },
            onConfirm = { onPick(it); open = false },
        )
    }
}

/** 时间点编辑对话框：纪元 + 年 + 月 + 日。月日留空 = 不知道 */
@Composable
internal fun StampDialog(
    initial: Stamp?,
    eras: List<Era>,
    onDismiss: () -> Unit,
    onConfirm: (Stamp) -> Unit,
    /**
     * 时间轴上已经存在的时刻。点了直接采用，不用再手填一遍。
     *
     * 为什么不是另开一个「选已有」的对话框：用户点「新增时间点」的那一刻，
     * 脑子里想的要么是「我知道是哪一年」、要么是「就那个玄武门之变的时刻」。
     * 分成两个入口等于逼他先判断自己属于哪一类。
     */
    suggestions: List<TimelineEvent> = emptyList(),
) {
    var eraId by remember {
        mutableStateOf(initial?.eraId?.ifBlank { null } ?: eras.firstOrNull()?.id.orEmpty())
    }
    var year by remember { mutableStateOf(initial?.year?.takeIf { it != 0L }?.toString() ?: "") }
    var month by remember { mutableStateOf(initial?.month?.takeIf { it > 0 }?.toString() ?: "") }
    var day by remember { mutableStateOf(initial?.day?.takeIf { it > 0 }?.toString() ?: "") }

    val stamp = Stamp(
        eraId = eraId,
        year = year.toLongOrNull() ?: 0L,
        month = month.toIntOrNull()?.coerceIn(0, 12) ?: 0,
        day = day.toIntOrNull()?.coerceIn(0, 31) ?: 0,
    )

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stampText(eras, stamp)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                /*
                 * 已有的时刻。同一时刻有多条事件时只留一个 —— 挑的是「哪一刻」，
                 * 不是「哪件事」。
                 */
                val marks = remember(suggestions, eras) {
                    suggestions.distinctBy { TimelineMath.orderKey(eras, it.stamp) }
                }
                if (marks.isNotEmpty()) {
                    Text(
                        tr(R.string.tl_pick_existing),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        marks.forEach { ev ->
                            val whenText = stampText(eras, ev.stamp)
                            AssistChip(
                                onClick = { onConfirm(ev.stamp) },
                                label = {
                                    Text(
                                        if (ev.title.isBlank()) whenText
                                        else "$whenText ${ev.title}",
                                        maxLines = 1,
                                    )
                                },
                            )
                        }
                    }
                }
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
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = year,
                        onValueChange = { year = it.filter(Char::isDigit) },
                        label = { Text(tr(R.string.tl_year)) },
                        singleLine = true,
                        modifier = Modifier.width(110.dp),
                    )
                    OutlinedTextField(
                        value = month,
                        onValueChange = { month = it.filter(Char::isDigit).take(2) },
                        label = { Text(tr(R.string.tl_month)) },
                        singleLine = true,
                        modifier = Modifier.width(84.dp),
                    )
                    OutlinedTextField(
                        value = day,
                        onValueChange = { day = it.filter(Char::isDigit).take(2) },
                        label = { Text(tr(R.string.tl_day)) },
                        singleLine = true,
                        modifier = Modifier.width(84.dp),
                    )
                }
                Text(
                    tr(R.string.tl_era_start_hint),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onConfirm(stamp) },
                /* 年都不填就没有时间点可言 —— 与其存一个 0 年，不如不让保存 */
                enabled = stamp.year != 0L,
            ) { Text(tr(R.string.tl_save)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(tr(R.string.tl_cancel)) } },
    )
}