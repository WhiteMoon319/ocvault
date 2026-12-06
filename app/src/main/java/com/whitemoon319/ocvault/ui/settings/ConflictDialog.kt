package com.whitemoon319.ocvault.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.whitemoon319.ocvault.data.db.ConflictEntity
import com.whitemoon319.ocvault.data.sync.PayloadDiff
import com.whitemoon319.ocvault.ui.components.DiffLineRow
import com.whitemoon319.ocvault.ui.components.FoldHint
import com.whitemoon319.ocvault.ui.components.foldContext

/**
 * 冲突处理，diff 沿用 GitHub 的 unified 视图。
 *
 * 视觉规则在 [DiffLineRow] 里（红 `-` = 本地，绿 `+` = 服务端）——
 * 和版本历史共用同一个组件，两处显示的是同一种东西，规则必须一致。
 *
 * ── 为什么三个按钮 ──────────────────────────────────────
 *
 * 验收标准是「能选、能都留、不丢字」。真实冲突经常是两台设备各改不同字段
 * （A 改弱点、B 改年龄），二选一等于逼作者扔掉一半劳动。
 *
 * 「都留」把本地那份另存为副本，原条目走服务端版本，两边都在。
 */
@Composable
fun ConflictDialog(
    conflicts: List<ConflictEntity>,
    onKeepLocal: (ConflictEntity) -> Unit,
    onKeepServer: (ConflictEntity) -> Unit,
    onKeepBoth: (ConflictEntity) -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("冲突 ${conflicts.size} 条") },
        text = {
            if (conflicts.isEmpty()) {
                Text(
                    "都处理完了。",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(18.dp),
                ) {
                    conflicts.forEachIndexed { i, c ->
                        ConflictBlock(c, onKeepLocal, onKeepServer, onKeepBoth)
                        if (i != conflicts.lastIndex) HorizontalDivider()
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("关闭") }
        },
    )
}

@Composable
private fun ConflictBlock(
    c: ConflictEntity,
    onKeepLocal: (ConflictEntity) -> Unit,
    onKeepServer: (ConflictEntity) -> Unit,
    onKeepBoth: (ConflictEntity) -> Unit,
) {
    val rows = remember(c.id) { PayloadDiff.diff(c.localPayload, c.serverPayload) }
    val title = remember(c.id) { PayloadDiff.displayName(c.serverPayload) }
    val shown = remember(c.id) { foldContext(rows) }
    val changed = remember(c.id) { PayloadDiff.changedCount(rows) }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false),
            )
            Spacer(Modifier.width(6.dp))
            Text(
                kindLabel(c.kind),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        if (changed == 0) {
            /*
             * 内容完全一致、只有 rev 不同。少见但不是不可能（比如两台设备
             * 都点了保存而没改动）。说明白，别让人盯着空白发愣。
             */
            Text(
                "两份内容一样，只是版本号不同。随便留一份都一样。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                shown.forEach { item ->
                    if (item.hidden > 0) {
                        FoldHint(item.hidden)
                    } else {
                        item.row?.let { DiffLineRow(it) }
                    }
                }
            }
            Text(
                "红 = 本地 · 绿 = 服务端",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.outline,
            )
        }

        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            ActionButton("留本地") { onKeepLocal(c) }
            ActionButton("留服务端") { onKeepServer(c) }
            ActionButton("都留") { onKeepBoth(c) }
        }
    }
}

@Composable
private fun ActionButton(text: String, onClick: () -> Unit) {
    TextButton(
        onClick = onClick,
        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
    ) {
        Text(text, style = MaterialTheme.typography.labelLarge)
    }
}

/** kind 的 wire 值 → 中文。没收录的直接显示原值，不去猜 */
private fun kindLabel(kind: String): String = when (kind) {
    "oc" -> "角色"
    "project" -> "企划"
    "relation" -> "关系"
    "world" -> "设定"
    "answer" -> "回答"
    "question" -> "题目"
    "questionQueue" -> "题目队列"
    "setting" -> "设置"
    else -> kind
}