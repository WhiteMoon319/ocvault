package com.whitemoon319.ocvault.ui.folio

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.whitemoon319.ocvault.R
import com.whitemoon319.ocvault.data.model.Timeline
import com.whitemoon319.ocvault.data.time.*
import com.whitemoon319.ocvault.ui.design.*
import com.whitemoon319.ocvault.ui.text.tr
import com.whitemoon319.ocvault.ui.theme.OpaqueTheme
import com.whitemoon319.ocvault.ui.time.kindLabel
import com.whitemoon319.ocvault.ui.time.label
import com.whitemoon319.ocvault.ui.time.origin

private const val PREVIEW_ROWS = 5

/** Coordinates are relative to the plot, not to the device or a calendar duration. */
internal data class RouteRow(val line: ProjectLine, val parent: Int?, val junction: Float, val count: Int,
    val ownCount: Int, val depth: Int) {
    // A grandchild starts on the straight part of its own parent, never in mid-air beside the curve.
    val start: Float get() = if (parent == null) 0f else junction + (1f-junction) * (if (depth==1) .30f else .20f)
}

/** Independent histories store a main-line anchor solely for the era table. Only a real fork
 * or a new run may draw an edge. Prefer the current ancestry over unrelated rows on large books. */
internal fun ProjectLines.routeRows(mainAxis: Timeline): List<RouteRow> {
    val lookup = lines.associateBy { it.history }
    fun parent(line: ProjectLine) = if (line.independent) null else line.base?.cut?.history?.let(lookup::get)
    val shown = linkedSetOf<String>()
    var ancestor: ProjectLine? = active
    while (ancestor != null && shown.size < PREVIEW_ROWS && shown.add(ancestor.id)) ancestor = parent(ancestor)
    val candidates = lines.filterNot { it.local.archived }
    fun add(line: ProjectLine) {
        if (shown.size < PREVIEW_ROWS && (parent(line)?.id?.let { it in shown } != false)) shown.add(line.id)
    }
    if (candidates.size > PREVIEW_ROWS) {
        candidates.filter { parent(it)?.id == selected }.forEach(::add)
        add(main)
    }
    for (line in candidates) {
        if (shown.size == PREVIEW_ROWS) break
        if (parent(line)?.local?.archived == true && shown.size+1 < PREVIEW_ROWS) add(requireNotNull(parent(line)))
        add(line)
    }
    val children = lines.filter { it.id in shown }.groupBy { parent(it)?.id?.takeIf(shown::contains) }
    val rows = mutableListOf<RouteRow>()
    fun visit(line: ProjectLine, source: Int?) {
        val previous = source?.let(rows::get)
        val depth = (previous?.depth ?: -1) + 1
        val inherited = line.base?.past?.events?.size ?: 0
        val fraction = if (previous == null) 0f else (inherited.toFloat() / previous.count.coerceAtLeast(1)).coerceIn(0f,1f)
        // Spread sibling junctions even if two events are very close. At the same cut, share
        // a hinge only for the same operation (a rewind must not obscure a fork diamond).
        val siblings = previous?.let { children[it.line.id] }.orEmpty()
        fun ProjectLine.hinge() = Triple(base?.sourceId ?: base?.cut?.occurrenceId,base?.cut,round != null)
        val hinges = siblings.sortedBy { it.base?.past?.events?.size }.map { it.hinge() }.distinct()
        val position = if (hinges.size < 2) fraction else hinges.indexOf(line.hinge()).toFloat() / hinges.lastIndex
        val x = when {
            previous == null -> 0f
            depth == 1 -> .26f + .22f * position
            else -> previous.start + (1f - previous.start) * (.08f + .24f * position)
        }
        val index = rows.size
        val axis = line.axis(mainAxis)
        val own = if (line.base == null) axis.events.size else {
            val removed = line.clips.flatMap { it.events }.mapTo(hashSetOf()) { it.id }
            line.added.count { it.id !in removed }
        }
        rows.add(RouteRow(line,source,x,axis.events.size,own,depth))
        // The furthest split comes first, leaving a clear channel for the earlier siblings.
        for (child in children[line.id].orEmpty().sortedBy { it.base?.past?.events?.size }.asReversed()) visit(child,index)
    }
    for (root in children[null].orEmpty()) visit(root,null)
    return rows
}

