package com.whitemoon319.ocvault.ui.project

import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import com.whitemoon319.ocvault.ui.folio.*
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.whitemoon319.ocvault.BuildConfig
import com.whitemoon319.ocvault.R
import com.whitemoon319.ocvault.data.model.Article
import com.whitemoon319.ocvault.data.model.Project
import com.whitemoon319.ocvault.data.model.normalizedAccent
import com.whitemoon319.ocvault.ui.design.*
import com.whitemoon319.ocvault.ui.text.tr
import com.whitemoon319.ocvault.ui.theme.*

/** The cover travels with the existing project accent, including through backup and sync. */
internal enum class Binding(val color: Long, val art: Int, val label: Int) {
    Hills(0xFF3F6B58, R.drawable.folio_jade, R.string.paper_jade),
    Mist(0xFF244959, R.drawable.folio_sky, R.string.paper_sky),
    Bird(0xFF833932, R.drawable.folio_flora, R.string.paper_flora),
    Fields(0xFF765337, R.drawable.folio_farm, R.string.paper_farm);

    companion object {
        fun forColor(argb: Long) = entries.minBy { cover ->
            val value = argb.normalizedAccent()
            fun distance(shift: Int): Int {
                val d = ((value shr shift) and 255) - ((cover.color shr shift) and 255)
                return (d * d).toInt()
            }
            distance(0) + distance(8) + distance(16)
        }
    }
}

@Composable
internal fun BindingPicker(selected: Binding?, choose: (Binding) -> Unit) {
    val colors = sheetColors
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(tr(R.string.paper_choose), style = MaterialTheme.typography.labelLarge)
        Row(Modifier.selectableGroup(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Binding.entries.forEach { binding ->
                val active = binding == selected
                Column(Modifier.weight(1f).selectable(active, role = Role.RadioButton) { choose(binding) },
                    horizontalAlignment = Alignment.CenterHorizontally) {
                    Image(painterResource(binding.art), null,
                        Modifier.widthIn(max = 104.dp).fillMaxWidth().aspectRatio(.68f)
                            .border(2.dp, if (active) colors.primary else Color.Transparent).padding(4.dp),
                        contentScale = ContentScale.Crop)
                    Text(tr(binding.label), style = MaterialTheme.typography.labelMedium,
                        color = if (active) colors.primary else colors.onSurface, textAlign = TextAlign.Center)
                }
            }
        }
    }
}

