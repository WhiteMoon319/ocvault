package com.whitemoon319.ocvault.ui.world

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import com.whitemoon319.ocvault.ui.design.OcDialog
import androidx.compose.material3.MaterialTheme
import com.whitemoon319.ocvault.ui.design.Text
import com.whitemoon319.ocvault.ui.design.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.whitemoon319.ocvault.ui.theme.OpaqueTheme
import com.whitemoon319.ocvault.R
import com.whitemoon319.ocvault.ui.theme.Spacing
import com.whitemoon319.ocvault.data.model.WorldEntry
import com.whitemoon319.ocvault.data.model.WorldTree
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
    val tree = remember(all) { WorldTree(all) }
    var pending by remember(entry.id) { mutableStateOf<Pair<String?, String>?>(null) }
    pending?.let { (target, title) ->
        OpaqueTheme {
            OcDialog(onDismissRequest = { pending = null },
                title = { Text(tr(R.string.hub_move)) },
                text = { Text(tr(R.string.hub_impact, title, tree.descendants(listOf(entry.id)).size)) },
                confirmButton = { TextButton(tr(R.string.hub_move), onClick = { onPick(target) }) },
                dismissButton = { TextButton(tr(R.string.label_cancel), onClick = { pending = null }) })
        }
        return
    }
    fun choose(parent: String?, name: String) {
        if (entry.parentId == parent) onDismiss()
        else if (tree.rootById[entry.id] == null || tree.rootById[entry.id] != (parent?.let(tree.rootById::get) ?: entry.id))
            pending = parent to name
        else onPick(parent)
    }
    val top = tr(R.string.world_parent_top)
    val candidates = remember(entry.id, all) { WorldTree(all).rows(exclude = entry.id) }
    OpaqueTheme {
        OcDialog(
            onDismissRequest = onDismiss,
            title = { Text(tr(R.string.world_parent_pick)) },
            text = {
                LazyColumn(Modifier.heightIn(max = 420.dp)) {
                    item {
                        MoveTargetRow(
                            depth = 0,
                            label = tr(R.string.world_parent_top),
                            hint = null,
                            current = entry.parentId == null,
                        ) { choose(null, top) }
                    }
                    items(candidates, key = { it.entry.id }) { row ->
                        MoveTargetRow(
                            depth = row.depth + 1,
                            label = row.entry.title.ifBlank { tr(R.string.ed_untitled) },
                            hint = row.entry.category.takeIf { it.isNotBlank() },
                            current = entry.parentId == row.entry.id,
                        ) { choose(row.entry.id, row.entry.title) }
                    }
                }
            },
            confirmButton = {
                TextButton(tr(R.string.label_cancel), onClick = onDismiss)
            },
        )
    }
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
            .padding(start = Spacing.xs + (depth.coerceAtMost(5) * 14).dp, end = Spacing.sm, top = 9.dp, bottom = 9.dp),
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