@Composable internal fun RouteOverview(book: ProjectLines, main: Timeline, busy: Boolean, select: (String) -> Unit,
    compare: () -> Unit) {
    val visible = remember(book.lines,book.selected) { book.lines.filter { !it.local.archived || it.id==book.selected } }
    if (visible.size < 2) return
    val rows = remember(book.lines,book.selected,main) { book.routeRows(main) }
    var picker by remember(book.projectId) { mutableStateOf(false) }
    if (picker) RoutePicker(book,visible,main,busy,{ picker=false }) { id -> picker=false; select(id) }
    Column(Modifier.panel().background(ink.copy(alpha=.032f)).padding(horizontal=12.dp)) {
        Row(Modifier.fillMaxWidth().heightIn(min=48.dp).testTag("route-picker").clickable(role=Role.Button) { picker=true },
            verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(6.dp)) {
            Text(tr(R.string.folio_forks),Modifier.weight(1f),cinnabar,style=face.labelLarge)
            Text(tr(R.string.folio_lines,visible.size),color=muted,style=face.bodySmall)
            Mark(Glyph.Down,15.dp,muted)
        }
        if (rows.count { !it.line.local.archived || it.line.id == book.selected } < visible.size) {
            Text(tr(R.string.folio_partial_lines),color=muted,style=face.bodySmall)
        }
        BranchMap(book,rows,busy,select)
        val tabs=rows.map { it.line }.filter { !it.local.archived || it.id==book.selected }
        val labels=tabs.map { it.label() }
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val measure = androidx.compose.ui.text.rememberTextMeasurer()
            val style = face.bodyLarge
            val available = with(LocalDensity.current) { (maxWidth - 8.dp).roundToPx() } / tabs.size.coerceAtLeast(1)
            if (visible.size <= 3 && visible.size == tabs.size && labels.all {
                    measure.measure(it, style, maxLines = 1).size.width <= available
                }) {
                Tabs(labels, tabs.indexOf(book.active)) { index ->
                    if (!busy && tabs[index].id != book.selected) select(tabs[index].id)
                }
            } else Column {
                Link(tr(R.string.folio_choose_line), Glyph.Down) { picker = true }
                Rule()
            }
        }
        val line=book.active
        val caption=when {
            line.local.archived -> tr(R.string.mt_archived_status)
            line.independent -> tr(R.string.lines_kind_independent)
            line.base == null -> tr(R.string.folio_main_writing)
            line.round != null -> line.origin(book)
            else -> tr(R.string.folio_active,line.base.past.events.size)
        }
        Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)) {
            Text(caption,Modifier.weight(1f).padding(vertical=6.dp),muted,style=face.labelMedium,maxLines=3,overflow=TextOverflow.Ellipsis)
            Box(Modifier.widthIn(max=144.dp)) { Link(tr(R.string.folio_compare),Glyph.Branch,click=compare) }
        }
    }
}

@Composable private fun RoutePicker(book: ProjectLines, visible: List<ProjectLine>, main: Timeline, busy: Boolean,
    close: () -> Unit, select: (String) -> Unit) {
    var query by remember { mutableStateOf("") }
    OpaqueTheme {
        OcDialog(onDismissRequest=close,title={Text(tr(R.string.trial_all))},text={
            Column(Modifier.fillMaxWidth().imePadding()) {
                if (visible.size>PREVIEW_ROWS) TextField(query,{query=it},Modifier.fillMaxWidth().testTag("route-search"),
                    label=tr(R.string.folio_choose_line),singleLine=true)
                val matches=visible.filter { it.label().contains(query.trim(),true) || it.originTitle.contains(query.trim(),true) }
                if (matches.isEmpty()) Text(tr(R.string.mt_missing),color=muted,style=face.bodyMedium)
                LazyColumn(Modifier.fillMaxWidth().heightIn(max=360.dp).selectableGroup()) {
                    items(matches,key={it.id}) { line ->
                        val active=line.id==book.selected
                        val detail = if (line.base==null || line.independent) line.kindLabel() else line.origin(book)
                        Column(Modifier.fillMaxWidth().testTag("route-option-${line.id}").selectable(active,enabled=!busy,
                            role=Role.RadioButton) { select(line.id) }.heightIn(min=52.dp).padding(vertical=10.dp)) {
                            Text(line.label(),color=if (active) cinnabar else ink,style=face.titleMedium)
                            Text(listOfNotNull(detail.takeIf { line.base!=null },tr(R.string.folio_amount_events,line.axis(main).events.size)).joinToString(" · "),
                                color=muted,style=face.bodySmall)
                        }
                        Rule()
                    }
                }
            }
        },confirmButton={TextButton(tr(R.string.label_close),close,Modifier.testTag("routes-close"))})
    }
}

