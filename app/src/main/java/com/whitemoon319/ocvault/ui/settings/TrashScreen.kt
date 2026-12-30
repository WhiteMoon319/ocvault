package com.whitemoon319.ocvault.ui.settings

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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ArrowBack
import com.whitemoon319.ocvault.ui.design.Icon
import com.whitemoon319.ocvault.ui.design.IconButton
import androidx.compose.material3.MaterialTheme
import com.whitemoon319.ocvault.ui.design.Scaffold
import com.whitemoon319.ocvault.ui.design.Text
import com.whitemoon319.ocvault.ui.design.TextButton
import com.whitemoon319.ocvault.ui.design.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.produceState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import com.whitemoon319.ocvault.ui.roleplay.moment
import com.whitemoon319.ocvault.data.roleplay.RoleplaySession
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import com.whitemoon319.ocvault.data.model.Kind
import com.whitemoon319.ocvault.ui.design.OcDialog
import kotlinx.coroutines.launch
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.whitemoon319.ocvault.R
import com.whitemoon319.ocvault.ui.theme.Spacing
import com.whitemoon319.ocvault.data.repo.TrashItem
import com.whitemoon319.ocvault.ui.VaultViewModel
import com.whitemoon319.ocvault.ui.components.ListItemDivider
import com.whitemoon319.ocvault.ui.components.Tag
import com.whitemoon319.ocvault.ui.text.tr
import java.text.DateFormat
import java.util.Date

/**
 * 回收站。
 *
 * ── 为什么现在才做 ────────────────────────────────────────────────
 *
 * 删除一直是「打墓碑 + 等同步」，数据从来没真的离开数据库，但界面上没有任何
 * 地方列墓碑 —— 于是「我删错了一个人」在体验上等于永久丢失。这个页面只是
 * 把一直存在的东西摆出来，恢复走 `VaultRepo.restoreItem` 那条专门的路径。
 *
 * ── 为什么不分页 ────────────────────────────────────────────────
 *
 * 回收站里的东西是「删掉的」，不是「攒着的」。真到几百条的时候，用户想要的是
 * 「清空」而不是「翻页」，而清空目前不做（服务端没有物理删除，清了也会被
 * 下一次 pull 拉回来 —— 与其做一个假按钮，不如不做）。
 */
@Composable
fun TrashScreen(vm: VaultViewModel, onBack: () -> Unit) {
    val rows by vm.trash.collectAsStateWithLifecycle()
    val context = androidx.compose.ui.platform.LocalContext.current
    val restoreHint = tr(R.string.trash_parent_first)
    var restoring by remember { mutableStateOf<TrashItem?>(null) }
    val scope = rememberCoroutineScope()
    restoring?.let { row ->
        val project = row.kind == Kind.Project.wire
        val relation = row.kind == Kind.Relation.wire
        val note = row.kind == Kind.WorldNote.wire
        val file = row.kind == Kind.WorldFile.wire
        val world = row.kind == Kind.World.wire
        var asRoot by remember(row) { mutableStateOf(false) }
        val existingFile by produceState<String?>(null, row) {
            if (file) value = vm.worldFiles.existingCopy(row)
        }
        val singleTurn = row.kind == Kind.RoleplayTurn.wire
        val parent by produceState<RoleplaySession?>(null, row) {
            if (singleTurn) value = vm.roleplay.turnParent(row)
        }
        var failed by remember(row) { mutableStateOf(false) }
        var saving by remember(row) { mutableStateOf(false) }
        com.whitemoon319.ocvault.ui.theme.OpaqueTheme {
            OcDialog(
                onDismissRequest = { if (!saving) restoring = null },
                title = { Text(tr(R.string.trash_restore)) },
                text = {
                    Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                        if (singleTurn) {
                            parent?.let { chat ->
                                Text(tr(R.string.rp_chat_source, chat.title.ifBlank { chat.persona.name }))
                                Text(listOfNotNull(chat.persona.name, chat.identity.contact?.name, moment(chat)).joinToString(" · "))
                            }
                            Text(row.title)
                        }
                        if (project) {
                            Text(row.title.ifBlank { tr(R.string.label_untitled) })
                            Text(tr(when {
                                row.missingTrack -> R.string.trash_project_no_track
                                failed -> R.string.trash_project_incomplete
                                else -> R.string.trash_project_check
                            }))
                        } else if (row.kind == Kind.GroupRoom.wire) {
                            Text(if (failed) tr(R.string.rp_restore_failed) else tr(R.string.gp_restore, row.title, row.turnIds.size))
                        } else if (relation) {
                            Text(row.title)
                            Text(tr(if (failed) R.string.trash_relation_failed else R.string.trash_relation_hint))
                        } else if (note) {
                            Text(row.title)
                            Text(tr(if (failed) R.string.hub_note_restore_fail else R.string.hub_note_restore))
                        } else if (file) {
                            Text(row.title)
                            val name = existingFile
                            if (name != null) Text(tr(R.string.trash_file_duplicate, name))
                            else Text(tr(if (failed) R.string.hub_file_failed else R.string.hub_file_restore))
                        } else if (world) {
                            Text(row.title.ifBlank { tr(R.string.label_untitled) })
                            Text(tr(if (failed) R.string.world_restore_failed else R.string.world_restore_hint))
                            com.whitemoon319.ocvault.ui.design.OcFilterChip(asRoot, {
                                asRoot = !asRoot
                                failed = false
                            }, { Text(tr(R.string.hub_root)) })
                        } else Text(if (failed) tr(if (singleTurn) R.string.rp_restore_turn_failed else R.string.rp_restore_failed)
                            else if (singleTurn) tr(R.string.rp_restore_turn)
                            else tr(R.string.rp_restore, row.title.ifBlank { tr(R.string.label_untitled) }, row.turnIds.size))
                    }
                },
                confirmButton = {
                    TextButton(tr(R.string.trash_restore), onClick = {
                        saving = true
                        scope.launch {
                            failed = !runCatching {
                                when {
                                    row.kind == Kind.GroupRoom.wire -> vm.groups.restore(row)
                                    project -> vm.restoreTrashedProject(row)
                                    relation -> vm.restoreTrashedRelation(row)
                                    note -> vm.restoreWorldNote(row)
                                    file -> vm.worldFiles.restore(row)
                                    world -> vm.restoreWorld(row, asRoot)
                                    singleTurn -> vm.roleplay.restoreTurn(row)
                                    else -> vm.roleplay.restore(row)
                                }
                            }.getOrDefault(false)
                            saving = false
                            if (!failed) restoring = null
                        }
                    }, enabled = !saving && !failed && !row.missingTrack && existingFile == null)
                },
                dismissButton = { TextButton(tr(R.string.label_cancel), onClick = { restoring = null }, enabled = !saving) },
            )
        }
    }

    SettingsPageScaffold(
        title = tr(R.string.trash_title),
        onBack = onBack,
    ) {
        if (rows.isEmpty()) {
            /*
             * 空状态。
             *
             * 原来是一个撑满屏幕、垂直居中的 Box —— 那时没有统一的滚动容器，
             * 只能自己铺满。现在放进列表的第一项，用上边距把它压到视觉中心
             * 附近，和列表非空时的起点保持一致。
             */
            item {
                Box(
                    Modifier.fillMaxWidth().padding(top = Spacing.fabClearance),
                    contentAlignment = Alignment.Center,
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.padding(horizontal = 40.dp),
                    ) {
                        Text(
                            tr(R.string.trash_empty),
                            style = MaterialTheme.typography.titleMedium,
                        )
                        Spacer(Modifier.height(Spacing.tight))
                        Text(
                            tr(R.string.trash_empty_hint),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                        )
                    }
                }
            }
        } else {
            /*
             * 列表非空时也要说清保留期。
             *
             * 只在空状态显示这句，等于「东西真在里面的时候反而看不到」——
             * 而恰恰是这时候用户才会想「这些会一直留着吗」。
             */
            item {
                Text(
                    tr(R.string.trash_empty_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = Spacing.xl, vertical = Spacing.md),
                )
            }
            items(rows, key = { it.id }) { row ->
                TrashRow(row = row, onRestore = {
                    if (row.kind == Kind.Project.wire || row.kind == Kind.Relation.wire || row.kind == Kind.GroupRoom.wire ||
                        row.kind == Kind.WorldNote.wire || row.kind == Kind.WorldFile.wire ||
                        row.kind == Kind.World.wire || row.kind == Kind.RoleplaySession.wire || row.kind == Kind.RoleplayTurn.wire)
                        restoring = row else vm.restoreFromTrash(row) {
                            android.widget.Toast.makeText(context, restoreHint, android.widget.Toast.LENGTH_LONG).show()
                        }
                })
                ListItemDivider()
            }
        }
    }
}