@Composable
internal fun Library(
    projects: List<Project>, active: Project?, recent: Article?,
    counts: (String) -> Triple<Int, Int, Int>, back: (() -> Unit)?, settings: () -> Unit,
    create: (Binding) -> Unit, open: (Project) -> Unit, resume: (Article) -> Unit,
    timeline: (Project) -> Unit, activate: (Project) -> Unit,
    rename: (Project) -> Unit, remove: (Project) -> Unit, trial: @Composable () -> Unit,
    rebind: (Project) -> Unit,
    search: () -> Unit = {}, photo: () -> Unit = { create(Binding.Hills) },
    sample: (Int, (Boolean) -> Unit) -> Unit = { _, _ -> },
    lastBook: Project? = active,
) {
    val scale = LocalDensity.current.fontScale
    val palette = MaterialTheme.colorScheme
    var revealed by rememberSaveable { mutableStateOf(false) }
    var expanded by rememberSaveable { mutableStateOf(false) }
    var confirm by rememberSaveable { mutableIntStateOf(-1) }
    var copying by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    var credits by remember { mutableStateOf(false) }
    val titles = listOf("山川有信", "环外来客", "春日未寄")
    val context = androidx.compose.ui.platform.LocalContext.current
    if (credits) OcDialog(onDismissRequest = { credits = false }, title = { Text(tr(R.string.paper_credit)) },
        text = {
            val notes = remember { context.assets.open("folio.txt").bufferedReader().use { it.readText() } }
            Column(Modifier.verticalScroll(rememberScrollState())) {
                notes.split("\n\n").forEach { Text(it, style = face.bodySmall) }
            }
        }, confirmButton = { TextButton(tr(R.string.label_close), { credits = false }) })
    // MIUI X keeps the closing dialog composed during its exit animation.
    val selection = confirm
    if (selection in titles.indices) OcDialog(onDismissRequest = { if (!copying) confirm = -1 },
        title = { Text(tr(R.string.folio_copy)) }, text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text(tr(R.string.folio_copy_note, titles[selection]))
                if (failed) Text(tr(R.string.lines_sample_failed), color = cinnabar)
            }
        }, confirmButton = { TextButton(tr(R.string.proj_create), {
            copying = true
            sample(selection) { ok -> copying = false; failed = !ok; if (ok) confirm = -1 }
        }, Modifier.testTag("copy-demo"), enabled = !copying) },
        dismissButton = { TextButton(tr(R.string.label_cancel), { confirm = -1 }, enabled = !copying) })
    LazyVerticalGrid(
        columns = GridCells.Adaptive((112 * scale.coerceIn(1f, 1.7f)).dp),
        modifier = Modifier.fillMaxSize().navigationBarsPadding().testTag("library"),
        contentPadding = PaddingValues(bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        item(span = { GridItemSpan(maxLineSpan) }) {
            Frontispiece(lastBook, recent, back, settings, search, { create(Binding.Hills) },
                { if (recent != null) resume(recent) else if (lastBook != null) open(lastBook) },
                revealed, { revealed = true })
        }
        item(span = { GridItemSpan(maxLineSpan) }) {
            Column(Modifier.padding(horizontal = 20.dp)) {
                if (projects.isEmpty()) {
                    Section(tr(R.string.paper_choose)) { Link(tr(R.string.folio_photo), Glyph.Go, click = photo) }
                    Books(Binding.entries.take(3).map { tr(it.label) }, false) { create(Binding.entries[it]) }
                }
                else Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(tr(R.string.paper_shelf), style = MaterialTheme.typography.titleLarge)
                    Spacer(Modifier.padding(horizontal = 12.dp).weight(1f).height(1.dp).background(palette.outlineVariant))
                    Text(tr(R.string.paper_count, projects.size), style = MaterialTheme.typography.labelMedium)
                }
            }
        }
        items(projects, key = { it.id }) { project ->
            val name = project.name.ifBlank { tr(R.string.proj_unnamed) }
            val binding = Binding.forColor(project.colorArgb)
            val current = project.id == active?.id
            val (people, worlds, links) = counts(project.id)
            var menu by remember { mutableStateOf(false) }
            Column(Modifier.padding(horizontal = 9.dp)) {
                Column(Modifier.fillMaxWidth().testTag("open-${project.id}").clickable { open(project) }) {
                    BoundVolume(name, binding, current, project.coverImage)
                    Text(name, Modifier.padding(top = 8.dp), style = MaterialTheme.typography.titleMedium,
                        maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(tr(R.string.paper_stats, people, worlds, links), style = MaterialTheme.typography.labelSmall,
                        color = palette.onSurfaceVariant, maxLines = 3, overflow = TextOverflow.Ellipsis)
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (BuildConfig.MULTI_TIMELINE) {
                        Text(tr(R.string.tab_timeline), Modifier.weight(1f).testTag("project-lines-${project.id}")
                            .clickable { timeline(project) }.heightIn(min = 48.dp).wrapContentHeight(),
                            style = MaterialTheme.typography.labelMedium, color = palette.primary)
                    } else Spacer(Modifier.weight(1f))
                    Box {
                        Tool(Glyph.Tools, tr(R.string.proj_more_cd)) { menu = true }
                        OcDropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                            if (!current) OcDropdownMenuItem(text = { Text(tr(R.string.proj_set_current)) },
                                onClick = { menu = false; activate(project) })
                            OcDropdownMenuItem(text = { Text(tr(R.string.paper_rebind)) },
                                onClick = { menu = false; rebind(project) })
                            OcDropdownMenuItem(text = { Text(tr(R.string.proj_rename)) },
                                onClick = { menu = false; rename(project) })
                            OcDropdownMenuItem(text = { Text(tr(R.string.proj_delete_menu), color = palette.error) },
                                onClick = { menu = false; remove(project) })
                        }
                    }
                }
            }
        }
        item(span = { GridItemSpan(maxLineSpan) }) {
            Column(Modifier.padding(horizontal = 20.dp, vertical = 10.dp).padding(bottom = 20.dp)) {
                Rule(true)
                Row(Modifier.fillMaxWidth().heightIn(min = 60.dp).testTag("sample-shelf").clickable { expanded = !expanded },
                    verticalAlignment = Alignment.CenterVertically) {
                    Text(tr(R.string.folio_samples), Modifier.weight(1f), style = face.titleMedium, fontSize = 19.sp)
                    Text(tr(if (expanded) R.string.folio_fold else R.string.folio_expand), color = bookInk, style = face.labelLarge)
                    Mark(if (expanded) Glyph.Up else Glyph.Down, 16.dp, bookInk)
                }
                if (expanded) Books(titles, true) { failed = false; confirm = it }
                Rule()
                Row(Modifier.fillMaxWidth().heightIn(min = 59.dp).clickable(onClick = settings), verticalAlignment = Alignment.CenterVertically) {
                    Text(tr(R.string.folio_look), Modifier.weight(1f), style = face.bodyLarge)
                    Text(if (modern) "MIUI X" else tr(if (isDark) R.string.paper_night else R.string.paper_day), style = face.bodySmall, color = muted)
                    Mark(Glyph.Go, 16.dp)
                }
                Rule()
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
                    Link(tr(R.string.folio_credits), click = { credits = true })
                }
            }
        }
        item(span = { GridItemSpan(maxLineSpan) }) { trial() }
    }
}

