package com.whitemoon319.ocvault.ui.timeline

import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import com.whitemoon319.ocvault.data.model.trialTarget
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ArrowDropDown
import androidx.compose.material.icons.outlined.Close
import com.whitemoon319.ocvault.ui.design.OcDialog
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import com.whitemoon319.ocvault.ui.design.OcAssistChip
import com.whitemoon319.ocvault.data.model.TimelineEvent
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.whitemoon319.ocvault.R
import com.whitemoon319.ocvault.ui.theme.Spacing
import com.whitemoon319.ocvault.ui.design.OcTextButtonEx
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
    /**
     * 时间点模式下传 `false`。
     *
     * 生日 / 建立 / 灭亡这三个时间**不参与覆盖层**：它们描述的是「这个人何时生」、
     * 「这个条目何时存在」，不是「某一刻它长什么样」—— 见 [TimelineMath.applyOverrides]。
     *
     * 但界面原来照样可点：在这里清掉，草稿立刻变空，看着是删掉了；500ms 后
     * `overlayDiff` 把这一项丢掉，切走再回来 `applyOverrides` 又从基线读回来 ——
     * 表现就是「时间删不掉」。与其让人改完白改，不如点不动，并说清为什么。
     */
    enabled: Boolean = true,
    trialFrom: Stamp? = null,
    onPick: (Stamp?) -> Unit,
) {
    val trial = trialFrom != null
    var open by rememberSaveable { mutableStateOf(false) }
    if (trial) {
        TextButton(label, { open = true }, Modifier.testTag("review-date"), enabled = enabled)
        if (stamp != null && stamp != trialFrom) {
            Text(stampText(eras, stamp), style = MaterialTheme.typography.titleSmall)
        }
    } else Row(
        Modifier.fillMaxWidth().padding(vertical = Spacing.xs),
        horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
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
        OcTextButtonEx(if (stamp == null) tr(R.string.stamp_unset) else stampText(eras, stamp), onClick = { open = true },
            enabled = enabled,
            modifier = Modifier.weight(1f, fill = false))
        if (enabled && stamp != null) {
            IconButton(onClick = { onPick(null) }, modifier = Modifier.size(48.dp)) {
                Icon(
                    Icons.Outlined.Close,
                    contentDescription = tr(R.string.stamp_clear),
                    modifier = Modifier.size(18.dp),
                )
            }
        }
        /*
         * 点不动还要说清为什么。
         *
         * 不写这行字，用户只会觉得按钮坏了 ——「不可用」和「坏了」在界面上
         * 长得一模一样，区别全在这句话。
         */
        if (!enabled) {
            Text(
                tr(R.string.stamp_base_only),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
            )
        }
    }
    if (open) {
        StampDialog(
            initial = stamp,
            eras = eras,
            onDismiss = { open = false },
            onConfirm = { onPick(it); open = false },
            trialFrom = trialFrom,
        )
    }
}

