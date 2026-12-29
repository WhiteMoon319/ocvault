package com.whitemoon319.ocvault.ui.timeline

import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import com.whitemoon319.ocvault.ui.folio.Glyph
import com.whitemoon319.ocvault.ui.folio.Mark
import com.whitemoon319.ocvault.ui.folio.panel
import com.whitemoon319.ocvault.ui.design.OcDropdownMenu
import com.whitemoon319.ocvault.ui.design.OcDropdownMenuItem
import androidx.compose.foundation.clickable
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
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
import com.whitemoon319.ocvault.data.roleplay.eventCast
import com.whitemoon319.ocvault.data.time.ProjectLine
import com.whitemoon319.ocvault.ui.design.HorizontalDivider
import com.whitemoon319.ocvault.ui.design.Text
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
    onEdit: (() -> Unit)?,
    onFork: ((TimelineEvent) -> Unit)? = null,
    onStudio: ((TimelineEvent) -> Unit)? = null,
    active: ProjectLine? = null,
) {
    /*
     * 这一刻相对「它之前」的变化。
     *
     * 这是整个页面的重点：用户不该在这里填任何东西，而应该一眼看出
     * 「谁变了、变成什么」。原始数据在角色页 / 世界页按时间点录入。
     */
    val prior = remember(index, event) { index.boundary(event.stamp, event.id, before = true) }
    val history = index.orderedEvents
    val restricted = active?.base != null || !active?.clips.isNullOrEmpty()
    val cast = remember(index, event, ocById, active) { index.eventCast(event, ocById, history, active) }
    val changes = remember(event, history, eras, prior) {
        TimelineMath.changesBefore(eras, history, event, prior)
            /* `_free` 是没有归属的自由补充（老数据），它不对应任何条目，不参与摘要 */
            .filter { it.targetId != "_free" }
    }
    val gap = remember(event, prev, eras) {
        if (prev == null) null else TimelineMath.yearsBetween(eras, prev.stamp, event.stamp)
    }
    val ink = MaterialTheme.colorScheme.primary
    val line = MaterialTheme.colorScheme.outlineVariant
    val dim = MaterialTheme.colorScheme.onSurfaceVariant

    val sampleDate = project?.id?.startsWith("folio-demo-") == true && event.note.isNotBlank()
    var menu by remember(event.id) { mutableStateOf(false) }
    // Use the measured height. IntrinsicSize.Min can clip the last action after wrapping.
    Box(Modifier.testTag("event-${event.id}").fillMaxWidth().drawBehind {
        val x = 11.dp.toPx()
        drawLine(line, Offset(x, 0f), Offset(x, size.height), 1.3.dp.toPx())
        val center = Offset(x, 19.dp.toPx())
        drawCircle(ink, 4.5.dp.toPx(), center)
        if (onEdit == null) drawCircle(dim, 2.4.dp.toPx(), center)
    }.then(if (onEdit == null) Modifier else Modifier.clickable(onClick = onEdit))) {
        Column(Modifier.fillMaxWidth().padding(start = 26.dp, bottom = 10.dp).panel()
            .padding(horizontal = 10.dp, vertical = 10.dp)) {
            if (gap != null && gap > 0) {
                Text(
                    tr(R.string.tl_gap, gap),
                    style = MaterialTheme.typography.labelSmall,
                    color = dim,
                )
                Spacer(Modifier.height(2.dp))
            }
            Text(
                if (sampleDate) event.note else stampText(eras, event.stamp),
                style = MaterialTheme.typography.labelMedium,
                color = ink,
            )
            if (restricted) Text(tr(when {
                active.base == null -> R.string.mt_cut_original
                active.independent -> R.string.lines_independent_event
                event !in active.added -> R.string.folio_inherited
                else -> R.string.lines_added
            }), style = MaterialTheme.typography.labelSmall, color = dim)
            else EventReigns(display, event.stamp)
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
                val who = index.actorLabels(event, cast)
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
                    history.firstOrNull { it.id == id }?.let { c ->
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
                val who = cast[ch.targetId]?.name?.ifBlank { null }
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
            if (!sampleDate && event.note.isNotBlank()) {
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
            if (!restricted) com.whitemoon319.ocvault.ui.world.BacklinkRows(hubIndex, event.id, event.stamp,
                event.overrides.keys.toList() + articles.flatMap { it.linkedWorldIds }, onHub)
            if (!restricted || onStudio != null) {
                val controls = LocalTimelineControls.current ?: LocalDensity.current
                CompositionLocalProvider(LocalDensity provides controls) {
                    FlowRow(Modifier.fillMaxWidth().padding(top = 5.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        @Composable fun action(label: Int, tag: String, glyph: Glyph, click: () -> Unit) {
                            Row(Modifier.testTag(tag).clickable(onClick = click).heightIn(min = 42.dp),
                                verticalAlignment = Alignment.CenterVertically) {
                                Mark(glyph, 15.dp, dim)
                                Text(tr(label), Modifier.padding(start = 4.dp), dim, style = MaterialTheme.typography.labelLarge)
                            }
                        }
                        if (onFork != null) action(R.string.leaf_fork, "fork-${event.id}", Glyph.Branch) { onFork(event) }
                        if (!restricted) {
                            action(R.string.point_title, "point-${event.id}", Glyph.Time, onPoint)
                            Box {
                                action(R.string.leaf_event, "event-menu-${event.id}", Glyph.Tools) { menu = true }
                                OcDropdownMenu(menu, { menu = false }) {
                                    @Composable fun option(label: Int, execute: () -> Unit) {
                                        OcDropdownMenuItem(text = { Text(tr(label)) }, onClick = { menu = false; execute() })
                                    }
                                    option(R.string.chapter_write_event) { onWrite(event) }
                                    option(R.string.rev_try, onTrial)
                                    if (onStudio != null) option(R.string.mt_home) { onStudio(event) }
                                    val pair = event.actorIds.distinct().filter { it in ocById }
                                    if (project != null && pair.size == 2) option(R.string.bond_log) {
                                        onHub(com.whitemoon319.ocvault.ui.relation.pairRoute(project.id, pair[0], pair[1], event.stamp))
                                    }
                                    if (project != null) option(R.string.gp_new) {
                                        onHub(com.whitemoon319.ocvault.ui.roleplay.groupRoute(project.id, event.id,
                                            date = event.stamp, point = event.id.takeIf { index.groups(event.stamp) != null }))
                                    }
                                }
                            }
                        } else if (onStudio != null) action(R.string.mt_home, "studio-${event.id}", Glyph.Branch) { onStudio(event) }
                    }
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
