package com.whitemoon319.ocvault.ui.folio

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.*
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.whitemoon319.ocvault.R
import com.whitemoon319.ocvault.data.AvatarStore
import com.whitemoon319.ocvault.data.model.*
import com.whitemoon319.ocvault.ui.design.*
import com.whitemoon319.ocvault.ui.project.Binding
import com.whitemoon319.ocvault.ui.project.BoundVolume
import com.whitemoon319.ocvault.ui.project.coverArt
import com.whitemoon319.ocvault.ui.text.tr
import com.whitemoon319.ocvault.ui.theme.*

internal val Binding.paint get() = when(this) {
    Binding.Hills -> R.drawable.wash_jade
    Binding.Mist -> R.drawable.wash_sky
    Binding.Bird -> R.drawable.wash_flora
    Binding.Fields -> R.drawable.wash_farm
}

@Composable internal fun Portrait(oc: Oc, large: Boolean = false): ImageBitmap? {
    val ctx = LocalContext.current
    val gallery = if (large) oc.gallery.firstOrNull().orEmpty() else ""
    val avatar = oc.avatar
    val img by key(avatar) { produceState(AvatarStore.peek(avatar)) {
        if (avatar.isNotBlank() && value == null) value = AvatarStore.loadAsync(ctx, avatar)
    } }
    return coverArt(gallery)?.image ?: img
}

