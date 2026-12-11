package com.whitemoon319.ocvault.ui.world

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import com.whitemoon319.ocvault.ui.design.OcDialog
import androidx.compose.material3.MaterialTheme
import com.whitemoon319.ocvault.ui.design.Text
import com.whitemoon319.ocvault.ui.design.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.whitemoon319.ocvault.ui.theme.OpaqueTheme
import com.whitemoon319.ocvault.R
import com.whitemoon319.ocvault.ui.theme.Spacing
import com.whitemoon319.ocvault.data.model.WorldEntry
import com.whitemoon319.ocvault.ui.text.tr

/**
 * 「这条设定归在谁下面」——世界条目层级移动。
 *
 * ── 为什么需要它 ──────────────────────────────────────────
 *
 * 世界条目是一棵树（`parentId` 单向指认），但**建的时候很容易建平**：
 * 用户点顶层的「新世界」写了三条，写完才发现后两条本该挂在第一条下面。
 * 原来的唯一出口是「删了重建」，而重建会丢掉正文和已关联的角色。
 *
 * 所以这里给一个直接改归属的入口：列出现有整棵树，选一个即可。
 *
 * ── 为什么候选要剔掉自己和后代 ────────────────────────────
 *
 * 树是单向的，一个环就等于把整棵子树从根上摘掉（谁也不再是
 * `parentId == null`），列表里直接消失，而库里数据还在。界面不会有
 * 任何报错，只有导出 JSON 才看得出来。所以排除必须在**选之前**做，
 * 不能指望事后再校验 —— 事后校验就意味着要处理「已经坏掉的树」。
 */
@Composable
fun WorldMoveDialog(
    entry: WorldEntry,
    all: List<WorldEntry>,
    onDismiss: () -> Unit,
    onPick: (String?) -> Unit,
) {
    val candidates = remember(entry.id, all) { parentCandidates(all, entry.id) }
    OpaqueTheme {
        OcDialog(
            onDismissRequest = onDismiss,
            title = { Text(tr(R.string.world_parent_pick)) },
            text = {
                Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState())) {
                    MoveTargetRow(
                        depth = 0,
                        label = tr(R.string.world_parent_top),
                        hint = null,
                        current = entry.parentId == null,
                    ) { onPick(null) }
                    candidates.forEach { row ->
                        MoveTargetRow(
                            depth = row.depth + 1,
                            label = row.entry.title.ifBlank { tr(R.string.ed_untitled) },
                            hint = row.entry.category.takeIf { it.isNotBlank() },
                            current = entry.parentId == row.entry.id,
                        ) { onPick(row.entry.id) }
                    }
                }
            },
            confirmButton = {
                TextButton(tr(R.string.label_cancel), onClick = onDismiss)
            },
        )
    }
}

/** 候选：条目 + 它在树里的深度（只用于缩进） */
private data class MoveTarget(val entry: WorldEntry, val depth: Int)

/**
 * 候选上级：整棵树全部展开，剔除自己与自己所有的后代。
 *
 * 用「反复扫描直到不再增长」而不是递归：数据里如果有孤儿或历史遗留的
 * 怪循环，递归会栈溢出，而这个写法最多把所有条目扫一遍。
 */
private fun parentCandidates(all: List<WorldEntry>, excludeId: String): List<MoveTarget> {
    val blocked = mutableSetOf(excludeId)
    var grew = true
    while (grew) {
        grew = false
        for (e in all) {
            val pid = e.parentId
            if (pid != null && pid in blocked && e.id !in blocked) {
                blocked += e.id
                grew = true
            }
        }
    }
    val out = mutableListOf<MoveTarget>()
    fun walk(pid: String?, depth: Int) {
        all.filter { it.parentId == pid && it.id !in blocked }
            .sortedBy { it.title }
            .forEach { e ->
                out += MoveTarget(e, depth)
                walk(e.id, depth + 1)
            }
    }
    walk(null, 0)
    return out
}

@Composable
private fun MoveTargetRow(
    depth: Int,
    label: String,
    hint: String?,
    current: Boolean,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.small)
            .clickable { onClick() }
            .padding(start = Spacing.xs + (depth * 14).dp, end = Spacing.sm, top = 9.dp, bottom = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (hint != null) {
            Text(
                hint,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier
                    .clip(MaterialTheme.shapes.extraSmall)
                    .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f))
                    .padding(horizontal = 5.dp, vertical = 1.dp),
            )
            Spacer(Modifier.width(Spacing.sm))
        }
        Text(
            label,
            style = MaterialTheme.typography.bodyMedium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        if (current) {
            Text(
                "✓",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.primary,
            )
        }
    }
}