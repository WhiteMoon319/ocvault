package com.whitemoon319.ocvault.ui.profile

import kotlinx.coroutines.launch
import com.whitemoon319.ocvault.data.repo.VersionHistory
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import com.whitemoon319.ocvault.ui.design.OcDialog
import com.whitemoon319.ocvault.ui.design.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import com.whitemoon319.ocvault.ui.design.Text
import com.whitemoon319.ocvault.ui.design.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.whitemoon319.ocvault.ui.theme.OpaqueTheme
import com.whitemoon319.ocvault.R
import com.whitemoon319.ocvault.ui.theme.Radius
import com.whitemoon319.ocvault.ui.theme.Spacing
import com.whitemoon319.ocvault.ui.design.OcTextButtonEx
import com.whitemoon319.ocvault.ui.text.tr
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.whitemoon319.ocvault.data.repo.VaultRepo
import com.whitemoon319.ocvault.data.sync.DiffRow
import com.whitemoon319.ocvault.data.sync.PayloadDiff
import com.whitemoon319.ocvault.ui.components.DiffLineRow
import com.whitemoon319.ocvault.ui.components.FoldHint
import com.whitemoon319.ocvault.ui.components.foldContext
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/**
 * 版本历史。
 *
 * ── 交互为什么是「点开一版就地展开 diff」而不是另开一屏 ──────────
 *
 * 看历史的典型动作是「刚才那版长什么样」—— 一次只看一个对比。另开一屏
 * 会丢掉列表的位置感（返回时忘了自己看到哪），就地展开则保持了上下文。
 *
 * ── diff 的方向 ─────────────────────────────────────────────
 *
 * `-` 行是**当前版本**，`+` 行是**选中的历史版本**。也就是「从这里
 * 改成了那样」。和 Git 的 `git diff 老版 新版` 方向一致。
 */
@Composable
fun VersionHistoryDialog(
    versions: List<VersionHistory.VersionInfo>,
    currentPayload: String,
    loadPayload: suspend (Int) -> String?,
    onRestore: suspend (Int) -> Boolean,
    previewNotice: @Composable (String) -> Unit = {},
    onDismiss: () -> Unit,
) {
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    var restoring by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    var selected by remember { mutableStateOf<Int?>(null) }
    var diff by remember { mutableStateOf<List<DiffRow>?>(null) }
    var preview by remember { mutableStateOf<String?>(null) }
    var loading by remember { mutableStateOf(false) }

    /*
     * 选中哪一版就去还原哪一版。还原是「走链」（最多 30 次 map 合并），
     * 几十毫秒级，所以直接在主线程协程里做，不额外摆 Loading 状态机。
     */
    LaunchedEffect(selected, currentPayload) {
        val s = selected
        if (s == null) {
            diff = null
            return@LaunchedEffect
        }
        loading = true
        diff = null
        preview = null
        val payload = loadPayload(s)
        preview = payload
        diff = payload?.let { PayloadDiff.diff(currentPayload, it) }
        loading = false
    }

    OpaqueTheme {
        OcDialog(
            onDismissRequest = { if (!restoring) onDismiss() },
            title = { Text(tr(R.string.ver_title)) },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    if (failed) {
                        Text(tr(R.string.ver_restore_failed), color = MaterialTheme.colorScheme.error)
                    }
                    if (versions.isEmpty()) {
                        Text(
                            tr(R.string.ver_empty),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    } else {
                        versions.forEachIndexed { i, v ->
                            VersionRow(
                                v = v,
                                selected = selected == v.seq,
                                onClick = {
                                    if (restoring) return@VersionRow
                                    failed = false
                                    loading = true
                                    diff = null
                                    selected = if (selected == v.seq) null else v.seq
                                },
                            )
                            if (selected == v.seq) {
                                if (!loading) preview?.let { previewNotice(it) }
                                VersionDetail(
                                    loading = loading || restoring,
                                    diff = diff,
                                    onRestore = {
                                        if (!restoring) {
                                            restoring = true
                                            failed = false
                                            scope.launch {
                                                try {
                                                    failed = !onRestore(v.seq)
                                                } catch (e: kotlinx.coroutines.CancellationException) {
                                                    throw e
                                                } catch (e: Exception) {
                                                    failed = true
                                                    android.util.Log.w("VersionHistory", "Restore failed", e)
                                                } finally {
                                                    selected = null
                                                    restoring = false
                                                }
                                            }
                                        }
                                    },
                                )
                            }
                            if (i != versions.lastIndex && selected != v.seq) {
                                HorizontalDivider(
                                    modifier = Modifier.padding(vertical = 2.dp),
                                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f),
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(tr(R.string.label_close), enabled = !restoring, onClick = onDismiss)
            },
        )
    }
}

@Composable
private fun VersionRow(
    v: VersionHistory.VersionInfo,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val bg = if (selected) {
        MaterialTheme.colorScheme.primary.copy(alpha = 0.08f)
    } else {
        androidx.compose.ui.graphics.Color.Transparent
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(bg, RoundedCornerShape(Radius.inner))
            .clickable(onClick = onClick)
            .padding(horizontal = Spacing.sm, vertical = Spacing.sm),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            "v${v.seq}",
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.width(40.dp),
        )
        Text(
            timeText(v.createdAt),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Spacer(Modifier.weight(1f))
        Text(
            when {
                v.anchor -> tr(R.string.ver_anchor, v.changed)
                v.changed == 0 -> tr(R.string.ver_nochange)
                else -> tr(R.string.ver_changed, v.changed)
            },
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.outline,
        )
    }
}

@Composable
private fun VersionDetail(
    loading: Boolean,
    diff: List<DiffRow>?,
    onRestore: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = Spacing.sm, end = Spacing.sm, bottom = Spacing.sm),
        verticalArrangement = Arrangement.spacedBy(Spacing.xs),
    ) {
        when {
            loading -> Text(
                tr(R.string.ver_restoring),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            diff == null -> Text(tr(R.string.ver_unavailable))
            diff.isEmpty() -> Text(
                tr(R.string.ver_same),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            else -> {
                Text(
                    tr(R.string.ver_legend),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.outline,
                )
                foldContext(diff).forEach { item ->
                    if (item.hidden > 0) {
                        FoldHint(item.hidden)
                    } else {
                        item.row?.let { DiffLineRow(it) }
                    }
                }
            }
        }

        Spacer(Modifier.height(2.dp))
        OcTextButtonEx(tr(R.string.ver_restore), onClick = onRestore, enabled = !loading && diff != null,
            contentPadding = androidx.compose.foundation.layout.PaddingValues(
                horizontal = 6.dp,
                vertical = 2.dp,
            ),)
    }
}

/** 几月几号几点。年份省掉 —— 档案的版本都在最近几十次改动里 */
private fun timeText(ms: Long): String =
    Instant.ofEpochMilli(ms)
        .atZone(ZoneId.systemDefault())
        /*
         * Locale 必须写死。
         *
         * 不传 Locale 会跟随系统，某些区域（阿拉伯语、波斯语）的数字不是 0-9，
         * 版本历史里会冒出「٠٩-١٢ ٢٣:٤٥」这种。这是数据时间，不是界面文案，
         * 统一用 Locale.CHINA 输出阿拉伯数字。
         */
        .format(DateTimeFormatter.ofPattern("MM-dd HH:mm", java.util.Locale.CHINA))