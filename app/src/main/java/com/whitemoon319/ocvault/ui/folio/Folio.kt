package com.whitemoon319.ocvault.ui.folio

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import com.whitemoon319.ocvault.ui.timeline.TimelineZoom
import com.whitemoon319.ocvault.ui.timeline.timelinePinch
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.shape.RoundedCornerShape
import com.whitemoon319.ocvault.ui.design.LocalMiuixUi
import com.whitemoon319.ocvault.ui.components.LocalFloatingBarInset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.whitemoon319.ocvault.R
import com.whitemoon319.ocvault.data.model.Project
import com.whitemoon319.ocvault.ui.TABS
import com.whitemoon319.ocvault.ui.VaultViewModel
import com.whitemoon319.ocvault.ui.design.Text
import com.whitemoon319.ocvault.ui.project.Binding
import com.whitemoon319.ocvault.ui.project.coverArt
import com.whitemoon319.ocvault.ui.text.LocalLiterary
import com.whitemoon319.ocvault.ui.text.tr
import com.whitemoon319.ocvault.ui.theme.*

internal class LeafActions(val vm: VaultViewModel, val navigate: (String) -> Unit, val manage: () -> Unit)
internal val LocalLeaf = staticCompositionLocalOf<LeafActions?> { null }
internal val ink @Composable get() = MaterialTheme.colorScheme.onBackground
internal val muted @Composable get() = MaterialTheme.colorScheme.onSurfaceVariant
internal val cinnabar @Composable get() = MaterialTheme.colorScheme.primary
internal val sheetColors @Composable get() = LocalOpaqueColorScheme.current ?: MaterialTheme.colorScheme
internal val paper @Composable get() = sheetColors.background
internal val modern @Composable get() = LocalMiuixUi.current
internal val panelShape @Composable get() = if (modern) RoundedCornerShape(18.dp) else RectangleShape
internal val actionShape @Composable get() = if (modern) RoundedCornerShape(24.dp) else RectangleShape
internal val panelColor @Composable get() = lerp(sheetColors.surface, cinnabar, if (isDark) .11f else .065f)
@Composable internal fun Modifier.panel() = if (modern) clip(panelShape).background(sheetColors.surface.copy(.9f)) else this
private val bookColor = compositionLocalOf<Color?> { null }
internal val bookInk: Color @Composable get() = bookColor.current ?: MaterialTheme.colorScheme.secondary
internal val face @Composable get() = MaterialTheme.typography
internal val isDark @Composable get() = LocalDarkTheme.current
internal val plain @Composable get() = LocalPaper.current?.plain == true
internal val still @Composable get() = LocalReduceMotion.current || LocalPaper.current?.stationary == true
internal val symbols = listOf(Glyph.Profile, Glyph.World, Glyph.Rel, Glyph.Time, Glyph.Write, Glyph.Ai)
private val headings = listOf(R.string.folio_people, R.string.folio_places, R.string.folio_bonds,
    R.string.folio_history, R.string.folio_works, R.string.folio_ask)
@Composable internal fun ordinal(n: Int): String {
    if (androidx.compose.ui.platform.LocalConfiguration.current.locales[0].language != "zh") return n.toString()
    val digits = "零一二三四五六七八九"
    return when(n) {
        in 1..9 -> digits[n].toString()
        in 10..99 -> (if (n < 20) "" else digits[n/10].toString()) + "十" + if (n%10 == 0) "" else digits[n%10].toString()
        else -> n.toString()
    }
}

@Composable internal fun Rule(double: Boolean = false) {
    val color = if (double) ink.copy(alpha = .34f) else MaterialTheme.colorScheme.outlineVariant
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(1.dp)) {
        repeat(if (double && !modern) 2 else 1) { Spacer(Modifier.fillMaxWidth().height(if (double) 1.dp else .65.dp).background(color)) }
    }
}

@Composable internal fun Tool(icon: Glyph, label: String, click: () -> Unit) {
    Box(Modifier.size(48.dp).semantics { contentDescription = label }.clickable(role = Role.Button, onClick = click),
        contentAlignment = Alignment.Center) { Mark(icon) }
}

@Composable internal fun Link(label: String, glyph: Glyph? = null, color: Color = bookInk, click: () -> Unit) {
    Row(Modifier.widthIn(min = 48.dp, max = 264.dp).heightIn(min = 48.dp).clickable(role = Role.Button, onClick = click), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f, false), color, style = face.labelLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
        if (glyph != null) Mark(glyph, 17.dp, color)
    }
}