@Composable internal fun Disc(person: Oc, selected: Boolean = false, diameter: Int = 44) {
    val image = Portrait(person)
    val color = if (selected) cinnabar else bookInk
    Box(Modifier.size(diameter.dp).clip(CircleShape).background(paper).border(if (selected) 1.6.dp else .7.dp,
        if (selected) color else color.copy(.38f), CircleShape).padding(3.dp).clip(CircleShape).background(color.copy(.055f)),
        contentAlignment = Alignment.Center) {
        if (image != null) Image(image, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        else Text(person.name.trim().ifBlank { "·" }.let { String(Character.toChars(it.codePointAt(0))) }, color = color,
            fontFamily = BrushLabel, fontSize = (diameter * .48).sp, lineHeight = (diameter * .63).sp, maxLines = 1)
    }
}

@Composable internal fun CastPage(a: LeafActions, project: Project) {
    val cast by a.vm.ocs.collectAsStateWithLifecycle()
    val all = remember(cast, project.id) { cast.filter { it.projectId == project.id } }
    val roles = remember(all) { all.map { it.role }.filter(String::isNotBlank).distinct().sorted() }
    var role by rememberSaveable(project.id) { mutableStateOf("") }
    var sort by rememberSaveable(project.id) { mutableIntStateOf(0) }
    val people = remember(all, role, sort) {
        val filtered = if (role in roles) all.filter { it.role == role } else all
        when (sort) {
            1 -> filtered.sortedBy { it.name.ifBlank { "\uFFFF" } }
            2 -> filtered.sortedByDescending { it.filledCount.toFloat() / it.fields.size.coerceAtLeast(1) }
            else -> filtered.sortedByDescending { it.updatedAt }
        }
    }
    var focus by rememberSaveable(project.id) { mutableStateOf("") }
    var compact by rememberSaveable { mutableStateOf(false) }
    val hero = people.find { it.id == focus } ?: people.firstOrNull()
    fun open(oc: Oc) { focus = oc.id; a.navigate("oc/${oc.id}") }
    Folio(a, 0, tr(R.string.folio_amount_people, people.size), R.string.folio_add_person,
        { a.vm.createOc { a.navigate("oc/$it") } }, shortcuts = {
            if (roles.isNotEmpty()) {
                Choice(role.takeIf { it in roles } ?: tr(R.string.filter_role), listOf(tr(R.string.filter_all)) + roles) {
                    role = roles.getOrNull(it - 1).orEmpty()
                }
            }
            val sorts = listOf(tr(R.string.sort_recent), tr(R.string.sort_name), tr(R.string.sort_filled))
            Choice(sorts[sort], sorts) { sort = it }
        }) {
        if (hero == null) item { EmptyLeaf(Glyph.Profile, tr(R.string.folio_none_people)) }
        else {
            if (!compact) item {
                val portrait = Portrait(hero, true)
                val wash = if (modern) panelColor else if (isDark) Color(0xff303b31) else Color(0xffe9dcbf)
                Box(Modifier.fillMaxWidth().heightIn(min = 230.dp).clip(panelShape).background(if (plain) paper else wash)
                    .testTag("portrait").clickable { open(hero) }) {
                    Box(Modifier.matchParentSize(), contentAlignment = Alignment.CenterEnd) {
                        Wash(Binding.forColor(project.colorArgb).paint, Modifier.fillMaxHeight().fillMaxWidth(.55f), .73f,
                            portrait ?: coverArt(project.coverImage)?.image)
                        val bg = if (plain) paper else wash
                        Spacer(Modifier.fillMaxSize().background(Brush.horizontalGradient(
                            .44f to bg, (if (portrait == null) .85f else .64f) to Color.Transparent)))
                    }
                    Column(Modifier.fillMaxWidth(.55f).padding(start = 16.dp, end = 6.dp, top = 21.dp, bottom = 19.dp)) {
                        Text(tr(R.string.folio_person, ordinal(people.indexOf(hero)+1)), color = cinnabar, style = face.bodySmall)
                        Text(hero.role, Modifier.padding(top = 18.dp), color = muted, style = face.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Text(hero.name.ifBlank { tr(R.string.label_untitled) }, Modifier.padding(vertical = 8.dp), style = face.headlineLarge,
                            fontSize = 40.sp, lineHeight = 51.sp, letterSpacing = 3.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Text(hero.subtitle.ifBlank { hero.fields.firstOrNull { it.value.isNotBlank() }?.value ?: tr(R.string.folio_empty) },
                            style = face.bodyMedium, fontSize = 14.5.sp, lineHeight = 28.sp, maxLines = 3, overflow = TextOverflow.Ellipsis)
                    }
                    Frame()
                    Box(Modifier.align(Alignment.BottomEnd).padding(16.dp).size(32.dp).background(paper.copy(.84f), CircleShape),
                        contentAlignment = Alignment.Center) { Mark(Glyph.Next, 17.dp, bookInk) }
                }
            }
            item { Section(tr(R.string.folio_people_list)) {
                Link(tr(if (compact) R.string.paper_expand else R.string.folio_only_list)) { compact = !compact }
            } }
            itemsIndexed(people, key = { _, oc -> oc.id }) { _, oc ->
                Passage(oc.name, oc.role, { Disc(oc) }) { open(oc) }
            }
        }
    }
}

@Composable internal fun AtlasPage(a: LeafActions, project: Project) {
    val worlds by a.vm.worlds.collectAsStateWithLifecycle()
    val rows = worlds.filter { it.projectId == project.id }
    val tree = remember(rows) { WorldTree(rows) }
    var focus by rememberSaveable(project.id) { mutableStateOf("") }
    val selected = rows.find { it.id == focus } ?: rows.firstOrNull()
    val failed = com.whitemoon319.ocvault.ui.article.saveFailure()
    fun open(row: WorldEntry) { focus = row.id; a.navigate("world/${row.id}") }
    Folio(a, 1, tr(R.string.folio_amount_places, rows.size), R.string.folio_add_place,
        { a.vm.createWorld(null, "") { if (it != null) a.navigate("world/$it") else failed() } }, shortcuts = {
            if (selected != null) tree.rootById[selected.id]?.let { root ->
                Link(tr(R.string.hub_open)) { a.navigate(com.whitemoon319.ocvault.ui.world.worldHubRoute(root, selected.id)) }
                Link(tr(R.string.world_new_child), Glyph.Add) {
                    a.vm.createWorld(selected.id, "") { if (it != null) a.navigate("world/$it") else failed() }
                }
            }
        }) {
        if (selected == null) item { EmptyLeaf(Glyph.World, tr(R.string.folio_none_places)) }
        else {
            item {
                val bg = if (modern) panelColor else if (isDark) Color(0xff28392f) else Color(0xffefeada)
                Box(Modifier.fillMaxWidth().heightIn(min = 230.dp).clip(panelShape).background(bg).testTag("atlas").clickable { open(selected) }) {
                    if (!plain) Wash(Binding.forColor(project.colorArgb).paint, Modifier.matchParentSize(), .95f,
                        coverArt(project.coverImage)?.image)
                    Spacer(Modifier.matchParentSize().background(Brush.verticalGradient(.08f to Color.Transparent, .68f to bg.copy(.91f), 1f to bg)))
                    Column(Modifier.align(Alignment.BottomStart).padding(start = 18.dp, end = 18.dp, top = 75.dp, bottom = 18.dp)) {
                        Text(selected.category, Modifier.background(bg).padding(horizontal = 7.dp, vertical = 2.dp), cinnabar, style = face.labelLarge)
                        Text(selected.title.ifBlank { tr(R.string.label_untitled) }, Modifier.padding(vertical = 7.dp), style = face.headlineLarge, fontSize = 32.sp)
                        Text(selected.content.ifBlank { tr(R.string.folio_empty) }, style = face.bodyLarge, lineHeight = 28.sp,
                            maxLines = 3, overflow = TextOverflow.Ellipsis)
                    }
                    Frame()
                }
            }
            item { Section(tr(R.string.folio_places_list)) { FindLink(a) } }
            itemsIndexed(rows, key = { _, row -> row.id }) { i, row ->
                Passage(row.title, row.category, { Box(Modifier.size(39.dp), contentAlignment = Alignment.Center) {
                    Mark(if (i == 0) Glyph.World else Glyph.Map, 22.dp, bookInk)
                } }) { open(row) }
            }
        }
    }
}

@Composable internal fun WritingPage(a: LeafActions, p: Project) {
    val articles by a.vm.articles.collectAsStateWithLifecycle()
    val rows = remember(articles, p) { p.writingOrder(articles) }
    val recent = rows.find { it.id == a.vm.lastArticle(p.id) } ?: rows.maxByOrNull { it.updatedAt }
    var saving by remember { mutableStateOf(false) }
    val failed = com.whitemoon319.ocvault.ui.article.saveFailure()
    var newWork by rememberSaveable(p.id) { mutableStateOf(false) }
    var pending by com.whitemoon319.ocvault.ui.article.writingDialogs(p.id).pendingWork
    val created = p.work(pending)
    fun enter(id: String) = a.navigate("work/${android.net.Uri.encode(p.id)}?id=${android.net.Uri.encode(id)}")
    LaunchedEffect(created?.id) {
        if (created != null && newWork) {
            pending = null
            newWork = false
            enter(created.id)
        }
    }
    if (newWork) com.whitemoon319.ocvault.ui.article.WorkDialog(p, null, { newWork = false }, pending != null) { work ->
        pending = work.id
        a.vm.createWork(p.id, work) { ok -> if (!ok) { pending = null; failed() } }
    }
    fun open(chapter: Article) = a.navigate("article/${chapter.id}")
    Folio(a, 4, tr(R.string.folio_amount_works, rows.size), R.string.folio_add_work, {
        if (!saving) {
            val article = Article(projectId = p.id)
            saving = true
            a.vm.createArticle(article) { ok -> saving = false; if (ok) open(article) else failed() }
        }
    }, shortcuts = {
        Link(tr(R.string.work_create), Glyph.Add) { newWork = true }
        if (recent != null) Link(tr(R.string.folio_preview), Glyph.Eyes) { a.navigate("read/${recent.id}") }
    }) {
        if (p.works.isNotEmpty()) item {
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                p.works.forEach { work ->
                    Link(work.title, Glyph.Go) { enter(work.id) }
                }
            }
        }
        if (recent == null) item { EmptyLeaf(Glyph.Write, tr(R.string.folio_none_works)) }
        else {
            item {
                Row(Modifier.fillMaxWidth().panel().padding(horizontal = if (modern) 14.dp else 0.dp).testTag("last-chapter").clickable { open(recent) }.padding(vertical = 18.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(23.dp)) {
                    Box(Modifier.fillMaxWidth(.34f)) { BoundVolume(p.name, Binding.forColor(p.colorArgb), false, p.coverImage) }
                    Column(Modifier.weight(1f)) {
                        Text(tr(R.string.folio_reading, ordinal(rows.indexOf(recent) + 1)), color = cinnabar, style = face.bodySmall)
                        Text(recent.title.ifBlank { tr(R.string.art_untitled) }, Modifier.padding(vertical = 9.dp), style = face.titleMedium,
                            fontSize = 19.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Text(recent.body.take(220).trim().replace(Regex("[\\s　]+"), " ").ifBlank { tr(R.string.folio_empty) }, color = muted, style = face.bodyMedium,
                            lineHeight = 25.sp, maxLines = 3, overflow = TextOverflow.Ellipsis)
                        Text(tr(R.string.paper_resume) + " →", Modifier.padding(top = 12.dp), color = bookInk, style = face.labelLarge)
                    }
                }
                Rule()
                Section(tr(R.string.folio_contents)) { FindLink(a) }
            }
            itemsIndexed(rows, key = { _, article -> article.id }) { i, article ->
                Passage(article.title, tr(R.string.art_words_n, remember(article.body) { article.wordCount }), {
                    Text(ordinal(i+1), Modifier.widthIn(min = 36.dp), cinnabar, style = face.titleLarge, textAlign = TextAlign.Center)
                }) { open(article) }
            }
            item {
                val total = remember(rows) { rows.sumOf { it.wordCount } }
                Column(Modifier.fillMaxWidth().padding(top = 22.dp).clip(panelShape).background(androidx.compose.material3.MaterialTheme.colorScheme.surface.copy(.65f)).padding(14.dp)) {
                    Text(tr(R.string.folio_words), color = cinnabar, style = face.labelLarge)
                    Text(tr(R.string.art_words_n, total), Modifier.padding(vertical = 9.dp), style = face.titleMedium)
                }
            }
        }
    }
}

@Composable internal fun Choice(label: String, choices: List<String>, choose: (Int) -> Unit) {
    var show by remember { mutableStateOf(false) }
    Box(Modifier.widthIn(max = 145.dp)) {
        Link(label, Glyph.Down) { show = true }
        OcDropdownMenu(show, { show = false }) {
            choices.forEachIndexed { i, name ->
                OcDropdownMenuItem(text = { Text(name) }, onClick = { show = false; choose(i) })
            }
        }
    }
}
