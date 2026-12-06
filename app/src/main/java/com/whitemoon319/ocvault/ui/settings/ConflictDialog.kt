package com.whitemoon319.ocvault.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.whitemoon319.ocvault.data.db.ConflictEntity
import com.whitemoon319.ocvault.data.sync.PayloadDiff

/**
 * 冲突处理。
 *
 * ── 为什么把 diff 摆出来而不是给两个「保留 A / 保留 B」───────
 *
 * 「留本地」和「留服务端」在用户脑子里是没有实体的：他不知道哪份是哪份，
 * 只知道「我改了东西，它说我冲突了」。所以必须先回答「哪儿不一样」，
 * 选择才有意义。这也是整个冲突 UI 唯一真正需要设计的地方。
 *
 * ── 为什么保留三个按钮而不是两个 ──────────────────────────
 *
 * 验收标准是「能选、能都留、不丢字」。真实的冲突经常是两台设备各改了
 * 不同字段（A 改弱点、B 改年龄），二选一等于逼作者扔掉一半劳动。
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
    // 只在 id 变时重算。diff 是纯函数，但每次都 parse 两段 JSON 没必要
    val diff = remember(c.id) { PayloadDiff.diff(c.localPayload, c.serverPayload) }
    val title = remember(c.id) { PayloadDiff.displayName(c.serverPayload) }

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

        if (diff.isEmpty()) {
            /*
             * 内容完全一致、只有 rev 不同。少见但不是不可能（比如两台设备
             * 都点了「保存」而没改动）。直接告诉用户，别让他盯着空列表发愣。
             */
            Text(
                "两份内容一样，只是版本号不同。随便留一份都一样。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            diff.forEach { d ->
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        d.label,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    DiffRow("本地", d.local, MaterialTheme.colorScheme.primary)
                    DiffRow("服务端", d.server, MaterialTheme.colorScheme.tertiary)
                }
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            TextButton(
                onClick = { onKeepLocal(c) },
                contentPadding = androidx.compose.foundation.layout.PaddingValues(
                    horizontal = 8.dp, vertical = 4.dp,
                ),
            ) { Text("留本地", style = MaterialTheme.typography.labelLarge) }
            TextButton(
                onClick = { onKeepServer(c) },
                contentPadding = androidx.compose.foundation.layout.PaddingValues(
                    horizontal = 8.dp, vertical = 4.dp,
                ),
            ) { Text("留服务端", style = MaterialTheme.typography.labelLarge) }
            TextButton(
                onClick = { onKeepBoth(c) },
                contentPadding = androidx.compose.foundation.layout.PaddingValues(
                    horizontal = 8.dp, vertical = 4.dp,
                ),
            ) { Text("都留", style = MaterialTheme.typography.labelLarge) }
        }
    }
}

@Composable
private fun DiffRow(tag: String, value: String, color: Color) {
    Row(modifier = Modifier.fillMaxWidth()) {
        Text(
            tag,
            style = MaterialTheme.typography.labelSmall,
            color = color,
            modifier = Modifier.width(52.dp).padding(top = 2.dp),
        )
        Text(
            value,
            style = MaterialTheme.typography.bodySmall,
            maxLines = 4,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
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