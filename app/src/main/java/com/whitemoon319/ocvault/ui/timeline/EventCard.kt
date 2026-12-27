package com.whitemoon319.ocvault.ui.timeline

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.whitemoon319.ocvault.R
import com.whitemoon319.ocvault.data.model.Article
import com.whitemoon319.ocvault.data.model.DayIndex
import com.whitemoon319.ocvault.data.model.Era
import com.whitemoon319.ocvault.data.model.EventPeriod
import com.whitemoon319.ocvault.data.model.Oc
import com.whitemoon319.ocvault.data.model.Progress
import com.whitemoon319.ocvault.data.model.TimelineEvent
import com.whitemoon319.ocvault.data.model.TimelineMath
import com.whitemoon319.ocvault.data.model.WorldEntry
import com.whitemoon319.ocvault.data.model.WorldSection
import com.whitemoon319.ocvault.data.model.pathIn
import com.whitemoon319.ocvault.data.roleplay.actorLabels
import com.whitemoon319.ocvault.ui.design.Actions
import com.whitemoon319.ocvault.ui.design.HorizontalDivider
import com.whitemoon319.ocvault.ui.design.Text
import com.whitemoon319.ocvault.ui.design.TextButton
import com.whitemoon319.ocvault.ui.text.tr
import com.whitemoon319.ocvault.ui.theme.Spacing

