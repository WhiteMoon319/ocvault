package com.whitemoon319.ocvault.ui.world

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.SwapVert
import com.whitemoon319.ocvault.ui.design.OcExtendedFab
import com.whitemoon319.ocvault.ui.design.Icon
import com.whitemoon319.ocvault.ui.design.IconButton
import androidx.compose.material3.MaterialTheme
import com.whitemoon319.ocvault.ui.design.Scaffold
import com.whitemoon319.ocvault.ui.design.Text
import com.whitemoon319.ocvault.ui.design.OcTopAppBar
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
import com.whitemoon319.ocvault.data.model.WorldEntry
import com.whitemoon319.ocvault.ui.VaultViewModel
import com.whitemoon319.ocvault.R
import com.whitemoon319.ocvault.ui.theme.Spacing
import com.whitemoon319.ocvault.ui.text.tr
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.calculateEndPadding

/**
 * 世界观 —— 树形，不是平铺分类。
 *
 * 顶层是「世界」（一个企划可以有好几个：现实线、if 线、前世今生），
 * 世界下面挂任意层子条目。类型（地区、组织、规则……）由作者自己写，
 * 这里只负责显示成一个胶囊标签。
 *
 * 用缩进 + 展开/折叠表达层级，而不是一层层跳页面 —— 人看设定的时候
 * 需要「同时看到上下文」，跳进跳出会丢失位置感。
 */
@Composable
fun WorldScreen(vm: VaultViewModel, onOpen: (String) -> Unit) {
    val worlds by vm.worlds.collectAsStateWithLifecycle()
    val project by vm.currentProject.collectAsStateWithLifecycle()

    var expanded by remember { mutableStateOf(setOf<String>()) }
    var creating by remember { mutableStateOf(false) }
    /* 正在挑上级的那一条（null = 选择器没开） */
    var moving by remember { mutableStateOf<WorldEntry?>(null) }

    // 默认展开所有顶层世界，不然打开是一片折叠状态，什么都看不见
    val autoExpanded = remember(worlds) {
        worlds.filter { it.parentId == null }.map { it.id }.toSet()
    }
    val openSet = expanded + autoExpanded

    val rows = remember(worlds, openSet) { flattenTree(worlds, openSet) }

    /*
     * 悬浮底栏压在内容上的高度，交给 Scaffold 的 contentWindowInsets。
     *
     * FAB 的位置是按「内容区底部」算的，content 不让位，FAB 就会贴到屏幕底、
     * 直接压在胶囊上（盖住右侧两个图标）。而 content 自身**不消费**这个 bottom
     * —— 列表要一路铺到屏幕底，玻璃才有东西可透。
     */
    val barInset = com.whitemoon319.ocvault.ui.components.LocalFloatingBarInset.current
    val barInsetPx = with(androidx.compose.ui.platform.LocalDensity.current) { barInset.roundToPx() }

    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, barInsetPx),
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            OcTopAppBar(
                title = tr(R.string.world_title),
                subtitle = project?.name?.ifBlank { tr(R.string.world_proj_unnamed) }
                    ?: tr(R.string.world_proj_none),
            )
        },
        floatingActionButton = {
            // 同上：tr 不能在 onClick 里调，组合期先取出来
            val newWorldCategory = tr(R.string.world_title)
            OcExtendedFab(
                onClick = {
                    if (creating) return@OcExtendedFab
                    creating = true
                    vm.createWorld(null, newWorldCategory) { id ->
                        creating = false
                        onOpen(id)
                    }
                },
                icon = { Icon(Icons.Outlined.Add, contentDescription = null) },
                text = { Text(tr(R.string.world_new), style = MaterialTheme.typography.titleSmall) },
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
            )
        },
    ) { pad ->
        if (worlds.isEmpty()) {
            Box(Modifier
            .padding(
                start = pad.calculateStartPadding(androidx.compose.ui.platform.LocalLayoutDirection.current),
                top = pad.calculateTopPadding(),
                end = pad.calculateEndPadding(androidx.compose.ui.platform.LocalLayoutDirection.current),
            )
            .fillMaxSize().padding(32.dp), contentAlignment = Alignment.TopCenter) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Spacer(Modifier.height(64.dp))
                    Text(tr(R.string.world_empty), style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(Spacing.tight))
                    Text(
                        tr(R.string.world_empty_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier
            .padding(
                start = pad.calculateStartPadding(androidx.compose.ui.platform.LocalLayoutDirection.current),
                top = pad.calculateTopPadding(),
                end = pad.calculateEndPadding(androidx.compose.ui.platform.LocalLayoutDirection.current),
            )
            .fillMaxSize(),
                contentPadding = PaddingValues(
                    start = Spacing.lg,
                    end = Spacing.lg,
                    bottom = Spacing.fabClearance,
                ),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                items(rows, key = { it.entry.id }) { row ->
                    val e = row.entry
                    val hasChild = worlds.any { it.parentId == e.id }
                    WorldRow(
                        entry = e,
                        depth = row.depth,
                        hasChild = hasChild,
                        expanded = e.id in openSet,
                        onToggle = {
                            expanded = if (e.id in expanded) expanded - e.id else expanded + e.id
                        },
                        onClick = { onOpen(e.id) },
                        onAddChild = {
                            vm.createWorld(e.id, "") { id -> onOpen(id) }
                        },
                        onMove = { moving = e },
                    )
                }
            }
        }
    }

    moving?.let { target ->
        WorldMoveDialog(
            entry = target,
            all = worlds,
            onDismiss = { moving = null },
            onPick = { parentId ->
                moving = null
                /* 只改归属，正文和关联角色都不动；updatedAt 由 repo 统一刷新 */
                vm.saveWorld(target.copy(parentId = parentId))
            },
        )
    }
}

