package com.whitemoon319.ocvault.ui.time

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.whitemoon319.ocvault.R
import com.whitemoon319.ocvault.data.time.*
import com.whitemoon319.ocvault.ui.design.*
import com.whitemoon319.ocvault.ui.folio.Glyph
import com.whitemoon319.ocvault.ui.folio.Mark
import com.whitemoon319.ocvault.ui.text.tr

@Composable internal fun StudioCard(accent: Boolean = false, content: @Composable ColumnScope.() -> Unit) {
    val colors = MaterialTheme.colorScheme
    Surface(Modifier.fillMaxWidth(),RoundedCornerShape(if (LocalMiuixUi.current) 18.dp else 12.dp),
        color=if (accent) colors.primaryContainer else colors.surfaceContainerLow,
        contentColor=if (accent) colors.onPrimaryContainer else colors.onSurface) {
        Column(Modifier.fillMaxWidth().padding(14.dp),verticalArrangement=Arrangement.spacedBy(8.dp),content=content)
    }
}

@Composable internal fun StudioHeading(title: String, number: Int? = null) {
    val palette = MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth().padding(top=10.dp,bottom=2.dp).semantics(mergeDescendants=true) { heading() },
        verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(9.dp)) {
        if (number != null) Box(Modifier.sizeIn(minWidth=26.dp,minHeight=26.dp).background(palette.primaryContainer,CircleShape),
            contentAlignment=Alignment.Center) {
            Text(number.toString(),Modifier.padding(horizontal=6.dp,vertical=2.dp),palette.onPrimaryContainer,style=MaterialTheme.typography.labelLarge)
        }
        Text(title,Modifier.weight(1f,false),palette.primary,style=MaterialTheme.typography.titleSmall)
        HorizontalDivider(Modifier.weight(0.32f),color=palette.outlineVariant)
    }
}

@Composable internal fun StudioHeader(page: Desk, book: ProjectLines, point: Int, busy: Boolean, reviewing: Boolean = false, back: () -> Unit) {
    val palette = MaterialTheme.colorScheme
    val home = tr(R.string.mt_home)
    Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {
        if (page != Desk.Home) {
            Box(Modifier.size(48.dp).clip(CircleShape).background(palette.surfaceContainerLow)
                .testTag("desk-home").semantics { contentDescription=home }.clickable(enabled=!busy,role=Role.Button,onClick=back),
                contentAlignment=Alignment.Center) { Mark(Glyph.Back,22.dp,palette.primary) }
            Spacer(Modifier.width(12.dp))
        }
        Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(3.dp)) {
            Text(tr(if (reviewing) R.string.mt_round_summary else page.title),Modifier.semantics { heading() },style=MaterialTheme.typography.titleLarge,
                color=palette.onSurface,maxLines=2,overflow=TextOverflow.Ellipsis)
            if (page != Desk.Home) {
                val where = if (page in listOf(Desk.Clock,Desk.Overview,Desk.Cast))
                    tr(if (point < book.studio.end) R.string.mt_browse_node else R.string.mt_current_node,point) else book.active.kindLabel()
                Text(book.active.label()+" · "+where,color=palette.primary,style=MaterialTheme.typography.labelLarge,
                    maxLines=2,overflow=TextOverflow.Ellipsis)
            }
        }
    }
}

/** A decorative branching motif. The heading and event name carry all semantic information. */
@Composable private fun BranchDrawing() {
    val palette = MaterialTheme.colorScheme
    val line = palette.onPrimaryContainer
    val paper = palette.primaryContainer
    Canvas(Modifier.size(72.dp,58.dp)) {
        val w=size.width; val h=size.height
        val stroke=1.5.dp.toPx()
        val root=Offset(w*.11f,h*.68f)
        val split=Offset(w*.34f,root.y)
        drawLine(line.copy(alpha=.6f),root,Offset(w*.94f,root.y),stroke)
        for ((i,y) in listOf(.14f,.39f,.91f).withIndex()) {
            val end=Offset(w*(.92f-i*.09f),h*y)
            drawPath(Path().apply {
                moveTo(split.x,split.y)
                cubicTo(w*.56f,split.y,w*.46f,end.y,w*.72f,end.y)
                lineTo(end.x,end.y)
            },line.copy(alpha=if (i==0) .85f else .4f),style=Stroke(stroke))
            drawCircle(paper,3.2.dp.toPx(),end)
            drawCircle(line,3.2.dp.toPx(),end,style=Stroke(stroke))
        }
        drawCircle(line,3.5.dp.toPx(),root)
        drawCircle(line,4.dp.toPx(),split)
        drawCircle(paper,1.6.dp.toPx(),split)
    }
}