@Composable internal fun Section(label: String, right: @Composable () -> Unit = {}) {
    FlowRow(Modifier.fillMaxWidth().padding(top = 12.dp).heightIn(min = 48.dp),
        horizontalArrangement = Arrangement.SpaceBetween, verticalArrangement = Arrangement.Center) {
        Text(label, Modifier.padding(end = 8.dp).align(Alignment.CenterVertically), ink,
            style = face.titleMedium, fontSize = 19.sp)
        Box(Modifier.align(Alignment.CenterVertically)) { right() }
    }
}

@Composable internal fun Wash(id: Int, modifier: Modifier, opacity: Float = 1f, image: ImageBitmap? = null) {
    if (plain && image == null) return
    val fixed = still
    val sweep = remember(id, fixed) { Animatable(if (fixed) 1f else 0f) }
    LaunchedEffect(sweep) { if (!fixed) sweep.animateTo(1f, tween(480)) }
    val layer = modifier.drawWithContent {
        clipRect(left = size.width * (1f - sweep.value)) { this@drawWithContent.drawContent() }
    }
    if (image != null) Image(image, null, layer, contentScale = ContentScale.Crop, alignment = Alignment.TopCenter)
    else Image(painterResource(id), null, layer, contentScale = ContentScale.Crop,
        alpha = opacity * (if (isDark && id != R.drawable.wash_sparrow) .45f else 1f), alignment = Alignment.Center)
}

@Composable internal fun BoxScope.Frame() {
    if (modern) return
    Spacer(Modifier.matchParentSize().padding(6.dp).border(1.dp, ink.copy(alpha = .15f)))
}

@Composable internal fun Tabs(labels: List<String>, index: Int, action: (Int) -> Unit) {
    val segmented = modern
    Row(Modifier.fillMaxWidth().selectableGroup().then(if (segmented)
        Modifier.clip(actionShape).background(ink.copy(.07f)).padding(3.dp) else Modifier)) {
        labels.forEachIndexed { i, label ->
            val selected = index == i
            Column(Modifier.weight(1f).clip(actionShape)
                .then(if (selected && segmented) Modifier.background(sheetColors.surface) else Modifier).selectable(selected, role = Role.Tab) { action(i) },
                horizontalAlignment = Alignment.CenterHorizontally) {
                Text(label, Modifier.padding(vertical = if (segmented) 9.dp else 14.dp), if (selected) cinnabar else ink, style = face.bodyLarge,
                    maxLines = 2, overflow = TextOverflow.Ellipsis)
                if (!segmented) Spacer(Modifier.fillMaxWidth(if (selected) .75f else 1f).height(1.5.dp)
                    .background(if (selected) cinnabar else ink.copy(alpha = .15f)))
            }
        }
    }
}

