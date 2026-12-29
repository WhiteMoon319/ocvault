package com.whitemoon319.ocvault.ui.folio

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.whitemoon319.ocvault.R
import com.whitemoon319.ocvault.data.model.*
import com.whitemoon319.ocvault.ui.design.*
import com.whitemoon319.ocvault.ui.text.tr
import com.whitemoon319.ocvault.ui.theme.LocalReduceMotion

@Composable internal fun Connections(a: LeafActions, project: Project) {
    val cast by a.vm.ocs.collectAsStateWithLifecycle()
    val edges by a.vm.relations.collectAsStateWithLifecycle()
    val people = cast.filter { it.projectId == project.id }
    val rank = people.mapIndexed { i, person -> person.id to i }.toMap()
    val persons = people.associateBy { it.id }
    val ties = edges.filter { it.projectId == project.id }
    var focus by rememberSaveable { mutableStateOf("") }
    var listing by rememberSaveable { mutableStateOf(false) }
    var pick by rememberSaveable { mutableStateOf(false) }
    var first by rememberSaveable { mutableStateOf("") }
    val current = persons[focus] ?: people.firstOrNull { person -> ties.any { it.fromId == person.id || it.toId == person.id } } ?: people.firstOrNull()
    val linked = ties.filter { it.fromId == current?.id || it.toId == current?.id }
            .sortedBy { edge -> rank[if (edge.fromId == current?.id) edge.toId else edge.fromId] ?: Int.MAX_VALUE }
    val failed = com.whitemoon319.ocvault.ui.article.saveFailure()
    val missing = tr(R.string.proj_unnamed)
    if (pick) com.whitemoon319.ocvault.ui.theme.OpaqueTheme { OcDialog(onDismissRequest = { pick = false }, title = {
        Text(tr(if (first.isEmpty()) R.string.folio_from else R.string.folio_to))
    }, text = {
        Column(Modifier.verticalScroll(rememberScrollState())) {
            people.filter { it.id != first }.forEach { person ->
                Passage(person.name, person.role, { Disc(person) }) {
                    if (first.isEmpty()) first = person.id else {
                        pick = false
                        a.vm.createRelation(first, person.id) { id -> if (id != null) a.navigate("relation/$id") else failed() }
                    }
                }
            }
        }
    }, confirmButton = { TextButton(tr(R.string.label_cancel), { pick = false }) })
    }
    Folio(a, 2, tr(R.string.folio_amount_bonds, ties.size), if (people.size < 2) R.string.folio_add_person else R.string.folio_add_bond, {
        if (people.size < 2) a.vm.createOc { a.navigate("oc/$it") } else { first = ""; pick = true }
    }, shortcuts = {
        if (people.isNotEmpty()) Choice(tr(R.string.rel_focus), people.map { it.name.ifBlank { missing } }) {
            focus = people[it].id
            listing = false
        }
    }) {
        item {
            Tabs(listOf(tr(R.string.folio_relation_map), tr(R.string.folio_relation_list)), if (listing) 1 else 0) { listing = it == 1 }
            Spacer(Modifier.height(14.dp))
        }
        if (current == null || people.size < 2) item { EmptyLeaf(Glyph.Rel, tr(R.string.folio_none_bonds)) }
        if (!listing && current != null && people.size > 1) item {
            val neighbours = linked.mapNotNull { persons[if (it.fromId == current.id) it.toId else it.fromId] }
            val visible = if (people.size <= 4) people else (listOf(current) + neighbours + people).distinctBy { it.id }.take(4)
            Diagram(visible, ties, current.id) { focus = it }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(tr(R.string.folio_selected, current.name, linked.size), Modifier.weight(1f), muted, style = face.bodySmall)
                Link(tr(R.string.folio_profile), Glyph.Go) { a.navigate("oc/${current.id}") }
            }
            Rule()
            Section(tr(R.string.folio_contacts, current.name)) { Link(tr(R.string.folio_all)) { listing = true } }
        }
        items(if (listing) ties else linked, key = { it.id }) { edge ->
            val left = persons[edge.fromId]
            val right = persons[edge.toId]
            val other = if (edge.fromId == current?.id) right else left
            val name = if (listing) "${left?.name ?: missing} ${if (edge.direction == RelationDirection.Directed) "→" else "·"} ${right?.name ?: missing}" else other?.name ?: missing
            Passage(name, edge.type, { if (other != null) Disc(other) }) { a.navigate("relation/${edge.id}") }
        }
    }
}

