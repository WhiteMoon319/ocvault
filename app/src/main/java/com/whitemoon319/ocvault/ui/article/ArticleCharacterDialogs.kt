package com.whitemoon319.ocvault.ui.article
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import com.whitemoon319.ocvault.ui.design.OcDialog
import com.whitemoon319.ocvault.ui.design.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import com.whitemoon319.ocvault.ui.design.TextField
import com.whitemoon319.ocvault.ui.design.Text
import com.whitemoon319.ocvault.ui.design.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.whitemoon319.ocvault.R
import com.whitemoon319.ocvault.ui.theme.Spacing
import com.whitemoon319.ocvault.data.model.Article
import com.whitemoon319.ocvault.data.model.Era
import com.whitemoon319.ocvault.data.model.Oc
import com.whitemoon319.ocvault.data.model.TimelineMath
import com.whitemoon319.ocvault.data.model.WorldEntry
import com.whitemoon319.ocvault.ui.text.tr

/** 挑一个角色插进正文。插的是 `@名字`，落在光标处 */
@Composable
internal fun MentionDialog(
    ocs: List<Oc>,
    onDismiss: () -> Unit,
    onPick: (Oc) -> Unit,
) {
    var q by remember { mutableStateOf("") }
    val hits = remember(q, ocs) {
        val base = if (q.isBlank()) ocs
        else ocs.filter { it.name.contains(q, true) || it.subtitle.contains(q, true) }
        base.sortedBy { it.name }.take(60)
    }
    OcDialog(
        onDismissRequest = onDismiss,
        title = { Text(tr(R.string.art_mention_title)) },
        text = {
            Column {
                TextField(
                    value = q,
                    onValueChange = { q = it },
                    label = tr(R.string.art_mention_search),

                    useLabelAsPlaceholder = true,
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(Spacing.sm))
                if (hits.isEmpty()) {
                    Text(
                        tr(R.string.art_mention_none),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    LazyColumn(Modifier.heightIn(max = 280.dp)) {
                        items(hits, key = { it.id }) { oc ->
                            Column(
                                Modifier
                                    .fillMaxWidth()
                                    .clickable(enabled = oc.name.isNotBlank()) { onPick(oc) }
                                    .padding(vertical = Spacing.sm),
                            ) {
                                Text(
                                    oc.name.ifBlank { tr(R.string.art_untitled) },
                                    style = MaterialTheme.typography.bodyMedium,
                                )
                                if (oc.subtitle.isNotBlank()) {
                                    Text(
                                        oc.subtitle,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(tr(R.string.cancel), onClick = onDismiss)
        },
    )
}

/**
 * 本篇涉及的设定速查。
 *
 * ── 为什么不是「正文里悬停看卡片」 ──────────────────────────
 * 那个形态在移动端做不了：正文是 BasicTextField，它不支持点击文本内的某个词。
 * 要做得换成自绘文本或富文本，等于推翻「一条记录一篇正文」的存储基础 ——
 * 而那套基础（可 diff、可同步、可回滚）比一个悬浮卡值钱得多。
 *
 * 退一步的做法：把本篇关联的角色和世界列出来，点一下跳过去。
 * 「写作时忘了设定」这个痛点是真的，但解法不必是富文本。
 */
@Composable
internal fun CastDialog(
    article: Article,
    ocs: List<Oc>,
    worlds: List<WorldEntry>,
    eras: List<Era>,
    onOpenOc: (String) -> Unit,
    backlinks: @Composable () -> Unit = {},
    onDismiss: () -> Unit,
) {
    val cast = remember(article.linkedOcIds, ocs) {
        article.linkedOcIds.mapNotNull { id -> ocs.firstOrNull { it.id == id } }
    }
    val places = remember(article.linkedWorldIds, worlds) {
        article.linkedWorldIds.mapNotNull { id -> worlds.firstOrNull { it.id == id } }
    }
    /* 文章挂了时刻，年龄按那一刻算 —— 不然 618 年这一篇会显示他今天的岁数 */
    val atLabel = article.stamp?.let { TimelineMath.timelineStampLabel(eras, it) }

    OcDialog(
        onDismissRequest = onDismiss,
        title = { Text(tr(R.string.art_cast_title)) },
        text = {
            Column(
                Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState()),
            ) {
                if (atLabel != null) {
                    Text(
                        tr(R.string.art_cast_at, atLabel),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    Spacer(Modifier.height(Spacing.tight))
                }
                backlinks()
                if (cast.isEmpty() && places.isEmpty()) {
                    Text(
                        tr(R.string.art_cast_empty),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    cast.forEach { oc ->
                        val age = article.stamp?.let {
                            TimelineMath.ageAt(eras, oc.birth, oc.death, it)
                        }
                        Column(
                            Modifier
                                .fillMaxWidth()
                                .clickable {
                                    onOpenOc(oc.id)
                                    onDismiss()
                                }
                                .padding(vertical = Spacing.sm),
                        ) {
                            Text(
                                oc.name.ifBlank { tr(R.string.ed_untitled) },
                                style = MaterialTheme.typography.bodyMedium,
                            )
                            val bits = listOfNotNull(
                                oc.subtitle.takeIf { it.isNotBlank() },
                                age?.let { tr(R.string.art_cast_age, it) },
                            )
                            if (bits.isNotEmpty()) {
                                Text(
                                    bits.joinToString(" · "),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                    if (places.isNotEmpty()) {
                        HorizontalDivider(color = MaterialTheme.colorScheme.surfaceVariant)
                        Spacer(Modifier.height(Spacing.tight))
                        Text(
                            tr(R.string.art_cast_worlds),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        places.forEach { w ->
                            Text(
                                w.title.ifBlank { tr(R.string.ed_untitled) } +
                                    w.category.takeIf { it.isNotBlank() }
                                        ?.let { c -> "（$c）" }.orEmpty(),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(vertical = Spacing.xs),
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(tr(R.string.label_close), onClick = onDismiss)
        },
    )
}