@Composable
private fun TrashRow(row: TrashItem, onRestore: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = Spacing.lg, end = Spacing.sm, top = Spacing.snug, bottom = Spacing.snug),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
            ) {
                /*
                 * 类型用「小标签」而不是一个新列：回收站里一眼要看的是
                 * 「这是谁」，类型只是辅助信息，占一列会把标题挤成两行。
                 */
                Tag(text = tr(kindLabel(row.kind)))
                Text(
                    text = row.title.ifBlank { tr(R.string.label_untitled) },
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (row.subtitle.isNotBlank()) {
                Spacer(Modifier.height(2.dp))
                Text(
                    text = row.subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = if (row.kind == Kind.Relation.wire) Int.MAX_VALUE else 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.height(3.dp))
            Text(
                text = fmtTime(row.at),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.outline,
            )
        }
        Spacer(Modifier.width(Spacing.sm))
        TextButton(tr(if (row.missingTrack) R.string.trash_project_help else R.string.trash_restore), onClick = onRestore)
    }
}

/**
 * 种类 → 文案 key。
 *
 * 返回 Int（资源 id）而不是 String：`tr()` 是 @Composable，只能在这里的
 * 上层调用处求值。返回字符串的话，这个函数就得自己拿 Context，也就绕开了
 * 文风开关。
 */
private fun kindLabel(kind: String): Int = when (kind) {
    "oc" -> R.string.label_character
    "worldFile" -> R.string.hub_file
    "worldNote" -> R.string.hub_notes
    "world" -> R.string.label_lore
    "relation" -> R.string.label_relation
    "article" -> R.string.label_article
    "project" -> R.string.label_project
    "timeline" -> R.string.label_timeline
    "knowledge" -> R.string.slice_knowledge
    "relationView" -> R.string.rel_view
    "groupRoom" -> R.string.gp_title
    "roleplaySession" -> R.string.rp_session
    "roleplayTurn" -> R.string.rp_turn
    else -> R.string.trash_kind_other
}

/** 用系统 locale 的短格式，不自己拼「M月d日」——那会把英文用户也带上中文 */
private fun fmtTime(at: Long): String =
    if (at <= 0L) "" else DateFormat.getDateTimeInstance(
        DateFormat.SHORT,
        DateFormat.SHORT,
    ).format(Date(at))