private val sections = listOf(
    R.string.mt_history to listOf(Desk.Clock,Desk.Reset,Desk.Moment,Desk.Lanes,Desk.Local),
    R.string.mt_between to listOf(Desk.Cast,Desk.Link,Desk.Cut,Desk.Cause,Desk.Overview),
    R.string.mt_writing to listOf(Desk.Scene,Desk.Chat,Desk.Direct,Desk.File),
)
private fun Desk.symbol() = when (this) {
    Desk.Clock -> Glyph.Time
    Desk.Reset -> Glyph.Branch
    Desk.Cast -> Glyph.Profile
    Desk.Moment -> Glyph.Eyes
    Desk.Overview,Desk.Link -> Glyph.Rel
    Desk.Lanes,Desk.Cut -> Glyph.Map
    Desk.Scene -> Glyph.Write
    Desk.Chat,Desk.Direct -> Glyph.Ai
    Desk.Cause -> Glyph.Next
    Desk.Local -> Glyph.Ink
    else -> Glyph.Leaf
}

@Composable internal fun StudioHome(book: ProjectLines, event: String?, date: String?, related: List<String>, open: (Desk) -> Unit) {
    val palette=MaterialTheme.colorScheme
    val line=book.active
    StudioCard(accent=true) {
        Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(10.dp)) {
            Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(5.dp)) {
                Text(tr(R.string.mt_edit_scope)+"  ·  "+line.kindLabel(),style=MaterialTheme.typography.labelMedium,color=palette.onPrimaryContainer)
                Text(line.label(),style=MaterialTheme.typography.titleLarge,color=palette.onPrimaryContainer)
            }
            BranchDrawing()
        }
        HorizontalDivider(color=palette.onPrimaryContainer.copy(alpha=.2f))
        Text(event ?: tr(R.string.mt_no_event),color=palette.onPrimaryContainer,style=MaterialTheme.typography.titleMedium)
        if (!date.isNullOrBlank()) Text(date,color=palette.onPrimaryContainer,style=MaterialTheme.typography.bodySmall)
        for (title in related.distinct()) Text(title,color=palette.onPrimaryContainer,style=MaterialTheme.typography.bodySmall)
    }
    val counts = remember(book) { mapOf(Desk.Lanes to book.lanesHere().size, Desk.Cut to line.clips.size,
        Desk.Link to book.studio.links.count { it.from.line==line.id || it.to.line==line.id },
        Desk.Scene to book.studio.scenes.count { it.at.line==line.id }, Desk.Chat to book.studio.chats.count { it.at.line==line.id },
        Desk.Direct to book.studio.direct.count { it.at.line==line.id }) }
    for ((heading,items) in sections) {
        StudioHeading(tr(heading))
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(if (LocalMiuixUi.current) 18.dp else 12.dp)).background(palette.surfaceContainerLow)) {
            for (item in items) {
                Row(Modifier.fillMaxWidth().testTag("desk-$item").clickable(role=Role.Button) { open(item) }
                    .heightIn(min=56.dp).padding(horizontal=12.dp,vertical=8.dp),verticalAlignment=Alignment.CenterVertically,
                    horizontalArrangement=Arrangement.spacedBy(11.dp)) {
                    Box(Modifier.size(32.dp).background(palette.surface,CircleShape),contentAlignment=Alignment.Center) {
                        Mark(item.symbol(),18.dp,palette.primary)
                    }
                    Text(tr(item.title),Modifier.weight(1f),color=palette.onSurface,style=MaterialTheme.typography.bodyLarge)
                    val count=counts[item] ?: 0
                    if (count>0) Text(count.toString(),color=palette.primary,style=MaterialTheme.typography.labelLarge)
                    Mark(Glyph.Go,15.dp,palette.onSurfaceVariant)
                }
                if (item != items.last()) HorizontalDivider(Modifier.padding(start=55.dp),color=palette.outlineVariant.copy(alpha=.65f))
            }
        }
    }
    Small(tr(R.string.mt_scope))
}
