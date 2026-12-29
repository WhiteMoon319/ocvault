package com.whitemoon319.ocvault.ui.settings

import androidx.compose.foundation.clickable
import com.whitemoon319.ocvault.data.repo.groupRecovery
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import com.whitemoon319.ocvault.ui.design.OcDialog
import com.whitemoon319.ocvault.ui.design.Actions
import androidx.compose.foundation.layout.heightIn
import com.whitemoon319.ocvault.ui.design.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import com.whitemoon319.ocvault.ui.design.Text
import com.whitemoon319.ocvault.ui.design.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.whitemoon319.ocvault.ui.theme.OpaqueTheme
import com.whitemoon319.ocvault.R
import com.whitemoon319.ocvault.ui.theme.Spacing
import com.whitemoon319.ocvault.ui.design.OcTextButtonEx
import com.whitemoon319.ocvault.ui.text.tr
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.whitemoon319.ocvault.data.db.ConflictPreview
import com.whitemoon319.ocvault.data.sync.ConflictMerge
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
    conflicts: List<ConflictPreview>,
    onKeepLocal: (ConflictPreview) -> Unit,
    onKeepServer: (ConflictPreview) -> Unit,
    onKeepBoth: (ConflictPreview) -> Unit,
    onMerge: (ConflictPreview, String) -> Unit,
    onDismiss: () -> Unit,
) {
    OpaqueTheme {
        OcDialog(
            onDismissRequest = onDismiss,
            title = { Text(tr(R.string.conf_title, conflicts.size)) },
            text = {
                if (conflicts.isEmpty()) {
                    Text(
                        tr(R.string.conf_done),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    Column(
                        modifier = Modifier.verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(Spacing.sectionGap),
                    ) {
                        conflicts.forEachIndexed { i, preview ->
                            ConflictBlock(preview, onKeepLocal, onKeepServer, onKeepBoth, onMerge)
                            if (i != conflicts.lastIndex) HorizontalDivider()
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(tr(R.string.label_close), onClick = onDismiss)
            },
        )
    }
}

@Composable
private fun ConflictBlock(
    preview: ConflictPreview,
    onKeepLocal: (ConflictPreview) -> Unit,
    onKeepServer: (ConflictPreview) -> Unit,
    onKeepBoth: (ConflictPreview) -> Unit,
    onMerge: (ConflictPreview, String) -> Unit,
) {
    val c = preview.snapshot
    if (c.kind == "timeTrack") {
        com.whitemoon319.ocvault.ui.time.TrackConflict(c, { onKeepLocal(preview) }, { onKeepServer(preview) }) { onMerge(preview,it) }
        return
    }
    val rows = remember(c) { PayloadDiff.diff(c.localPayload, c.serverPayload) }
    val title = remember(c) { PayloadDiff.displayName(c.serverPayload) }
    val shown = remember(c) { foldContext(rows) }
    val changed = remember(c) { PayloadDiff.changedCount(rows) }

    Column(verticalArrangement = Arrangement.spacedBy(Spacing.snug)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false),
            )
            Spacer(Modifier.width(Spacing.tight))
            Text(
                kindLabel(c.kind),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        if (c.serverDeleted && !c.localDeleted && c.kind == "project") {
            Text(tr(R.string.mt_project_delete_pair), style = MaterialTheme.typography.bodyMedium)
        }
        if (changed == 0 && c.serverDeleted == c.localDeleted) {
            /*
             * 内容完全一致、只有 rev 不同。少见但不是不可能（比如两台设备
             * 都点了保存而没改动）。说明白，别让人盯着空白发愣。
             */
            Text(
                tr(R.string.conf_same),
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
                tr(R.string.conf_legend),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.outline,
            )
        }

        /*
         * 章节关联按组显示，避免跨设备拼接出失效的引用。
         */
        val choices = remember(c) {
            if (ConflictMerge.allowsFieldMerge(c.kind)) ConflictMerge.choices(c.localPayload, c.serverPayload)
            else emptyList()
        }
        if (c.localDeleted) Text(tr(R.string.conf_deleted_local))
        if (c.serverDeleted) Text(tr(R.string.conf_deleted_remote))
        if (!c.localDeleted && !c.serverDeleted && choices.isNotEmpty()) {
            MergePicks(preview, choices, onMerge)
        }

        Actions {
            val copy = remember(c) { c.groupRecovery() != null }
            ActionButton(tr(if (copy) R.string.gp_keep_reply else R.string.conf_keep_local)) { onKeepLocal(preview) }
            ActionButton(tr(R.string.conf_keep_server)) { onKeepServer(preview) }
            if (!c.localDeleted && !c.serverDeleted && ConflictMerge.allowsCopy(c.kind))
                ActionButton(tr(R.string.conf_keep_both)) { onKeepBoth(preview) }
        }
    }
}

@Composable
private fun ActionButton(text: String, onClick: () -> Unit) {
    OcTextButtonEx(text, onClick = onClick,
        contentPadding = PaddingValues(horizontal = Spacing.sm, vertical = Spacing.sm),)
}

/**
 * kind 的 wire 值 → 显示名。没收录的直接显示原值，不去猜。
 *
 * 这个函数要读字符串资源，所以是 @Composable：资源是按当前 Locale 查的，
 * 不能在一个普通的纯函数里取。调用点都在 composable 里，没问题。
 */
@Composable
private fun kindLabel(kind: String): String = when (kind) {
    "oc" -> tr(R.string.conf_kind_oc)
    "project" -> tr(R.string.conf_kind_project)
    "relation" -> tr(R.string.conf_kind_relation)
    "worldFile", "worldPart" -> tr(R.string.hub_file)
    "worldNote" -> tr(R.string.hub_notes)
    "world" -> tr(R.string.conf_kind_world)
    "answer" -> tr(R.string.conf_kind_answer)
    "question" -> tr(R.string.conf_kind_question)
    "questionQueue" -> tr(R.string.conf_kind_queue)
    "setting" -> tr(R.string.conf_kind_setting)
    "timeline" -> tr(R.string.conf_kind_timeline)
    "knowledge" -> tr(R.string.slice_knowledge)
    "groupRoom" -> tr(R.string.gp_title)
    "groupLine" -> tr(R.string.rp_turn)
    "roleplaySession" -> tr(R.string.rp_session)
    "relationView" -> tr(R.string.rel_view)
    "countryReigns" -> tr(R.string.reign_title)
    "roleplayTurn" -> tr(R.string.rp_turn)
    else -> kind
}

/**
 * 逐字段选：每个差异一行，左边服务端、右边本地，点哪边用哪边。
 *
 * ── 为什么默认全部用服务端 ──────────────────────────────────
 *
 * 服务端那份是「已经写进去的」，本地那份可能从没成功推上去过。
 * 以服务端为底，用户不点就是「接受远端」，这和「什么都不做」的直觉一致。
 *
 * ── 为什么只列前几个 ────────────────────────────────────────
 *
 * 差异超过六个时，这个区块会变成两屏长的表格，把三个主按钮挤到看不见 ——
 * 而主按钮才是大多数人要用的。列前六个，剩下的明说没列。
 */
@Composable
private fun MergePicks(
    preview: ConflictPreview,
    choices: List<ConflictMerge.FieldChoice>,
    onMerge: (ConflictPreview, String) -> Unit,
) {
    val c = preview.snapshot
    /* key → 是否取本地值 */
    var picks by remember(preview) { mutableStateOf(emptySet<String>()) }

    Column(verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
        Text(
            tr(R.string.conf_merge_title),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.primary,
        )
        choices.forEach { ch ->
            val localOn = ch.key in picks
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    when (ch.key) {
                        "/works" -> tr(R.string.work_shelf)
                        "/volumes" -> tr(R.string.vol_title)
                        "/sections" -> tr(R.string.section_heading)
                        "/workId" -> tr(R.string.chapter_directory_group)
                        "/eventId" -> tr(R.string.art_moment)
                        "/linkedOcIds" -> tr(R.string.work_cast)
                        "/chapterOutline" -> tr(R.string.chapter_plan)
                        else -> ch.label
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.width(72.dp),
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                )
                SideValue(
                    text = ch.serverValue,
                    selected = !localOn,
                    modifier = Modifier.weight(1f).selectable(!localOn) {
                        picks = picks - ch.key
                    },
                )
                SideValue(
                    text = ch.localValue,
                    selected = localOn,
                    modifier = Modifier.weight(1f).selectable(localOn) {
                        picks = picks + ch.key
                    },
                )
            }
        }
        TextButton(tr(R.string.conf_merge_apply), onClick = { onMerge(preview, ConflictMerge.merge(c.localPayload, c.serverPayload, picks)) },)
    }
}

@Composable
private fun SideValue(text: String, selected: Boolean, modifier: Modifier) {
    Text(
        text.ifBlank { tr(R.string.conf_empty_pair) },
        style = MaterialTheme.typography.bodySmall,
        color = if (selected) {
            MaterialTheme.colorScheme.primary
        } else {
            MaterialTheme.colorScheme.onSurfaceVariant
        },
        fontWeight = if (selected) FontWeight.Medium else null,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier.heightIn(min = 48.dp).padding(vertical = Spacing.sm),
    )
}
