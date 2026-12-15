package com.whitemoon319.ocvault.ui.article
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import com.whitemoon319.ocvault.ui.design.OcTextButtonEx
import com.whitemoon319.ocvault.ui.design.OcDialog
import com.whitemoon319.ocvault.ui.design.OcAssistChip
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import com.whitemoon319.ocvault.ui.design.OcFilterChip
import com.whitemoon319.ocvault.ui.design.Switch
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.horizontalScroll
import com.whitemoon319.ocvault.R
import com.whitemoon319.ocvault.ui.theme.Spacing
import com.whitemoon319.ocvault.data.model.Article
import com.whitemoon319.ocvault.data.model.inlineTagsOf
import com.whitemoon319.ocvault.data.model.WorldEntry
import com.whitemoon319.ocvault.ui.text.tr

/** 仅编辑标签、分类、排版和世界条目。 */
@Composable
internal fun ArticleInfoDialog(
    article: Article,
    cats: List<String>,
    indent: Boolean,
    fontScale: Int,
    onLayout: (Boolean, Int) -> Unit,
    onDismiss: () -> Unit,
    onChange: (Article) -> Unit,
    onDuplicate: () -> Unit,
    worlds: List<WorldEntry>,
) {
    var category by remember(article.id) { mutableStateOf(article.category) }
    /*
     * 关联的世界条目。和角色不同，这里不自动扫正文。
     *
     * 角色名通常两三个字以上、而且作者会用 @ 显式提及；世界条目的名字经常
     * 是「唐」「长安」这种一两个字，正文里随便出现就自动挂上 —— 一篇写长安
     * 的文章会被挂上十几条，那不是关联，是噪音。
     */
    var worldIds by remember(article.id) { mutableStateOf(article.linkedWorldIds) }
    /* 标签：输入框里的临时值和已确认的列表分开存，避免「边打边存」 */
    var tags by remember(article.id) { mutableStateOf(article.tags) }
    var tagInput by remember { mutableStateOf("") }
    /* 正文里写的 #标签：只读，不存库（理由见 Tags.kt） */
    val inline = remember(article.body) { inlineTagsOf(article.body) }
    OcDialog(
        onDismissRequest = onDismiss,
        title = { Text(tr(R.string.art_info)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                if (cats.isNotEmpty()) {
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(Spacing.tight),
                    ) {
                        cats.forEach { c ->
                            OcFilterChip(
                                selected = category.trim() == c,
                                onClick = { category = if (category.trim() == c) "" else c },
                                label = { Text(c) },
                            )
                        }
                    }
                }
                TextField(
                    value = category,
                    onValueChange = { category = it },
                    label = tr(R.string.art_category),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                /*
                 * ── 标签 ────────────────────────────────────────────────
                 *
                 * 和上面两个不一样：作品和分类是「这篇在哪儿」，标签是
                 * 「这篇里有什么」。后者天然是多值的，而且跨卷跨分类。
                 *
                 * 输入时 `#` 会被吃掉 —— 作者习惯打 #唐，存进去的应该是「唐」，
                 * 否则筛选时 `#唐` 和 `唐` 会变成两个标签。
                 */
                Text(
                    tr(R.string.art_tags),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                )
                /*
                 * 正文里写的 #标签 单独列一行、不可点。
                 *
                 * 它们不存进 tags（存了删不掉），所以这里只能看不能删 ——
                 * 要改就去正文改那几个字。不说清楚的话，用户会以为这里是坏的。
                 */
                if (inline.isNotEmpty()) {
                    Text(
                        tr(R.string.art_tags_inline, inline.joinToString(" ") { "#$it" }),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.outline,
                    )
                }
                if (tags.isNotEmpty()) {
                    Column {
                        tags.forEach { t ->
                            OcAssistChip(
                                onClick = { tags = tags - t },
                                label = { Text("$t ×") },
                                modifier = Modifier.padding(end = Spacing.sm, bottom = Spacing.xs),
                            )
                        }
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    TextField(
                        value = tagInput,
                        onValueChange = { tagInput = it },
                        label = tr(R.string.art_tag_hint),

                        useLabelAsPlaceholder = true,
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(tr(R.string.art_tag_add), enabled = tagInput.isNotBlank(),
                        onClick = {
                            val t = tagInput.trim().trimStart('#').trim()
                            if (t.isNotBlank() && t !in tags) tags = tags + t
                            tagInput = ""
                        },)
                }
                /* ── 排版（全局，点了就生效，不等确定） ── */
                HorizontalDivider(color = MaterialTheme.colorScheme.surfaceVariant)
                Text(
                    tr(R.string.art_layout),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        tr(R.string.art_indent),
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.weight(1f),
                    )
                    Switch(checked = indent, onCheckedChange = { onLayout(it, fontScale) })
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
                ) {
                    Text(
                        tr(R.string.art_font),
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.weight(1f),
                    )
                    listOf(
                        R.string.art_font_small,
                        R.string.art_font_mid,
                        R.string.art_font_large,
                    ).forEachIndexed { i, res ->
                        OcFilterChip(
                            selected = fontScale == i,
                            onClick = { onLayout(indent, i) },
                            label = { Text(tr(res)) },
                        )
                    }
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.surfaceVariant)

                if (worlds.isNotEmpty()) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.surfaceVariant)
                    Text(
                        tr(R.string.art_worlds),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    /* 勾选式而不是搜索式：世界条目通常十几个，一屏就摆得下 */
                    worlds.forEach { w ->
                        val on = w.id in worldIds
                        OcAssistChip(
                            onClick = {
                                worldIds = if (on) worldIds - w.id else worldIds + w.id
                            },
                            label = {
                                Text(
                                    w.title.ifBlank { tr(R.string.ed_untitled) } +
                                        if (on) " ✓" else ""
                                )
                            },
                            modifier = Modifier.padding(end = Spacing.sm, bottom = Spacing.xs),
                        )
                    }
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.surfaceVariant)
                OcTextButtonEx(tr(R.string.art_copy), onClick = onDuplicate)
            }
        },
        confirmButton = {
            TextButton(tr(R.string.ans_save), onClick = {
                onChange(
                    article.copy(
                        category = category.trim(),
                        tags = tags,
                        linkedWorldIds = worldIds,
                    )
                )
                onDismiss()
            })
        },
        dismissButton = {
            TextButton(tr(R.string.cancel), onClick = onDismiss)
        },
    )
}
