package com.whitemoon319.ocvault.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.whitemoon319.ocvault.data.db.ConflictEntity
import com.whitemoon319.ocvault.data.sync.DiffKind
import com.whitemoon319.ocvault.data.sync.DiffRow
import com.whitemoon319.ocvault.data.sync.PayloadDiff

/**
 * 冲突处理，diff 渲染沿用 GitHub 的 unified 视图。
 *
 * ── 视觉规则（照抄 GitHub）───────────────────────────────
 *
 *   - 行   红底，左边一个 `-`      本地那一版（要丢掉的那份）
 *   + 行   绿底，左边一个 `+`      服务端那一版（要采用的那份）
 *   空格行 无底，灰色              两边一样，只当上下文
 *
 * 一个字段被改写会显示成上下两行（先 `-` 后 `+`），而不是并排两格。
 * 并排看起来"整齐"，但读者得自己比对哪边变过；上下两行是读 diff 的肌肉记忆，
 * 不用教。
 *
 * ── 上下文折叠 ──────────────────────────────────────────
 *
 * GitHub 默认在改动行周围留 3 行上下文。字段多的时候（14 个字段只改 1 个），
 * 全铺开会把真正的改动淹掉，所以这里也只留 2 行，其余折叠成
 * 「⋯ N 行未改动」。这个数字是跟着字段总数走的，不是固定值。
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
        /* 标题行：谁 + 什么类型 */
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
             * 内容完全一致、只有 rev 不同。少见但不是不可能
             * （比如两台设备都点了保存而没改动）。说明白，别让人盯着空白发愣。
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

/** 一行 diff。[kind] 决定前缀符号、前景色和底色 */
@Composable
private fun DiffLineRow(r: DiffRow) {
    val scheme = MaterialTheme.colorScheme
    val fg: Color
    val bg: Color
    val prefix: String
    when (r.kind) {
        DiffKind.Removed -> {
            fg = scheme.error
            bg = scheme.error.copy(alpha = 0.12f)
            prefix = "-"
        }

        DiffKind.Added -> {
            fg = scheme.primary
            bg = scheme.primary.copy(alpha = 0.14f)
            prefix = "+"
        }

        DiffKind.Same -> {
            fg = scheme.onSurfaceVariant
            bg = Color.Transparent
            prefix = " "
        }
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(bg, RoundedCornerShape(3.dp))
            .padding(horizontal = 6.dp, vertical = 3.dp),
        verticalAlignment = Alignment.Top,
    ) {
        /* 符号列定宽，保证所有行的字段名左边缘对齐 —— 这是 diff 可读性的根 */
        Text(
            prefix,
            style = MaterialTheme.typography.bodySmall,
            fontFamily = FontFamily.Monospace,
            fontWeight = FontWeight.Bold,
            color = fg,
            modifier = Modifier.width(12.dp),
        )
        Text(
            r.label,
            style = MaterialTheme.typography.labelSmall,
            color = fg.copy(alpha = 0.85f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.width(62.dp),
        )
        Text(
            r.value,
            style = MaterialTheme.typography.bodySmall,
            color = if (r.kind == DiffKind.Same) MaterialTheme.colorScheme.onSurface else fg,
            maxLines = 4,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun FoldHint(hidden: Int) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            "⋯ $hidden 行未改动",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.outline,
        )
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

/* ═════════════════════ 上下文折叠 ═════════════════════ */

/** diff 里的一项：要么是一行，要么是「折叠了 N 行」 */
private data class FoldedItem(val row: DiffRow?, val hidden: Int = 0)

/**
 * 在改动行周围保留 [context] 行上下文，其余折叠。
 *
 * 全都没改（changed == 0）时原样返回，由调用方走「两份一样」那条分支。
 */
private fun foldContext(rows: List<DiffRow>, context: Int = 2): List<FoldedItem> {
    if (rows.isEmpty()) return emptyList()

    val keep = BooleanArray(rows.size)
    rows.forEachIndexed { i, r ->
        if (r.kind != DiffKind.Same) {
            for (j in i - context..i + context) {
                if (j in rows.indices) keep[j] = true
            }
        }
    }
    // 一行没改：不做任何折叠（外层会显示「两份一样」）
    if (keep.none { it }) return rows.map { FoldedItem(it) }

    val out = mutableListOf<FoldedItem>()
    var i = 0
    while (i < rows.size) {
        if (keep[i]) {
            out += FoldedItem(rows[i])
            i++
        } else {
            var j = i
            while (j < rows.size && !keep[j]) j++
            out += FoldedItem(null, hidden = j - i)
            i = j
        }
    }
    return out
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