@Composable
internal fun EventCard(
    display: ReignDisplay,
    period: EventPeriod?,
    progress: Progress? = null,
    event: TimelineEvent,
    prev: TimelineEvent?,
    index: DayIndex,
    events: List<TimelineEvent>,
    eras: List<Era>,
    articles: List<Article>,
    project: com.whitemoon319.ocvault.data.model.Project?,
    onWrite: (TimelineEvent) -> Unit,
    onOpenArticle: (String) -> Unit,
    hubIndex: com.whitemoon319.ocvault.ui.world.WorldBacklinkIndex,
    onHub: (String) -> Unit,
    ocById: Map<String, Oc>,
    worldById: Map<String, WorldEntry>,
    onPoint: () -> Unit,
    onTrial: () -> Unit,
    onEdit: () -> Unit,
) {
    /*
     * 这一刻相对「它之前」的变化。
     *
     * 这是整个页面的重点：用户不该在这里填任何东西，而应该一眼看出
     * 「谁变了、变成什么」。原始数据在角色页 / 世界页按时间点录入。
     */
    val prior = remember(index, event) { index.boundary(event.stamp, event.id, before = true) }
    val changes = remember(event, events, eras, prior) {
        TimelineMath.changesBefore(eras, events, event, prior)
            /* `_free` 是没有归属的自由补充（老数据），它不对应任何条目，不参与摘要 */
            .filter { it.targetId != "_free" }
    }
    val gap = remember(event, prev, eras) {
        if (prev == null) null else TimelineMath.yearsBetween(eras, prev.stamp, event.stamp)
    }
    val ink = MaterialTheme.colorScheme.primary
    val line = MaterialTheme.colorScheme.outlineVariant
    val dim = MaterialTheme.colorScheme.onSurfaceVariant

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(IntrinsicSize.Min)
            .clickable { onEdit() },
    ) {
        /*
         * 轴上的一段：竖线 + 节点。
         *
         * 每张卡各画自己那一段，相邻卡片的线段首尾相接 —— 比在页面级画一条
         * 定高的长线省事，也不会因为列表项高度不同而断掉。
         */
        Canvas(Modifier.width(26.dp).fillMaxHeight()) {
            val cx = size.width / 2f
            drawLine(
                color = line,
                start = Offset(cx, 0f),
                end = Offset(cx, size.height),
                strokeWidth = 2f * density,
            )
            drawCircle(color = ink, radius = 5f * density, center = Offset(cx, 14f * density))
        }
        Column(
            Modifier
                .weight(1f)
                .padding(start = Spacing.xs, top = 2.dp, bottom = Spacing.snug),
        ) {
            if (gap != null && gap > 0) {
                Text(
                    tr(R.string.tl_gap, gap),
                    style = MaterialTheme.typography.labelSmall,
                    color = dim,
                )
                Spacer(Modifier.height(2.dp))
            }
            Text(
                stampText(eras, event.stamp),
                style = MaterialTheme.typography.labelMedium,
                color = ink,
            )
            EventReigns(display, event.stamp)
            if (progress != null) Text(tr(when (progress) {
                Progress.Active -> R.string.period_match
                Progress.Uncertain -> R.string.period_uncertain
                else -> R.string.period_review
            }), style = MaterialTheme.typography.titleSmall)
            if (period != null) PeriodSummary(eras, period)
            if (event.title.isNotBlank()) {
                Spacer(Modifier.height(2.dp))
                Text(
                    event.title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                )
            }
            /*
             * 谁干了什么。
             *
             * 和下面的「谁变了」并列：上面是动作（这几个人做了这件事），
             * 下面是状态（这几个字段从旧值变成新值）。两件事都记，不互相替代。
             */
            if (event.actorIds.isNotEmpty() || event.action.isNotBlank()) {
                Spacer(Modifier.height(2.dp))
                val who = remember(index, event, ocById, events) { index.actorLabels(event, ocById, events) }
                Text(
                    buildString {
                        if (who.isNotEmpty()) append(who.joinToString("、"))
                        if (event.action.isNotBlank()) {
                            if (who.isNotEmpty()) append(" · ")
                            append(event.action)
                        }
                    },
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.Medium,
                )
            }
            /*
             * 因果：这一件事是什么引起的。
             *
             * 只写名字不画箭头 —— 时间轴上事件本来就是一条线，再加因果箭头，
             * 三五个事件就成蜘蛛网了。
             */
            if (event.causeIds.isNotEmpty()) {
                val causeNames = event.causeIds.mapNotNull { id ->
                    events.firstOrNull { it.id == id }?.let { c ->
                        c.title.ifBlank { TimelineMath.timelineStampLabel(eras, c.stamp) }
                    }
                }
                if (causeNames.isNotEmpty()) {
                    Spacer(Modifier.height(2.dp))
                    Text(
                        tr(R.string.tl_cause_of, causeNames.joinToString("、")),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.outline,
                    )
                }
            }
            changes.take(8).forEach { ch ->
                val who = ocById[ch.targetId]?.name?.ifBlank { null }
                    ?: worldById[ch.targetId]?.title?.ifBlank { null }
                    ?: tr(R.string.ed_untitled)
                val label = when {
                    ch.key == "name" -> tr(R.string.tl_ch_name)
                    ch.key == "subtitle" -> tr(R.string.tl_ch_subtitle)
                    ch.key == "role" -> tr(R.string.tl_ch_role)
                    ch.key == "title" -> tr(R.string.tl_ch_title)
                    ch.key == "content" -> tr(R.string.tl_ch_content)
                    ch.key == "category" -> tr(R.string.tl_ch_category)
                    ch.key.startsWith(WorldSection.PREFIX) -> worldById[ch.targetId]?.sections
                        ?.firstOrNull { it.key == ch.key }?.title ?: tr(R.string.tl_ch_removed)
                    ch.key.startsWith("f:") ->
                        ocById[ch.targetId]?.fields
                            ?.firstOrNull { "f:" + it.id == ch.key }?.name
                            ?: tr(R.string.tl_ch_field)
                    ch.key.startsWith("+") -> ch.key.removePrefix("+")
                    ch.key.startsWith("-") -> tr(R.string.tl_ch_removed)
                    else -> ch.key
                }
                val from = ch.from.take(24)
                val to = ch.to.take(24)
                Text(
                    if (from.isBlank()) {
                        tr(R.string.tl_ch_set, who, label, to)
                    } else {
                        tr(R.string.tl_ch_from_to, who, label, from, to)
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = dim,
                )
            }
            if (changes.size > 8) {
                Text(
                    tr(R.string.tl_ch_more, changes.size - 8),
                    style = MaterialTheme.typography.labelSmall,
                    color = dim,
                )
            }
            if (event.note.isNotBlank()) {
                Spacer(Modifier.height(3.dp))
                Text(
                    event.note,
                    style = MaterialTheme.typography.bodySmall,
                    color = dim,
                )
            }
            /*
             * 这一刻的文章：只给标题和涉及的角色。
             *
             * 不放正文摘要 —— 时间轴是「看全局」的地方，把正文塞进来会让每张
             * 事件卡拉成三屏，一眼扫不出这条线上发生过什么。
             */
            Column(Modifier.padding(top = Spacing.sm), verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                com.whitemoon319.ocvault.ui.world.BacklinkRows(hubIndex, event.id, event.stamp,
                    event.overrides.keys.toList() + articles.flatMap { it.linkedWorldIds }, onHub)
                Actions {
                    TextButton(tr(R.string.point_title), onClick = onPoint)
                    TextButton(tr(R.string.rev_try), onClick = onTrial)
                    TextButton(tr(R.string.chapter_write_event), onClick = { onWrite(event) })
                    val pair = event.actorIds.distinct().filter { it in ocById }
                    if (project != null && pair.size == 2) TextButton(tr(R.string.bond_log), {
                        onHub(com.whitemoon319.ocvault.ui.relation.pairRoute(project.id, pair[0], pair[1], event.stamp))
                    })
                    if (project != null) TextButton(tr(R.string.gp_new), {
                        onHub(com.whitemoon319.ocvault.ui.roleplay.groupRoute(project.id, event.id,
                            date = event.stamp, point = event.id.takeIf { index.groups(event.stamp) != null }))
                    })
                }
            }
            if (articles.isNotEmpty()) {
                HorizontalDivider(
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    modifier = Modifier.padding(vertical = Spacing.tight),
                )
                articles.forEach { a ->
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .clickable { onOpenArticle(a.id) }
                            .padding(vertical = Spacing.xs),
                    ) {
                        Text(
                            listOf(a.pathIn(project), a.title.ifBlank { tr(R.string.art_untitled) })
                                .filter { it.isNotBlank() }.joinToString(" › "),
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        val names = a.linkedOcIds.mapNotNull { ocById[it]?.name?.ifBlank { null } }
                        if (names.isNotEmpty()) {
                            Text(
                                names.joinToString("、"),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                    }
                }
            }
        }
    }
}