/** 时间点编辑对话框：纪元 + 年 + 月 + 日。月日留空 = 不知道 */
@Composable
@OptIn(ExperimentalLayoutApi::class)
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
    trialFrom: Stamp? = null,
    /**
     * 传了就多一个「清除」按钮；`null` 表示「这个时间本来就没有」，没什么可清。
     *
     * 为什么要在对话框里再给一次：行尾那个 × 只有 18dp，而且和「关闭」长得
     * 太像 —— 用户点开对话框是为了「改时间」，而「我把时间填错了，删掉它」
     * 是同一个念头。清除放在这里是明确的那一步，不用回去找那个小叉。
     */
    onClear: (() -> Unit)? = null,
) {
    val trial = trialFrom != null
    var eraId by rememberSaveable {
        mutableStateOf(initial?.eraId?.ifBlank { null } ?: eras.firstOrNull()?.id.orEmpty())
    }
    var year by rememberSaveable { mutableStateOf(initial?.year?.takeIf { it != 0L }?.toString() ?: "") }
    var month by rememberSaveable { mutableStateOf(initial?.month?.takeIf { it > 0 }?.toString() ?: "") }
    var day by rememberSaveable { mutableStateOf(initial?.day?.takeIf { it > 0 }?.toString() ?: "") }

    val stamp = Stamp(
        eraId = eraId,
        year = year.toLongOrNull() ?: 0L,
        month = month.toIntOrNull()?.coerceIn(0, 12) ?: 0,
        day = day.toIntOrNull()?.coerceIn(0, 31) ?: 0,
    )

    val valid = validStampInput(year, month, day, eras, eraId)
    val ready = valid && (trialFrom == null || stamp.trialTarget(eras, trialFrom) != null)
    OcDialog(
        onDismissRequest = onDismiss,
        title = { Text(tr(if (trial) R.string.rev_choose else R.string.stamp_edit)) },
        text = {
            Column(Modifier.fillMaxWidth().heightIn(max = 460.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                /*
                 * 已有的时刻。同一时刻有多条事件时只留一个 —— 挑的是「哪一刻」，
                 * 不是「哪件事」。
                 */
                val marks = remember(suggestions, eras, trialFrom) {
                    suggestions.filter { validMoment(eras, it.stamp) &&
                        (trialFrom == null || it.stamp.trialTarget(eras, trialFrom) != null) }
                        .distinctBy { TimelineMath.orderKey(eras, it.stamp) }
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
                        horizontalArrangement = Arrangement.spacedBy(Spacing.tight),
                    ) {
                        marks.forEach { ev ->
                            val whenText = stampText(eras, ev.stamp)
                            OcAssistChip(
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
                BoxWithConstraints(Modifier.fillMaxWidth()) {
                    val columns = if (maxWidth < 264.dp * LocalDensity.current.fontScale) 1 else 3
                    FlowRow(maxItemsInEachRow = columns, horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
                        verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                        TextField(
                            value = year,
                            onValueChange = { year = it.filter(Char::isDigit) },
                            label = tr(R.string.tl_year),
                            singleLine = true,
                            modifier = Modifier.weight(1.3f),
                        )
                        TextField(
                            value = month,
                            onValueChange = { month = it.filter(Char::isDigit).take(2) },
                            label = tr(R.string.tl_month),
                            singleLine = true,
                            modifier = Modifier.weight(1f),
                        )
                        TextField(
                            value = day,
                            onValueChange = { day = it.filter(Char::isDigit).take(2) },
                            label = tr(R.string.tl_day),
                            singleLine = true,
                            modifier = Modifier.weight(1f).then(if (trial) Modifier.testTag("review-day") else Modifier),
                        )
                    }
                }
                if (trial && !ready) ReignHint(tr(R.string.rev_full_date), !valid || stamp != trialFrom)
                if (valid) Text(stampText(eras, stamp), style = MaterialTheme.typography.titleSmall)
                if (!trial) ReignHint(tr(R.string.stamp_precision), !valid && year.isNotEmpty())
            }
        },
        confirmButton = {
            TextButton(tr(if (trial) R.string.point_preview else R.string.tl_save), onClick = { onConfirm(stamp) },
                /* 年都不填就没有时间点可言 —— 与其存一个 0 年，不如不让保存 */
                modifier = if (trial) Modifier.testTag("review-preview") else Modifier,
                enabled = ready)
        },
        dismissButton = { TextButton(tr(R.string.tl_cancel), onClick = onDismiss) },
    )
}
internal fun validMoment(eras: List<Era>, stamp: Stamp) =
    stamp.year != 0L && stamp.month in 0..12 && stamp.day in 0..31 &&
        (stamp.month != 0 || stamp.day == 0) && TimelineMath.orderKey(eras, stamp) != null

internal fun validStampInput(
    year: String, month: String, day: String,
    eras: List<Era> = listOf(com.whitemoon319.ocvault.data.model.Timeline.DEFAULT_ERA),
    eraId: String = "",
): Boolean {
    val y = year.toLongOrNull() ?: return false
    val m = month.ifBlank { "0" }.toIntOrNull() ?: return false
    val d = day.ifBlank { "0" }.toIntOrNull() ?: return false
    return validMoment(eras, Stamp(eraId, y, m, d))
}
