package com.whitemoon319.ocvault.ui.time

import androidx.compose.runtime.*
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.platform.testTag
import com.whitemoon319.ocvault.R
import com.whitemoon319.ocvault.data.model.*
import com.whitemoon319.ocvault.data.time.*
import com.whitemoon319.ocvault.ui.design.*
import com.whitemoon319.ocvault.ui.text.tr

@Composable internal fun LinkPanel(c: DeskContext) {
    val b = c.book
    val links = c.studio.links.filter { it.from.line == b.selected || it.to.line == b.selected }
    if (links.isNotEmpty()) Section(tr(R.string.mt_linked))
    for (item in links) key(item.id) {
        val from = b.line(item.from.line)
        val to = b.line(item.to.line)
        Text(tr(if (item.projection) R.string.mt_image else R.string.mt_meet) + " · " + item.caption)
        Small(from.label() + " · " + item.from.event.title + " → " + to.label() + " · " + item.to.event.title)
        if (!item.from.current(b, c.main) || !item.to.current(b, c.main)) Small(tr(R.string.mt_changed))
        if (item.viewers.isNotEmpty()) {
            var viewer by remember { mutableStateOf<String?>(null) }
            Small(tr(R.string.mt_preview))
            Names(c, setOfNotNull(viewer), "view") { viewer = it }
            if (viewer != null) Text(item.visible(b, c.main, viewer) ?: tr(R.string.mt_hidden))
        }
    }
    val second = b.lines.firstOrNull { it != c.line } ?: return Small(tr(R.string.mt_first))
    var target by remember { mutableStateOf(second.id) }
    var image by remember { mutableStateOf(false) }
    val other = b.line(target)
    var event by remember { mutableStateOf(c.event) }
    var end by remember(other) { mutableStateOf(other.axis(c.main).chronological().lastOrNull()) }
    var title by remember(links.size) { mutableStateOf("") }
    var left by remember(links.size) { mutableStateOf("") }
    var right by remember(links.size) { mutableStateOf("") }
    var viewers by remember(links.size, image) { mutableStateOf(emptySet<String>()) }
    Actions {
        Pick(tr(R.string.mt_meet), !image) { image = false }
        Pick(tr(R.string.mt_image), image, "project-image") { image = true }
    }
    if (image) Small(tr(R.string.mt_readonly))
    Section(c.line.label())
    EventPicks(c.line, c.main, event, "link-from") { event = it }
    Section(tr(R.string.mt_target))
    Lines(b, target, "link-to", b.selected) { target = it }
    EventPicks(other, c.main, end, "link-event") { end = it }
    Input(title, tr(R.string.mt_public), "meeting") { title = it }
    if (!image) {
        Input(left, c.line.label() + " · " + tr(R.string.mt_private), "left") { left = it }
        Input(right, other.label() + " · " + tr(R.string.mt_private), "right") { right = it }
    }
    if (c.names.isNotEmpty()) {
        Small(tr(R.string.mt_viewers))
        Names(c, viewers, "viewer") { viewers = viewers.flip(it) }
    }
    val a = event
    val z = end
    Apply(R.string.mt_connect, "connect", !c.busy && a != null && z != null && title.isNotBlank()) {
        if (a != null && z != null) c.commit { b.join(c.main, Focus(b.selected, a), Focus(target, z), image, title,
            if (image) "" else left, if (image) "" else right, viewers) }
    }
}

@Composable internal fun CutPanel(c: DeskContext) {
    val b = c.book
    val line = c.line
    val axis = line.axis(c.main)
    Small(tr(R.string.mt_cut_hint))
    var ids by remember(line.clips) { mutableStateOf(setOfNotNull(c.focus?.takeIf { id -> c.events.any { it.id == id } })) }
    val knowledge by produceState<Map<String, List<String>>?>(null, b, c.main) {
        value = c.vm.projectLines.knowledge(b)
    }
    Actions {
        for ((index, event) in c.events.withIndex()) Pick("${index + 1} · " + event.caption(axis), event.id in ids,
            "cut-${event.id}") { ids = ids.flip(event.id) }
    }
    if (ids.isNotEmpty()) {
        Section(tr(R.string.mt_refs))
        val worlds by c.vm.worlds.collectAsStateWithLifecycle()
        val names = c.names + worlds.filter { it.projectId == b.projectId }.associate { it.id to it.title }
        val references = b.references(c.main, ids, c.articles, c.relations).map { names[it] ?: it } +
            ids.flatMap { knowledge?.get(it).orEmpty() }.map { tr(R.string.mt_knowledge) + " · " + (names[it] ?: it) }
        Small(references.joinToString(" / ").ifBlank { tr(R.string.mt_no_refs) })
        val possible = remember(b, ids, c.main) { runCatching { b.clip(c.main, ids, emptyList()) }.isSuccess }
        if (!possible) Small(tr(R.string.mt_attach))
        Apply(R.string.mt_remove, "cut-now", !c.busy && knowledge != null && possible) {
            c.commit { b.clip(c.main, ids, references) }
        }
    }
    if (line.clips.isNotEmpty()) Section(tr(R.string.mt_tray))
    for (piece in line.clips) key(piece.id) {
        for (e in piece.events) Text(e.caption(axis))
        if (piece.references.isNotEmpty()) Small(piece.references.joinToString(" / "))
        val moved = c.studio.transfers["${line.id}/${piece.id}"]
        Apply(R.string.mt_restore, "restore-${piece.id}", !c.busy) { c.commit { b.restorePiece(c.main, piece) } }
        if (moved != null) {
            Small(tr(R.string.mt_moved) + " · " + b.line(moved).label())
        } else {
            val options = b.lines.filter { it != b.main && it != line }
            if (options.isNotEmpty()) {
                Small(tr(R.string.mt_attach))
                var target by remember { mutableStateOf(options.first().id) }
                Actions { for (other in options) Pick(other.label(), target == other.id) { target = other.id } }
                Actions {
                    TextButton(tr(R.string.mt_copy), { c.commit(true) { b.attach(piece, target, false) } })
                    TextButton(tr(R.string.mt_move), { c.commit(true) { b.attach(piece, target, true) } })
                }
            }
        }
    }
}

