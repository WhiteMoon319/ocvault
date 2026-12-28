package com.whitemoon319.ocvault.ui.world

import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.ui.platform.LocalDensity
import com.whitemoon319.ocvault.ui.design.OcDropdownMenu
import com.whitemoon319.ocvault.ui.design.OcDropdownMenuItem
import com.whitemoon319.ocvault.ui.design.TextButton
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.outlined.MoreVert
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
import com.whitemoon319.ocvault.ui.time.showHistoryIfActive
import com.whitemoon319.ocvault.ui.time.Shelf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.whitemoon319.ocvault.data.model.WorldEntry
import com.whitemoon319.ocvault.data.model.WorldTree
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
fun WorldScreen(vm: VaultViewModel, onOpen: (String) -> Unit, onHub: (String, String) -> Unit) {
    if (showHistoryIfActive(vm, Shelf.Worlds)) return
    val worlds by vm.worlds.collectAsStateWithLifecycle()
    val project by vm.currentProject.collectAsStateWithLifecycle()

    val notes by vm.worldNotes.collectAsStateWithLifecycle()
    val files by vm.worldFiles.files.collectAsStateWithLifecycle(emptyList())
    val available by vm.worldFiles.availableParts.collectAsStateWithLifecycle(hashSetOf())
    val tree = remember(worlds) { WorldTree(worlds) }
    val pid = project?.id
    val detached = remember(tree, pid, files) {
        files.filter { it.projectId == pid && tree.rootById[it.ownerId] != it.rootId }
    }
    val lostNotes = remember(tree, pid, notes) {
        notes.filter { it.projectId == pid && it.rootId !in tree.roots }
    }
    var showDetached by remember(pid) { mutableStateOf(false) }
    val blocked = tr(R.string.hub_move_blocked)
    var toggled by rememberSaveable(project?.id) { mutableStateOf(emptySet<String>()) }
    var creating by remember { mutableStateOf(false) }
    var moving by remember { mutableStateOf<WorldEntry?>(null) }
    val openSet = remember(tree, toggled) { (tree.roots - toggled) + (toggled - tree.roots) }
    val rows = remember(tree, openSet) { tree.rows(openSet) }
    val context = androidx.compose.ui.platform.LocalContext.current
    val changed = tr(R.string.world_changed)

    fun openCreated(id: String?) {
        if (id != null) onOpen(id)
        else android.widget.Toast.makeText(context, changed, android.widget.Toast.LENGTH_LONG).show()
    }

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
                        openCreated(id)
                    }
                },
                icon = { Icon(Icons.Outlined.Add, contentDescription = null) },
                text = { Text(tr(R.string.world_new)) },
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
            )
        },
    ) { pad ->
        if (worlds.isEmpty() && detached.isEmpty() && lostNotes.isEmpty()) {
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
                modifier = Modifier.padding(
                    start = pad.calculateStartPadding(androidx.compose.ui.platform.LocalLayoutDirection.current),
                    top = pad.calculateTopPadding(),
                    end = pad.calculateEndPadding(androidx.compose.ui.platform.LocalLayoutDirection.current),
                ).fillMaxSize(),
                contentPadding = PaddingValues(
                    start = Spacing.listHorizontal,
                    end = Spacing.listHorizontal,
                    top = Spacing.sm,
                    bottom = barInset + Spacing.fabClearance,
                ),
                verticalArrangement = Arrangement.spacedBy(Spacing.listItemVertical),
            ) {
                if (detached.isNotEmpty() || lostNotes.isNotEmpty()) {
                    item {
                        TextButton(
                            tr(R.string.hub_detached, detached.size + lostNotes.size),
                            { showDetached = !showDetached })
                    }
                    if (showDetached) {
                        item { Text(tr(R.string.hub_detached_help), style = MaterialTheme.typography.bodySmall) }
                        items(detached, key = { "detached-file-" + it.id }) { f ->
                            AttachmentCard(vm, f, f.ownerId.take(8),
                                (0 until f.count).count { f.partId(it) in available }, recovering = true)
                        }
                        items(lostNotes, key = { "detached-note-" + it.id }) { n ->
                            HubCard(n.label, tr(n.kind.word) + " · " + n.ownerId.take(8)) {
                                n.image?.let { WorldPicture(it, n.label) }
                                androidx.compose.foundation.text.selection.SelectionContainer { Text(n.text) }
                            }
                        }
                    }
                }
                if (tree.unplaced.isNotEmpty()) {
                    item {
                        Column {
                            Text(tr(R.string.world_unplaced, tree.unplaced.size), color = MaterialTheme.colorScheme.error)
                            Text(tr(R.string.world_unplaced_hint), style = MaterialTheme.typography.bodySmall)
                        }
                    }
                    items(tree.unplaced, key = { it.id }) { e ->
                        WorldRow(e, 0, false, false, {}, { onOpen(e.id) }, {}, { moving = e }, allowChild = false)
                    }
                }
                items(rows, key = { it.entry.id }) { row ->
                    val e = row.entry
                    val hasChild = tree.hasChildren(e.id)
                    WorldRow(
                        entry = e,
                        depth = row.depth,
                        hasChild = hasChild,
                        expanded = e.id in openSet,
                        onToggle = {
                            toggled = if (e.id in toggled) toggled - e.id else toggled + e.id
                        },
                        onClick = { onOpen(e.id) },
                        onAddChild = {
                            vm.createWorld(e.id, "", ::openCreated)
                        },
                        onMove = { moving = e },
                        onHub = tree.rootById[e.id]?.let { root -> { onHub(root, e.id) } },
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
                if (tree.leavesRoot(target.id, parentId) && tree.hasLinkedMaterial(target.id, notes, files)) {
                    android.widget.Toast.makeText(context, blocked, android.widget.Toast.LENGTH_LONG).show()
                } else vm.editWorld(target, target.copy(parentId = parentId)) { ok ->
                    if (!ok) android.widget.Toast.makeText(context, changed, android.widget.Toast.LENGTH_LONG).show()
                }
            },
        )
    }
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
    allowChild: Boolean = true,
    onHub: (() -> Unit)? = null,
) {
    var menu by remember(entry.id) { mutableStateOf(false) }
    BoxWithConstraints(Modifier.fillMaxWidth().padding(start = (depth.coerceAtMost(4) * 12).dp)) {
        // 深层缩进、窄屏或大字号时，工作台换到标题下方，给条目名称留出空间。
        val compact = maxWidth / LocalDensity.current.fontScale < 312.dp
        Row(
            modifier = Modifier.fillMaxWidth().clip(MaterialTheme.shapes.small)
                .clickable(onClick = onClick).padding(vertical = Spacing.xs),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
        ) {
            if (hasChild) {
                IconButton(onClick = onToggle, modifier = Modifier.size(48.dp)) {
                    Icon(
                        if (expanded) Icons.Outlined.ExpandMore else Icons.Outlined.ChevronRight,
                        contentDescription = tr(if (expanded) R.string.world_collapse else R.string.world_expand),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            } else {
                Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) {
                    Box(Modifier.size(5.dp).clip(CircleShape).background(MaterialTheme.colorScheme.outline))
                }
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                Text(
                    text = entry.title.ifBlank { tr(R.string.ed_untitled) },
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = if (depth == 0) FontWeight.SemiBold else FontWeight.Normal,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                val details = listOfNotNull(
                    entry.category.takeIf { it.isNotBlank() },
                    if (entry.linkedOcIds.isNotEmpty()) tr(R.string.world_linked_n, entry.linkedOcIds.size) else null,
                )
                if (details.isNotEmpty()) Text(
                    details.joinToString(" · "), style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary, maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
                if (compact && onHub != null) TextButton(tr(R.string.hub_open), onHub)
            }
            if (!compact && onHub != null) TextButton(tr(R.string.hub_open), onHub)
            if (allowChild) {
                Box {
                    IconButton(onClick = { menu = true }, modifier = Modifier.size(48.dp)) {
                        Icon(Icons.Outlined.MoreVert, contentDescription = tr(R.string.proj_more_cd))
                    }
                    OcDropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        OcDropdownMenuItem(
                            text = { Text(tr(R.string.world_new_child)) },
                            leadingIcon = { Icon(Icons.Outlined.Add, null) },
                            onClick = { menu = false; onAddChild() },
                        )
                        OcDropdownMenuItem(
                            text = { Text(tr(R.string.world_parent_pick)) },
                            leadingIcon = { Icon(Icons.Outlined.SwapVert, null) },
                            onClick = { menu = false; onMove() },
                        )
                    }
                }
            } else {
                IconButton(onClick = onMove, modifier = Modifier.size(48.dp)) {
                    Icon(Icons.Outlined.SwapVert, contentDescription = tr(R.string.world_parent_pick))
                }
            }
        }
    }
}