@Composable internal fun Diagram(nodes: List<Oc>, ties: List<Relation>, focus: String, select: (String) -> Unit) {
    val positions = when (nodes.size) {
        2 -> listOf(Offset(.24f,.5f),Offset(.76f,.5f))
        3 -> listOf(Offset(.5f,.2f),Offset(.21f,.72f),Offset(.79f,.72f))
        else -> listOf(Offset(.18f,.18f),Offset(.82f,.18f),Offset(.18f,.79f),Offset(.82f,.79f))
    }
    val points = nodes.mapIndexed { i, person -> person.id to positions[i] }.toMap()
    val visible = ties.filter { it.fromId in points && it.toId in points && it.fromId != it.toId }
        .distinctBy { setOf(it.fromId, it.toId) }
    val red = cinnabar
    val shade = muted
    val reduced = LocalReduceMotion.current
    val sweep = remember { Animatable(if (reduced) 1f else 0f) }
    LaunchedEffect(reduced) { if (reduced) sweep.snapTo(1f) else sweep.animateTo(1f, tween(460)) }
    Column(Modifier.fillMaxWidth().panel().testTag("connections")) {
        Text(tr(R.string.folio_bonds) + " · " + tr(R.string.folio_amount_people, nodes.size),
            Modifier.padding(9.dp), muted, style = face.labelMedium)
        // Keep the title out of the drawing. Reserve a full name line under each portrait.
        val density = androidx.compose.ui.platform.LocalDensity.current
        val measure = androidx.compose.ui.text.rememberTextMeasurer()
        val nameStyle = face.labelLarge
        val labelStyle = face.bodySmall
        val nameHeight = with(density) {
            nodes.maxOf { measure.measure(it.name.ifBlank { "字" }, nameStyle, maxLines = 1).size.height }.toDp()
        }
        val nodeHeight = 62.dp + nameHeight
        val height = if (nodes.size == 4) (nodeHeight + 12.dp) * 3 else (nodeHeight + 24.dp) * 2
        BoxWithConstraints(Modifier.fillMaxWidth().height(maxOf(268.dp, height))) {
            Wash(R.drawable.wash_shore, Modifier.matchParentSize(), .20f)
            val w = maxWidth
            val h = maxHeight
            val nodeWidth = minOf(104.dp, w * .34f)
            val centres = points.mapValues { (_, point) ->
                val left = (w * point.x - nodeWidth / 2).coerceIn(0.dp, w - nodeWidth)
                val top = ((h - nodeHeight) * ((point.y - .18f) / .61f).coerceIn(0f, 1f))
                with(density) { Offset((left + nodeWidth / 2).toPx(), (top + 31.dp).toPx()) }
            }
            Canvas(Modifier.matchParentSize()) {
                visible.forEach { edge ->
                    val start = centres.getValue(edge.fromId)
                    val end = centres.getValue(edge.toId)
                    val chosen = edge.fromId == focus || edge.toId == focus
                    drawLine(if (chosen) red else shade.copy(.5f), start,
                        start + (end - start) * sweep.value,
                        (if (chosen) 1.4f else .85f).dp.toPx())
                }
            }
            // Prefer labels on edges incident to the focus. Skip colliding labels only in the
            // drawing; the full type and both endpoints remain accessible in the list below.
            val half = with(density) { nodeWidth.toPx() / 2 }
            val radius = with(density) { 31.dp.toPx() }
            val gap = with(density) { 4.dp.toPx() }
            val occupied = centres.values.map { c ->
                androidx.compose.ui.geometry.Rect(c.x - half, c.y - radius, c.x + half,
                    c.y + radius + with(density) { nameHeight.toPx() })
            }.toMutableList()
            for (edge in visible.sortedByDescending { it.fromId == focus || it.toId == focus }) {
                val from = centres.getValue(edge.fromId)
                val to = centres.getValue(edge.toId)
                val size = measure.measure(edge.type, labelStyle, maxLines = 1).size
                val width = size.width + gap * 2
                val diagonal = nodes.size == 4 && from.x != to.x && from.y != to.y
                val ratios = if (diagonal) listOf(.36f, .64f) else listOf(.5f, .38f, .62f)
                val bounds = ratios.firstNotNullOfOrNull { ratio ->
                    val middle = from + (to - from) * ratio
                    val rect = androidx.compose.ui.geometry.Rect(middle.x - width / 2, middle.y - size.height / 2f,
                        middle.x + width / 2, middle.y + size.height / 2f)
                    rect.takeIf { it.left >= 0 && it.top >= 0 && it.right <= constraints.maxWidth &&
                        it.bottom <= constraints.maxHeight && occupied.none { area -> area.overlaps(rect.inflate(gap)) } }
                } ?: continue
                occupied.add(bounds)
                Text(edge.type, Modifier.offset(with(density) { bounds.left.toDp() }, with(density) { bounds.top.toDp() })
                    .width(with(density) { width.toDp() }).background(paper.copy(.89f)).testTag("edge-${edge.id}"),
                    style = labelStyle, maxLines = 1, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
            }
            nodes.forEach { person ->
                val point = centres.getValue(person.id)
                Column(Modifier.offset(with(density) { (point.x - half).toDp() }, with(density) { (point.y - radius).toDp() })
                    .width(nodeWidth).testTag("person-${person.id}").clickable { select(person.id) },
                    horizontalAlignment = Alignment.CenterHorizontally) {
                    Disc(person, person.id == focus, 62)
                    Text(person.name, Modifier.background(paper.copy(.82f)), color = if (person.id == focus) red else ink,
                        style = nameStyle, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}