private data class Row(val entry: WorldEntry, val depth: Int)

/**
 * 把树拍平成「(节点, 深度)」列表，只包含当前展开的部分。
 *
 * 不用 LazyColumn 的树形组件（也没有），扁平化之后 items() 能直接
 * 复用 LazyColumn 的回收能力，比手写嵌套 Column 稳。
 */
private fun flattenTree(
    all: List<WorldEntry>,
    open: Set<String>,
    parentId: String? = null,
    depth: Int = 0,
    out: MutableList<Row> = mutableListOf(),
): List<Row> {
    all.filter { it.parentId == parentId }
        .sortedBy { it.updatedAt }
        .forEach { e ->
            out.add(Row(e, depth))
            if (e.id in open) flattenTree(all, open, e.id, depth + 1, out)
        }
    return out
}

@Composable
private fun WorldRow(
    entry: WorldEntry,
    depth: Int,
    hasChild: Boolean,
    expanded: Boolean,
    onToggle: () -> Unit,
    onClick: () -> Unit,
    onAddChild: () -> Unit,
    onMove: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = (depth * 16).dp)
            .clip(MaterialTheme.shapes.small)
            .clickable { onClick() }
            .padding(vertical = Spacing.sm, horizontal = Spacing.tight),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // 展开箭头 / 占位，保证同一层的文字左边缘对齐
        Box(Modifier.size(24.dp), contentAlignment = Alignment.Center) {
            if (hasChild) {
                Icon(
                    if (expanded) Icons.Outlined.ExpandMore else Icons.Outlined.ChevronRight,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier
                        .size(20.dp)
                        .clickable { onToggle() },
                )
            } else {
                Box(
                    Modifier
                        .size(4.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.outline.copy(alpha = 0.5f))
                )
            }
        }

        Spacer(Modifier.width(Spacing.xs))

        Text(
            entry.category,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier
                .clip(MaterialTheme.shapes.extraSmall)
                .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f))
                .padding(horizontal = 5.dp, vertical = 1.dp),
        )

        Spacer(Modifier.width(Spacing.sm))

        Text(
            text = entry.title.ifBlank { tr(R.string.ed_untitled) },
            style = MaterialTheme.typography.bodyLarge,
            fontWeight = if (depth == 0) FontWeight.SemiBold else FontWeight.Normal,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )

        if (entry.linkedOcIds.isNotEmpty()) {
            Text(
                tr(R.string.world_linked_n, entry.linkedOcIds.size),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.outline,
            )
            Spacer(Modifier.width(Spacing.tight))
        }

        IconButton(onClick = onMove, modifier = Modifier.size(32.dp)) {
            Icon(
                Icons.Outlined.SwapVert,
                contentDescription = tr(R.string.world_parent_pick),
                tint = MaterialTheme.colorScheme.outline,
                modifier = Modifier.size(18.dp),
            )
        }

        IconButton(onClick = onAddChild, modifier = Modifier.size(32.dp)) {
            Icon(
                Icons.Outlined.Add,
                contentDescription = tr(R.string.world_new_child),
                tint = MaterialTheme.colorScheme.outline,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}