@Composable internal fun ScenePanel(c: DeskContext, initial: String?) {
    val b = c.book
    val chapters = c.articles
    if (chapters.isEmpty()) return Small(tr(R.string.mt_empty_article))
    var selected by remember { mutableStateOf(initial ?: chapters.first().id) }
    Section(tr(R.string.mt_article))
    Actions {
        for (a in chapters) Pick(a.title.ifBlank { a.id.take(8) }, selected == a.id, "chapter-${a.id}") { selected = a.id }
    }
    val article = chapters.find { it.id == selected } ?: return Small(tr(R.string.mt_missing))
    val items = c.studio.scenes.filter { it.article == selected }
    if (items.isNotEmpty()) {
        Section(tr(R.string.mt_scenes))
        ReadingPanel(c.vm, b, c.busy, selected)
        var reader by remember { mutableStateOf(false) }
        Pick(tr(R.string.mt_reader), reader) { reader = !reader }
        for ((i, scene) in items.withIndex()) {
            val line = b.line(scene.at.line)
            val fresh = scene.at.current(b, c.main) && (scene.original == null || scene.original in article.scenes)
            if (!fresh && reader) {
                Small(tr(R.string.mt_changed))
                continue
            }
            Text("${i + 1} · " + scene.title)
            if (scene.viewpoint != null && (!reader || scene.revealed)) {
                val names = remember(line, c.main, c.live, scene.at) { line.namesAt(c.main, scene.at.event, c.live) }
                Small(names[scene.viewpoint] ?: tr(R.string.mt_missing))
            }
            if (!reader) {
                Small(line.label() + " · " + scene.at.event.caption(line.axis(c.main)))
                if (!fresh) Small(tr(R.string.mt_changed))
                Actions {
                    if (fresh) TextButton(tr(R.string.mt_jump), { c.vm.projectLines.locate(b, scene.at, c.leave) },
                        androidx.compose.ui.Modifier.testTag("jump-${scene.id}"))
                    if (i > 0) TextButton(tr(R.string.mt_up), { c.commit { b.reorder(scene, -1) } })
                    if (i < items.lastIndex) TextButton(tr(R.string.mt_down), { c.commit { b.reorder(scene, 1) } })
                }
            }
        }
        if (reader) return
    }
    var event by remember { mutableStateOf(c.event) }
    EventPicks(c.line, c.main, event, "scene-event") { event = it }
    var name by remember(selected, items.size) { mutableStateOf("") }
    var who by remember(selected, items.size, event) { mutableStateOf<String?>(null) }
    var public by remember(selected, items.size, event) { mutableStateOf(false) }
    var original by remember(selected, items.size) { mutableStateOf<ChapterScene?>(null) }
    Actions { for (ref in article.scenes) Pick(ref.title.ifBlank { ref.id.take(8) }, ref == original) {
        original = ref.takeUnless { ref == original }
        name = original?.title.orEmpty()
        who = original?.viewpointId
        public = false
    } }
    Input(name, tr(R.string.mt_scene_name), "scene-name") { name = it }
    val available = remember(c.line, c.main, c.live, event) {
        event?.let { c.line.namesAt(c.main, it, c.live) }.orEmpty()
    }
    if (available.isNotEmpty() || who != null) {
        Small(tr(R.string.mt_narrator))
        Actions { for ((id, label) in available) Pick(label, who == id, "pov-$id") {
            who = id.takeUnless { it == who }
            public = false
        } }
        if (who != null && who !in available) TextButton(tr(R.string.mt_changed), { who = null; public = false })
        if (who != null) Pick(tr(R.string.mt_reveal), public) { public = !public }
    }
    val e = event
    Apply(R.string.mt_bind, "bind", !c.busy && name.isNotBlank() && e != null && (who == null || who in available)) {
        if (e != null) c.commit { b.bind(c.main, Focus(b.selected, e), article, name, who, public, original) }
    }
}
