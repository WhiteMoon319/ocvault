package com.whitemoon319.ocvault.ui.article
import com.whitemoon319.ocvault.ui.AiController
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import com.whitemoon319.ocvault.ui.design.OcDialog
import com.whitemoon319.ocvault.ui.design.CircularProgressIndicator
import com.whitemoon319.ocvault.ui.design.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import com.whitemoon319.ocvault.ui.design.Text
import com.whitemoon319.ocvault.ui.design.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import com.whitemoon319.ocvault.ui.design.OcFilterChip
import androidx.compose.ui.unit.dp
import com.whitemoon319.ocvault.R
import com.whitemoon319.ocvault.ui.theme.Spacing
import com.whitemoon319.ocvault.ui.VaultViewModel
import com.whitemoon319.ocvault.ui.text.tr
import com.whitemoon319.ocvault.ui.text.diffText

/**
 * AI 校对 / 润色面板。
 *
 * ── 为什么结果必须经用户点头才落地 ──────────────────────────
 *
 * 模型返回的是**改好的全文**，不是补丁。直接写回有两个挽回不了的后果：
 * 一是它可能顺手「精简」掉一整段（prompt 压得住大部分情况，压不住全部），
 * 二是用户可能已经接着写了新内容。采用结果单独记一次撤销。
 *
 * 所以这里只出建议：先看字数变化、看它自己列了哪些改动，再决定用不用。
 *
 * ── 为什么还要跟 [current] 比一次 ──────────────────────────
 *
 * 一次请求十几秒到一分钟，用户在这期间接着往下写是常态。而结果对应的是
 * 提交那一刻的稿子 —— 闷头采用会把中间写的那几段抹掉。比出来不一样就直说。
 */
@Composable
internal fun ArticleAiDialog(
    state: AiController.PolishState?,
    current: String,
    onStart: (String) -> Unit,
    onApply: (String, String) -> Unit,
    onStop: () -> Unit,
    otherRunning: Boolean,
    onDismiss: () -> Unit,
) {
    var mode by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf("proof") }
    val busy = state?.busy == true
    val result = state?.result
    val original = state?.original ?: ""
    val stale = result != null && original != current

    /*
     * diff 在本地算，不问模型。
     *
     * 模型给的是它「觉得自己改了什么」，经常和实际情况对不上（摘片段时裁字、
     * 漏报、这次五处下次三处）。而原文和改后全文都在手上，自己对齐是确定性的，
     * 还能算出「其余 N 句一字未动」——那句才是用户真正想要的保证。
     */
    var diffResult by remember(original, result) {
        mutableStateOf<com.whitemoon319.ocvault.ui.text.DiffResult?>(null)
    }
    LaunchedEffect(original, result) {
        if (result != null) diffResult = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
            diffText(original, result.text)
        }
    }
    val diff = diffResult

    var confirming by remember(state, current) { mutableStateOf(false) }
    if (confirming && result != null && stale) {
        OcDialog(
            onDismissRequest = { confirming = false },
            title = { Text(tr(R.string.art_ai_overwrite)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                    Text(tr(R.string.art_ai_stale), color = MaterialTheme.colorScheme.error)
                    androidx.compose.foundation.text.selection.SelectionContainer { Text(result.text) }
                }
            },
            confirmButton = {
                TextButton(tr(R.string.art_ai_replace), onClick = { onApply(current, result.text) })
            },
            dismissButton = {
                TextButton(tr(R.string.label_cancel), onClick = { confirming = false })
            },
        )
        return
    }
    OcDialog(
        onDismissRequest = onDismiss,
        title = { Text(tr(R.string.art_ai_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                when {
                    otherRunning -> Text(tr(R.string.hint_polish_running))
                    busy -> Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                        Spacer(Modifier.size(Spacing.snug))
                        Text(
                            tr(R.string.art_ai_running),
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }

                    result != null -> {
                        Text(
                            tr(R.string.art_ai_chars, original.length, result.text.length),
                            style = MaterialTheme.typography.labelLarge,
                        )
                        if (stale) {
                            Text(
                                tr(R.string.art_ai_stale),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error,
                            )
                        }
                        HorizontalDivider(color = MaterialTheme.colorScheme.surfaceVariant)
                        when {
                            diff == null -> CircularProgressIndicator(Modifier.size(18.dp))
                            diff.isIdentical -> Text(
                                tr(R.string.art_ai_no_notes),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )

                            else -> {
                                Text(
                                    tr(R.string.art_ai_notes, diff.changed, diff.sameSentences),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                                /*
                                 * 单处改动超过 400 字就不列了。
                                 *
                                 * 那通常意味着模型整篇重写了（或者 LCS 退化成了
                                 * 整篇一处），把 3000 字塞进对话框没法看，也不
                                 * 比直接读全文方便。说清楚，让人采用后自己看。
                                 */
                                val bulk = diff.changes.any {
                                    it.before.sumOf { s -> s.length } +
                                        it.after.sumOf { s -> s.length } > 400
                                }
                                if (bulk) {
                                    Text(
                                        tr(R.string.art_ai_bulk),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.outline,
                                    )
                                } else {
                                    LazyColumn(Modifier.heightIn(max = 260.dp)) {
                                        items(diff.changes) { h ->
                                            Column(Modifier.padding(vertical = Spacing.xs)) {
                                                val before = h.before.joinToString("").trim()
                                                val after = h.after.joinToString("").trim()
                                                if (before.isNotBlank()) {
                                                    Text(
                                                        before,
                                                        style = MaterialTheme.typography.bodySmall,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    )
                                                }
                                                if (after.isNotBlank()) {
                                                    Text(
                                                        after,
                                                        style = MaterialTheme.typography.bodySmall,
                                                        color = MaterialTheme.colorScheme.primary,
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    state?.error != null -> Text(
                        state.error,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.error,
                    )

                    else -> {
                        OcFilterChip(
                            selected = mode == "proof",
                            onClick = { mode = "proof" },
                            label = { Text(tr(R.string.art_ai_proof)) },
                        )
                        Text(
                            tr(R.string.art_ai_proof_hint),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.size(Spacing.xs))
                        OcFilterChip(
                            selected = mode == "polish",
                            onClick = { mode = "polish" },
                            label = { Text(tr(R.string.art_ai_polish)) },
                        )
                        Text(
                            tr(R.string.art_ai_polish_hint),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.size(Spacing.xs))
                        Text(
                            tr(R.string.art_ai_limit),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.outline,
                        )
                    }
                }
            }
        },
        confirmButton = {
            when {
                otherRunning -> Unit
                busy -> TextButton(tr(R.string.rp_stop), onClick = onStop)
                result != null -> TextButton(tr(R.string.art_ai_apply), onClick = {
                    if (stale) confirming = true else onApply(original, result.text)
                })
                state?.error != null -> Unit
                else -> TextButton(tr(R.string.art_ai_start), onClick = { onStart(mode) })
            }
        },
        dismissButton = {
            TextButton(tr(if (busy) R.string.art_ai_background else R.string.ed_close), onClick = onDismiss)
        },
    )
}