@Composable
private fun Frontispiece(
    active: Project?, recent: Article?, back: (() -> Unit)?, settings: () -> Unit, search: () -> Unit,
    create: () -> Unit, continueBook: () -> Unit, revealed: Boolean, finish: () -> Unit,
) {
    val colors = sheetColors
    val paper = LocalPaper.current
    val still = LocalReduceMotion.current || paper?.stationary == true || paper?.plain == true
    val progress = remember { Animatable(if (still || revealed) 1f else 0f) }
    LaunchedEffect(still) {
        if (still) progress.snapTo(1f) else if (!revealed) progress.animateTo(1f, tween(740))
        finish()
    }
    Box(Modifier.fillMaxWidth().heightIn(min = 356.dp)) {
        if (paper?.plain != true) {
            Image(painterResource(R.drawable.folio_scroll), null, Modifier.matchParentSize().drawWithContent {
                clipRect(left = size.width * (1f - progress.value)) { this@drawWithContent.drawContent() }
            }, alignment = Alignment.CenterEnd, contentScale = ContentScale.Crop,
                alpha = if (LocalDarkTheme.current) .29f else .95f)
            Spacer(Modifier.matchParentSize().background(Brush.horizontalGradient(
                0f to colors.background, .39f to colors.background.copy(alpha = .92f),
                .94f to Color.Transparent,
            )).background(Brush.verticalGradient(0f to colors.background,
                .16f to colors.background.copy(alpha = .88f), .38f to Color.Transparent, .79f to Color.Transparent, 1f to colors.background)))
        }
        LeafTop(null, back, search, settings)
        Column(Modifier.fillMaxWidth().statusBarsPadding().padding(start = 21.dp, end = 15.dp, top = 89.dp, bottom = 24.dp)) {
            if (active == null) Row(verticalAlignment = Alignment.CenterVertically) {
                Text(tr(R.string.app_name), Modifier.weight(1f, fill = false), style = face.displayLarge,
                    fontSize = if (modern) 39.sp else 48.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text("寸尺\n心素", Modifier.padding(start = 8.dp)
                    .border(1.dp, Color(0xff9f3926)).padding(2.dp).background(Color(0xff9f3926)).padding(2.dp)
                    .clearAndSetSemantics {}, color = Color(0xffffefd9), fontFamily = BrushLabel, fontSize = 10.sp, lineHeight = 11.sp)
            } else {
                Text(tr(R.string.folio_last), color = cinnabar, style = face.labelLarge)
                Text(active.name.ifBlank { tr(R.string.proj_unnamed) }, style = face.headlineLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            Text(recent?.title?.ifBlank { tr(R.string.label_untitled) } ?: tr(R.string.paper_motto),
                Modifier.fillMaxWidth(.74f).padding(top = 13.dp, bottom = 24.dp), style = face.bodyLarge,
                lineHeight = 29.sp, maxLines = 3, overflow = TextOverflow.Ellipsis)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                if (active != null) Text(
                    tr(if (recent == null) R.string.paper_open else R.string.paper_resume),
                    Modifier.testTag("resume-book").clip(actionShape).background(colors.primary).clickable(onClick = continueBook)
                        .padding(horizontal = 18.dp, vertical = 12.dp), color = colors.onPrimary,
                    style = MaterialTheme.typography.titleMedium,
                )
                Text("＋  " + tr(R.string.folio_new), Modifier.testTag("new-project").clip(actionShape)
                    .background(if (active == null) colors.primary else colors.background)
                    .border(1.dp, colors.primary, actionShape).clickable(onClick = create)
                    .padding(horizontal = 18.dp, vertical = 12.dp),
                    color = if (active == null) colors.onPrimary else colors.primary,
                    style = MaterialTheme.typography.titleMedium)
            }
            Spacer(Modifier.height(25.dp))
        }
    }
}

@Composable
internal fun BoundVolume(name: String, binding: Binding, current: Boolean, image: String) {
    val custom = coverArt(image)
    val palette = MaterialTheme.colorScheme
    val accent = if (LocalPaper.current?.useCoverColor == true) custom?.accent ?: Color(binding.color) else palette.primary
    Box(Modifier.fillMaxWidth().aspectRatio(.69f).shadow(3.dp, RoundedCornerShape(2.dp))) {
        if (custom == null) Image(painterResource(binding.art), null, Modifier.matchParentSize(), contentScale = ContentScale.Crop)
        else Image(custom.image, null, Modifier.matchParentSize(), contentScale = ContentScale.Crop)
        val label = remember(name) {
            val text = name.filterNot { it.isWhitespace() }
            val glyphs = text.codePoints().limit(6).toArray().map { String(Character.toChars(it)) }
            (if (glyphs.size > 5) glyphs.take(4) + "…" else glyphs).joinToString("\n")
        }
        Text(label, Modifier.align(Alignment.TopEnd).padding(top = 12.dp, end = 21.dp)
            .background(Color(0xFFF4EDD7)).padding(2.dp).border(1.dp, Color(0x80564D36))
            .padding(horizontal = 4.dp, vertical = if (name.length <= 2) 13.dp else 8.dp).clearAndSetSemantics {},
            color = Color(0xFF242921), fontFamily = BrushLabel, textAlign = TextAlign.Center,
            fontSize = if (name.length <= 2) 20.sp else 16.sp, lineHeight = if (name.length <= 2) 23.sp else 20.sp, maxLines = 5, overflow = TextOverflow.Ellipsis)
        if (current) Text(tr(R.string.proj_current), Modifier.align(Alignment.BottomStart)
            .padding(6.dp).border(1.dp, Color(0xFFEEE1BD)).background(accent).padding(4.dp),
            color = if (LocalPaper.current?.useCoverColor == true) Color.White else palette.onPrimary,
            style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun Books(names: List<String>, demo: Boolean, choose: (Int) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(top = 9.dp, bottom = 14.dp).selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        names.forEachIndexed { i, title ->
            val binding = Binding.entries[i]
            Column(Modifier.weight(1f).testTag(if (demo) "sample-$i" else "binding-$i").selectable(false) { choose(i) },
                horizontalAlignment = Alignment.CenterHorizontally) {
                Box(Modifier.widthIn(max = 196.dp).semantics { contentDescription = title }) {
                    BoundVolume(title, binding, false, "")
                }
                if (demo) Text(title, Modifier.padding(top = 10.dp), style = face.bodyMedium)
            }
        }
    }
}