@Composable private fun BranchMap(book: ProjectLines, rows: List<RouteRow>, busy: Boolean, select: (String) -> Unit) {
    val red = cinnabar
    val tint = bookInk
    val base = ink.copy(alpha=.19f)
    val page = paper
    val reduced = still
    val reveal = remember { Animatable(if (reduced) 1f else 0f) }
    LaunchedEffect(reduced) {
        if (reduced) reveal.snapTo(1f) else reveal.animateTo(1f,tween(430))
    }
    val font = LocalDensity.current.fontScale.coerceAtLeast(1f)
    val selected = rows.indexOfFirst { it.line.id == book.selected }
    val ring = remember { Animatable(selected.toFloat()) }
    LaunchedEffect(selected,reduced) {
        if (reduced) ring.snapTo(selected.toFloat()) else ring.animateTo(selected.toFloat(),tween(275))
    }
    val colors = rows.map { row -> when {
        row.line.local.archived && row.line.id != book.selected -> muted
        row.line == book.main -> red
        else -> tint
    } }
    BoxWithConstraints(Modifier.fillMaxWidth().testTag("branch-map").selectableGroup()) {
        val beside = maxWidth < 270.dp * font || rows.any { it.depth > 2 }
        val rowHeight = if (beside) (46f * font + 8f).dp else (54f + 22f*(font-1f)).dp
        val plot = if (beside) .44f else .94f
        val textStart = maxWidth * plot + 16.dp
        Wash(R.drawable.wash_sky,Modifier.matchParentSize(),if (isDark) .15f else .11f)
        Canvas(Modifier.matchParentSize()) {
            val height = size.height / rows.size
            val start = size.width*.055f
            val end = size.width*plot
            fun x(fraction: Float) = start+(end-start)*fraction
            val baseline = if (beside) height/2 else 12.dp.toPx()
            fun y(index: Int) = height*(index+1)-baseline
            val guides=PathEffect.dashPathEffect(floatArrayOf(2.dp.toPx(),5.dp.toPx()))
            for (cx in listOf(start,end) + rows.filter { it.parent != null }.map { x(it.junction) }.distinct()) {
                drawLine(base,Offset(cx,4.dp.toPx()),Offset(cx,size.height),.8.dp.toPx(),pathEffect=guides)
            }
            clipRect(right=size.width*reveal.value) {
                for ((index,row) in rows.withIndex()) {
                    val current=index==selected
                    val color=colors[index].copy(alpha=if (current) 1f else if (row.count==0) .55f else .8f)
                    val stroke=(if (current) 2.1f else 1.55f).dp.toPx()
                    val point=x(row.junction)
                    val trackY=y(index)
                    val parent=row.parent
                    val bend=x(row.start)
                    if (parent!=null) {
                        val top=y(parent)
                        val turn=trackY-height
                        val reach=bend-point
                        val path=Path().apply {
                            moveTo(point,top)
                            if (turn>top) lineTo(point,turn)
                            cubicTo(point+reach*.42f,turn,point+reach*.38f,trackY,bend,trackY)
                        }
                        drawPath(path,color,style=Stroke(width=stroke,pathEffect=if (row.line.round==null) null else
                            PathEffect.dashPathEffect(floatArrayOf(5.dp.toPx(),3.dp.toPx()))))
                    }
                    drawLine(color,Offset(bend,trackY),Offset(end,trackY),stroke)
                    if (row.line.independent) {
                        val r=3.6.dp.toPx()
                        val corner=Offset(start-r,trackY-r)
                        val square=androidx.compose.ui.geometry.Size(2*r,2*r)
                        drawRect(page,corner,square)
                        drawRect(color,corner,square,style=Stroke(1.4.dp.toPx()))
                    } else if (parent==null) {
                        drawCircle(color,3.dp.toPx(),Offset(start,trackY))
                    }
                    // Shared history is drawn on the parent only. Never invent an event on an empty line.
                    val dots=minOf(row.ownCount,8,((end-bend)/14.dp.toPx()).toInt())
                    for (n in 1 until dots) {
                        val cx=bend+(end-bend)*n/dots
                        if (rows.none { it.parent==index && kotlin.math.abs(x(it.junction)-cx)<10.dp.toPx() })
                            drawCircle(color,2.7.dp.toPx(),Offset(cx,trackY))
                    }
                    val tip=Offset(end,trackY)
                    val radius=if (current) 5.dp.toPx() else 3.3.dp.toPx()
                    if (row.ownCount>0) drawCircle(color,radius,tip) else {
                        drawCircle(page,radius,tip)
                        drawCircle(color,radius,tip,style=Stroke(1.4.dp.toPx()))
                    }
                }
                for (row in rows) {
                    val parent=row.parent ?: continue
                    drawJunction(Offset(x(row.junction),y(parent)),colors[parent],page,row.line.round!=null)
                }
                val cy=height*(ring.value+1f)-baseline
                drawCircle(colors[selected],9.5.dp.toPx(),Offset(end,cy),style=Stroke(1.25.dp.toPx()))
            }
        }
        Column(Modifier.fillMaxWidth()) {
            for ((i,row) in rows.withIndex()) key(row.line.id) {
                val line=row.line
                val active=i==selected
                val label=line.label()
                val name=if (line.round==null) label else line.name.ifBlank { tr(R.string.trial_main) }
                val count=tr(R.string.folio_amount_events,row.count)
                val child=rows.singleOrNull { it.parent==i }?.line
                val hint=when {
                    line.local.archived -> tr(R.string.mt_archived_status)
                    line.independent -> line.kindLabel()
                    line.base==null -> child?.originTitle.orEmpty()
                    row.parent==null -> tr(R.string.folio_parent_line,book.byHistory(line.base.cut.history).label())
                    line.round!=null -> tr(if (line.round.looping) R.string.folio_loop_line else R.string.folio_reset_line) +
                        " · " + tr(R.string.mt_round,line.round.number)
                    else -> tr(if (line.base.cut.before) R.string.folio_split_before else R.string.folio_split)
                }
                val description=listOfNotNull(label,line.kindLabel().takeIf { it!=label },count,
                    line.origin(book).takeIf { line.base!=null },tr(R.string.mt_archived_status).takeIf { line.local.archived }).joinToString(" · ")
                val titleStyle=if (active) face.titleSmall else face.bodyMedium
                val target=Modifier.fillMaxWidth().height(rowHeight).testTag("route-${line.id}")
                    .selectable(selected=active,enabled=!busy && !line.local.archived,role=Role.Tab) { if (!active) select(line.id) }
                Box(target,contentAlignment=Alignment.CenterStart) {
                    val labels = Modifier.fillMaxWidth().clearAndSetSemantics { contentDescription=description }
                    if (beside) {
                        Column(labels.padding(start=textStart,end=4.dp)) {
                            Text(name,color=colors[i],style=titleStyle,maxLines=1,overflow=TextOverflow.Ellipsis)
                            val detail=when {
                                line.local.archived -> hint
                                line.round!=null -> tr(R.string.mt_round,line.round.number)
                                line.independent -> hint
                                line.base!=null -> tr(if (line.base.cut.before) R.string.lines_before else R.string.lines_after)
                                else -> ""
                            }
                            Text(listOf(detail,count).filter(String::isNotBlank).joinToString(" · "),color=muted,
                                style=face.bodySmall,maxLines=1,overflow=TextOverflow.Ellipsis)
                        }
                    } else {
                        val left = if (row.parent==null) .43f else (.055f+.885f*row.junction-.016f).coerceAtMost(.46f)
                        val right = if (row.parent==null) .53f else (1f-row.start).coerceAtLeast(.22f)
                        Box(labels.padding(bottom=21.dp)) {
                            Text(hint,Modifier.align(Alignment.CenterStart).fillMaxWidth(left).padding(start=9.dp),
                                muted,style=face.bodySmall,maxLines=1,overflow=TextOverflow.Ellipsis)
                            Row(Modifier.align(Alignment.CenterEnd).fillMaxWidth(right).padding(end=12.dp),
                                verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(6.dp)) {
                                Text(name,Modifier.weight(1f),colors[i],style=titleStyle,maxLines=1,
                                    overflow=TextOverflow.Ellipsis,textAlign=TextAlign.End)
                                Text(count,color=muted,style=face.labelSmall,maxLines=1,overflow=TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun DrawScope.drawJunction(center: Offset, color: Color, page: Color, round: Boolean) {
    val r=6.8.dp.toPx()
    val stroke=Stroke(1.25.dp.toPx())
    drawCircle(page,r,center)
    drawCircle(color,r,center,style=stroke)
    val x=center.x
    val y=center.y
    if (round) {
        drawCircle(color,r*.45f,center,style=stroke)
    } else {
        val d=r*.64f
        drawPath(Path().apply { moveTo(x,y-d);lineTo(x+d,y);lineTo(x,y+d);lineTo(x-d,y);close() },color)
    }
}
