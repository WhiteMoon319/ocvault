package com.whitemoon319.ocvault.ui.components

import com.whitemoon319.ocvault.ui.theme.Spacing
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import com.whitemoon319.ocvault.ui.design.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.whitemoon319.ocvault.data.sync.DiffKind
import com.whitemoon319.ocvault.data.sync.DiffRow

/**
 * GitHub unified diff 的一行。
 *
 * 冲突面板和版本历史共用这个组件 —— 两处显示的是同一种东西（两份 JSON
 * 的差异），视觉规则必须一致。各写一份迟早会长歪。
 *
 * 视觉规则照抄 GitHub：
 *   `-` 红底   Removed
 *   `+` 绿底   Added
 *   空格行     灰字，只当上下文
 */
@Composable
fun DiffLineRow(r: DiffRow, modifier: Modifier = Modifier) {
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
        modifier = modifier
            .fillMaxWidth()
            .background(bg, RoundedCornerShape(3.dp))
            .padding(horizontal = Spacing.tight, vertical = 3.dp),
        verticalAlignment = Alignment.Top,
    ) {
        /*
         * 符号列定宽 12dp、字段名列定宽 62dp。
         *
         * 值必须左边缘对齐 —— 一旦不对齐，眼睛就得逐行找起点，diff 就白做了。
         * 符号用等宽字体，`-` 和 `+` 的宽度才一样。
         */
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

/** 折叠提示：「⋯ N 行未改动」 */
@Composable
fun FoldHint(hidden: Int) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = Spacing.tight, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            "⋯ $hidden 行未改动",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.outline,
        )
    }
}

/** diff 里的一项：要么是一行，要么是「折叠了 N 行」 */
data class FoldedItem(val row: DiffRow?, val hidden: Int = 0)

/**
 * 在改动行周围保留 [context] 行上下文，其余折叠成一条提示。
 *
 * GitHub 默认留 3 行。手机上横向本来就窄，留 2 行足够定位。
 * 全都没改动时原样返回，由调用方决定显示什么。
 */
fun foldContext(rows: List<DiffRow>, context: Int = 2): List<FoldedItem> {
    if (rows.isEmpty()) return emptyList()

    val keep = BooleanArray(rows.size)
    rows.forEachIndexed { i, r ->
        if (r.kind != DiffKind.Same) {
            for (j in i - context..i + context) {
                if (j in rows.indices) keep[j] = true
            }
        }
    }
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