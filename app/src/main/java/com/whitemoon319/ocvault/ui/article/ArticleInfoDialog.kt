package com.whitemoon319.ocvault.ui.article
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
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
import com.whitemoon319.ocvault.ui.design.OcTextButtonEx
import com.whitemoon319.ocvault.data.model.Article
import com.whitemoon319.ocvault.data.model.inlineTagsOf
import com.whitemoon319.ocvault.data.model.Era
import com.whitemoon319.ocvault.data.model.Oc
import com.whitemoon319.ocvault.data.model.Stamp
import com.whitemoon319.ocvault.data.model.TimelineEvent
import com.whitemoon319.ocvault.data.model.TimelineMath
import com.whitemoon319.ocvault.data.model.WorldEntry
import com.whitemoon319.ocvault.ui.text.tr

/** 作品 / 分类 / 已关联的角色。写作时看不见，需要时点顶栏那个 ⓘ */
@Composable
internal fun ArticleInfoDialog(
    article: Article,
    ocs: List<Oc>,
    books: List<String>,
    cats: List<String>,
    indent: Boolean,
    fontScale: Int,
    onLayout: (Boolean, Int) -> Unit,
    onDismiss: () -> Unit,
    onChange: (Article) -> Unit,
    onDuplicate: () -> Unit,
    onUnlink: (Oc) -> Unit,
    eras: List<Era>,
    events: List<TimelineEvent>,
    worlds: List<WorldEntry>,
) {
    var stamp by remember(article.id) { mutableStateOf(article.stamp) }
    var book by remember(article.id) { mutableStateOf(article.book) }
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
    var showMoment by remember { mutableStateOf(false) }
    /* 保留整个 Oc 而不是只留名字：解除关联时要拿 id */
    val linkedOcs = remember(article.linkedOcIds, ocs) {
        article.linkedOcIds.mapNotNull { lid -> ocs.firstOrNull { it.id == lid } }
    }
    OcDialog(
        onDismissRequest = onDismiss,
        title = { Text(tr(R.string.art_info)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                /*
                 * 从属：能点就别让人手打。
                 *
                 * 作品名和分类都是自由文本，写第二篇时手打「唐」很可能打成「唐朝」，
                 * 于是列表里多出一个只有一个成员的分组。已有的值直接摆成 chips，
                 * 想新建还是往下那个输入框。
                 */
                if (books.isNotEmpty()) {
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(Spacing.tight),
                    ) {
                        books.forEach { b ->
                            OcFilterChip(
                                selected = book.trim() == b,
                                onClick = { book = if (book.trim() == b) "" else b },
                                label = { Text(b) },
                            )
                        }
                    }
                }
                TextField(
                    value = book,
                    onValueChange = { book = it },
                    label = tr(R.string.art_book),
                    useLabelAsPlaceholder = true,
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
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

                if (linkedOcs.isNotEmpty()) {
                    Text(
                        tr(R.string.art_linked_n, linkedOcs.size),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    /*
                     * 可点 = 可以取消引用。
                     *
                     * 关联原来只能加不能减：正文里删掉「@李世民」之后，linkedOcIds
                     * 里那条还在（保存时取并集，为的是角色改名后靠 id 不断链），
                     * 角色页于是继续显示「他被写进这篇」。
                     *
                     * 取消不能只是删 id —— 下次保存扫描正文又会加回来。真正的
                     * 「取消引用」是把正文里的 @ 也去掉，这样扫描才扫不到。
                     */
                    Column {
                        linkedOcs.forEach { oc ->
                            OcAssistChip(
                                onClick = { onUnlink(oc) },
                                label = {
                                    Text(oc.name.ifBlank { tr(R.string.ed_untitled) } + " ×")
                                },
                                modifier = Modifier.padding(end = Spacing.sm, bottom = Spacing.xs),
                            )
                        }
                    }
                    Text(
                        tr(R.string.art_unlink_hint),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.outline,
                    )
                }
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
                /*
                 * 挂到时间轴。
                 *
                 * ── 为什么选「事件」而不是自由挑年月日 ──────────────────
                 *
                 * `Article.stamp` 是 Stamp（年月日），但时间轴上显示文章靠的是
                 * 「和某个事件的 stamp 相等」。让用户自由填日期，很容易填出一个
                 * 轴上根本不存在的事件点 —— 那篇文章就永远不出现了，而且看不
                 * 出哪里错。
                 *
                 * 所以候选列表直接给事件：选中的是那个事件的 stamp，天然对得上。
                 */
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        tr(R.string.art_moment),
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.weight(1f),
                    )
                    OcTextButtonEx(stamp?.let { TimelineMath.timelineStampLabel(eras, it) }
                                ?: tr(R.string.art_moment_none), onClick = { showMoment = true })
                    if (stamp != null) {
                        OcTextButtonEx(tr(R.string.stamp_clear), onClick = { stamp = null }, contentColor = MaterialTheme.colorScheme.outline)
                    }
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.surfaceVariant)
                /*
                 * 另存为。
                 *
                 * 文章没有版本历史（自动保存会把库写爆），所以「改坏了」的
                 * 唯一退路就是提前留个副本。放在这里而不是顶栏：顶栏已经
                 * 挤了三个图标，而且这不是每天都会做的动作。
                 */
                OcTextButtonEx(tr(R.string.art_copy), onClick = onDuplicate)
            }
        },
        confirmButton = {
            TextButton(tr(R.string.ans_save), onClick = {
                onChange(
                    article.copy(
                        book = book.trim(),
                        category = category.trim(),
                        tags = tags,
                        linkedWorldIds = worldIds,
                        stamp = stamp,
                    )
                )
                onDismiss()
            })
        },
        dismissButton = {
            TextButton(tr(R.string.cancel), onClick = onDismiss)
        },
    )

    if (showMoment) {
        val ordered = remember(events, eras) { TimelineMath.sorted(eras, events) }
        OcDialog(
            onDismissRequest = { showMoment = false },
            title = { Text(tr(R.string.art_moment_pick)) },
            text = {
                if (ordered.isEmpty()) {
                    Text(
                        tr(R.string.art_moment_empty),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    LazyColumn(Modifier.heightIn(max = 360.dp)) {
                        items(ordered) { ev ->
                            Column(
                                Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        stamp = ev.stamp
                                        showMoment = false
                                    }
                                    .padding(vertical = Spacing.sm),
                            ) {
                                Text(
                                    ev.title.ifBlank { tr(R.string.art_moment_untitled) },
                                    style = MaterialTheme.typography.bodyMedium,
                                )
                                Text(
                                    TimelineMath.timelineStampLabel(eras, ev.stamp),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.outline,
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(tr(R.string.label_close), onClick = { showMoment = false })
            },
        )
    }
}