@Composable internal fun Passage(name: String, caption: String, lead: @Composable () -> Unit, open: () -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 68.dp).clickable(onClick = open).padding(vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        lead()
        Column(Modifier.weight(1f)) {
            Text(name.ifBlank { tr(R.string.label_untitled) }, style = face.bodyLarge, color = ink, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (caption.isNotBlank()) Text(caption, style = face.bodySmall, color = muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Mark(Glyph.Go, 15.dp, muted)
    }
    Rule()
}

@Composable internal fun EmptyLeaf(icon: Glyph, label: String) {
    Box(Modifier.fillMaxWidth().heightIn(min = 195.dp).background(MaterialTheme.colorScheme.surface.copy(alpha = .42f))) {
        Wash(R.drawable.wash_shore, Modifier.matchParentSize(), .14f)
        Frame()
        Column(Modifier.align(Alignment.Center).padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Mark(icon, 36.dp, bookInk)
            Text(label, style = face.bodyLarge, color = muted)
        }
    }
}

@Composable internal fun LeafTop(project: Project?, home: (() -> Unit)?, search: () -> Unit, settings: () -> Unit, zoom: TimelineZoom? = null) {
    Row(Modifier.fillMaxWidth().statusBarsPadding().padding(start = 20.dp, end = 7.dp).heightIn(min = 63.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Row(Modifier.weight(1f).heightIn(min = 48.dp).then(if (home != null) Modifier.clickable(onClick = home) else Modifier),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Mark(Glyph.Leaf, 22.dp, bookInk)
            Text(project?.name?.ifBlank { tr(R.string.proj_unnamed) } ?: tr(R.string.tab_projects),
                Modifier.weight(1f, false), bookInk, style = face.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (project != null) Mark(Glyph.Down, 14.dp, bookInk)
        }
        if (zoom != null && zoom.percent != 100) {
            val reset = tr(R.string.leaf_reset)
            Text("${zoom.percent}%", Modifier.testTag("zoom-reset").semantics { contentDescription = reset }
                .clip(actionShape).background(panelColor).clickable { zoom.resize(1f, zoom.list.layoutInfo.viewportSize.height / 2f, true) }
                .padding(10.dp), color = cinnabar, style = face.labelLarge)
        }
        Tool(Glyph.Search, tr(R.string.folio_find), search)
        Tool(Glyph.Settings, tr(R.string.label_settings), settings)
    }
}

@Composable internal fun Folio(actions: LeafActions, index: Int, count: String, add: Int? = null,
    create: () -> Unit = {}, zoom: TimelineZoom? = null, shortcuts: @Composable () -> Unit = {},
    content: LazyListScope.() -> Unit) {
    val project by actions.vm.currentProject.collectAsStateWithLifecycle()
    val p = project ?: return
    val tone = if (LocalPaper.current?.useCoverColor != true) cinnabar else {
        val base = coverArt(p.coverImage)?.accent ?: Color(Binding.forColor(p.colorArgb).color)
        if (isDark) lerp(base, ink, .72f) else base
    }
    val scroll = zoom?.list ?: rememberLazyListState()
    val reduced = LocalReduceMotion.current
    val arrival = remember(p.id, index, reduced) { Animatable(if (reduced) 1f else 0f) }
    LaunchedEffect(arrival) { if (!reduced) arrival.animateTo(1f, tween(265)) }
    CompositionLocalProvider(bookColor provides tone) {
        BoxWithConstraints(Modifier.fillMaxSize().testTag("folio-$index")) {
            val wide = maxWidth >= 820.dp
            Row(Modifier.widthIn(max = 1180.dp).fillMaxHeight().align(Alignment.TopCenter)) {
                Column(Modifier.weight(1f)) {
                    LeafTop(p, { actions.navigate("projects") }, { actions.navigate("search") }, { actions.navigate("settings") }, zoom)
                    LazyColumn(Modifier.fillMaxSize().padding(horizontal = 20.dp)
                        .then(if (zoom != null) Modifier.testTag("timeline-events").timelinePinch(zoom) else Modifier)
                        .graphicsLayer {
                        alpha = arrival.value
                        translationY = (1f - arrival.value) * 7.dp.toPx()
                    }, state = scroll,
                        contentPadding = PaddingValues(bottom = 42.dp + LocalFloatingBarInset.current)) {
                        item {
                            Row(Modifier.padding(top = 8.dp, bottom = 17.dp), verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    val title = stringResource(headings[index])
                                    Text(if (LocalLiterary.current) tr(TABS[index].labelRes) else title,
                                        style = face.headlineLarge, fontSize = 33.sp, lineHeight = 45.sp, letterSpacing = 1.9.sp, color = ink)
                                    Text(if (LocalLiterary.current) "$title　$count" else count, Modifier.padding(top = 6.dp), style = face.bodySmall, color = muted, letterSpacing = .55.sp)
                                }
                                if (add != null) Row(Modifier.widthIn(max = 138.dp).clip(actionShape).then(if (modern) Modifier.background(tone) else Modifier.border(1.dp, tone.copy(.65f)))
                                    .heightIn(min = 48.dp).testTag("add-$index").clickable(onClick = create).padding(horizontal = 11.dp),
                                    verticalAlignment = Alignment.CenterVertically) {
                                    val foreground = if (modern) sheetColors.onPrimary else tone
                                    Mark(Glyph.Add, 17.dp, foreground)
                                    Text(tr(add), Modifier.padding(start = 6.dp), foreground, style = face.labelLarge)
                                }
                            }
                            Rule(true)
                            if (index != 3) {
                                val manageTitle = tr(when (index) {
                                    0 -> R.string.leaf_filter
                                    1 -> R.string.leaf_tree
                                    2 -> R.string.leaf_graph
                                    4 -> R.string.leaf_shelf
                                    else -> R.string.leaf_ai
                                })
                                FlowRow(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.Center,
                                    horizontalArrangement = Arrangement.spacedBy(19.dp)) {
                                    shortcuts()
                                    Row(Modifier.testTag("manage-$index").clickable(onClick = actions.manage)
                                        .heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
                                        Text(manageTitle, color = bookInk, style = face.labelLarge)
                                        Mark(Glyph.Go, 15.dp, bookInk)
                                    }
                                }
                            }
                            Spacer(Modifier.height(if (index == 3) 12.dp else 5.dp))
                        }
                        content()
                    }
                }
                if (wide) Column(Modifier.width(255.dp).statusBarsPadding().verticalScroll(rememberScrollState()).padding(20.dp)) {
                    Section(tr(R.string.folio_side))
                    TABS.forEach { tab ->
                        Rule()
                        Link(tr(tab.labelRes), Glyph.Go) { actions.navigate(tab.route) }
                    }
                    Rule(true)
                }
            }
        }
    }
}

@Composable internal fun FindLink(actions: LeafActions) = Link(tr(R.string.folio_find), Glyph.Search) { actions.navigate("search") }
