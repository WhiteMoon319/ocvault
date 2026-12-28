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
    var edit by remember { mutableStateOf<String?>(null) }
    val modified = links.find { it.id == edit }
    if (modified != null || edit == "") {
        key(edit) { MeetingEditor(c,modified) { edit = null } }
        return
    }
    TextButton(tr(R.string.mt_connect), { edit = "" })
    for (item in links) key(item.id) {
        val fresh = item.isCurrent(b,c.main)
        Section(tr(if (item.projection) R.string.mt_image else R.string.mt_meet) + " · " + item.caption)
        for (point in listOf(item.from,item.to)) {
            val track = b.line(point.line)
            val label = track.label() + " · " + point.event.caption(track.axis(c.main))
            TextButton(label, { c.vm.projectLines.locate(b,point,c.leave) }, enabled = fresh)
        }
        if (!fresh) {
            Small(tr(R.string.mt_changed))
            for (point in listOf(item.from,item.to)) if (!point.current(b,c.main)) {
                val now = b.line(point.line).axis(c.main).events.singleOrNull { it.id == point.event.id }
                Small(point.event.title + " → " + (now?.title ?: tr(R.string.mt_missing)))
                if (now != null && now.action != point.event.action) Small(point.event.action+" → "+now.action)
            }
        }
        if (item.projection) {
            item.image?.let { snapshot ->
                if (snapshot.identity.isNotBlank()) Text(snapshot.identity)
                for (e in snapshot.range) Small(e.title)
                snapshot.expires?.let { Small(tr(R.string.mt_until_event) + " · " + it.title) }
            }
            val who = b.localNames(c.main,b.line(item.to.line),item.to.event,c.live).filterKeys { it in item.viewers }
            Small(if (who.isEmpty()) tr(R.string.mt_author_only) else tr(R.string.mt_viewers) + " · " + who.values.joinToString())
            if (fresh && item.to.line == b.selected && who.isNotEmpty()) {
                var viewer by remember(item) { mutableStateOf<String?>(null) }
                var event by remember(item) { mutableStateOf(item.to.event) }
                Names(c.copyNames(who),setOfNotNull(viewer),"view") { viewer = it }
                val id = viewer
                if (id != null) {
                    EventPicks(c.line,c.main,event,"acquired") { event = it }
                    val point = Focus(b.selected,event)
                    val shown = item.shownAt(b,c.main,point,id)
                    if (shown == null) Small(tr(R.string.mt_hidden))
                    else if (item.image?.learned?.get(id) == event) Small(tr(R.string.mt_seen_image))
                    else Apply(R.string.mt_learn_image,"learn-${item.id}",!c.busy) { c.commit { b.learnImage(c.main,item,id,point) } }
                }
            }
        } else {
            Small(if (b.selected == item.from.line) item.left else item.right)
            for (effect in item.bodyEffects(b)) Small(c.bodyName(effect.body)+" · "+tr(moves.getValue(effect.move))+" · "+effect.note)
        }
        var deleting by remember(item) { mutableStateOf(false) }
        Actions {
            TextButton(tr(R.string.mt_edit_link), { edit = item.id })
            if (!deleting) TextButton(tr(R.string.label_delete), { deleting = true }) else {
                TextButton(tr(R.string.label_cancel), { deleting = false })
                Apply(R.string.mt_remove_link,"unlink-${item.id}",!c.busy) { c.commit { b.reviseLink(c.main,item,null) } }
            }
        }
    }
}

internal class CutSelection(val ids: Set<String>, val select: (Set<String>) -> Unit,
    val knowledge: Map<String,List<String>>?, val references: List<String>, val possible: Boolean,
    val loading: Boolean, val retry: () -> Unit) {
    fun clear() = select(emptySet())
}

@Composable internal fun rememberCut(c: DeskContext): CutSelection {
    val b=c.book
    var ids by remember(b.selected,b.active.clips) { mutableStateOf(setOfNotNull(c.focus?.takeIf { id -> c.events.any { it.id == id } })) }
    var attempt by remember { mutableIntStateOf(0) }
    var knowledge by remember(b,c.main,attempt) { mutableStateOf<Map<String,List<String>>?>(null) }
    var loading by remember(b,c.main,attempt) { mutableStateOf(true) }
    LaunchedEffect(b,c.main,attempt) {
        knowledge=c.vm.projectLines.knowledge(b)
        loading=false
    }
    val worlds by c.vm.worlds.collectAsStateWithLifecycle()
    val names=c.names + worlds.filter { it.projectId==b.projectId }.associate { it.id to it.title }
    val references=if (ids.isEmpty()) emptyList() else b.references(c.main,ids,c.articles,c.relations).map { names[it] ?: it } +
        ids.flatMap { knowledge?.get(it).orEmpty() }.map { tr(R.string.mt_knowledge) + " · " + (names[it] ?: it) }
    val possible=remember(b,ids,c.main) { ids.isNotEmpty() && runCatching { b.clip(c.main,ids,emptyList()) }.isSuccess }
    return CutSelection(ids,{ ids=it },knowledge,references,possible,loading) { attempt++ }
}

@Composable internal fun CutSubmit(c: DeskContext, cut: CutSelection) {
    Button({
        c.vm.projectLines.run(c.book) { store ->
            if (store.knowledge(c.book) != cut.knowledge) throw TrialConflict()
            store.applyChange(c.book,c.main,c.book.clip(c.main,cut.ids,cut.references))
        }
    },androidx.compose.ui.Modifier.testTag("cut-now"),enabled=!c.busy && cut.knowledge != null && cut.possible) {
        Text(tr(R.string.mt_clip_count,cut.ids.size))
    }
}

@Composable internal fun CutPanel(c: DeskContext,cut: CutSelection) {
    val b=c.book
    val line=c.line
    val axis=line.axis(c.main)
    Small(tr(R.string.mt_cut_hint))
    if (cut.loading) LinearProgressIndicator() else if (cut.knowledge==null) TextButton(tr(R.string.mt_clip_retry),cut.retry)
    ChoiceList("cut",c.events.mapIndexed { index,event -> event.id to ("${index+1} · " + event.caption(axis)) },cut.ids,true) {
        cut.select(cut.ids.flip(it))
    }
    if (cut.ids.isNotEmpty()) StudioCard {
        Text(tr(R.string.mt_refs))
        if (cut.knowledge != null && cut.references.isEmpty()) Small(tr(R.string.mt_no_refs))
        for (ref in cut.references.distinct()) Small("·  " + ref)
        if (!cut.possible) Small(tr(R.string.mt_clip_invalid))
    }
    if (line.clips.isNotEmpty()) Section(tr(R.string.mt_tray))
    for (piece in line.clips) key(piece.id) {
        for (e in piece.events) Text(e.caption(axis))
        if (piece.references.isNotEmpty()) Small(piece.references.joinToString(" / "))
        val moved = c.studio.transfers["${line.id}/${piece.id}"]
        val stale = piece.events.any { it !in line.raw(c.main).events }
        if (moved != null) {
            val target = b.line(moved)
            Small(tr(R.string.mt_cut_target) + " · " + target.label())
            Small(tr(R.string.mt_remove_placed, piece.followed.size))
            for (route in piece.routes) key(route.key) {
                val point = route.destination
                val name = route.label + " · " + route.choice.label()
                if (point != null && point.current(b,c.main)) TextButton(name + " · " + point.event.title, {
                    c.vm.projectLines.locate(b,point,c.leave)
                }) else Small(name)
                if (route.choice == ClipChoice.Pending) {
                    var replacement by remember(piece) { mutableStateOf<TimelineEvent?>(null) }
                    EventPicks(target,c.main,replacement,"relink-${route.key}") { replacement=it }
                    replacement?.let { event ->
                        val result = remember(b,event) { runCatching { b.reconnect(piece,route.key,event) }.getOrNull() }
                        if (result == null) Small(tr(R.string.mt_clip_invalid)) else Apply(R.string.mt_relink,"bind-${route.key}",!c.busy) {
                            c.commit { result }
                        }
                    }
                }
            }
            for (event in piece.placed.ifEmpty { piece.events }) Small("− " + event.caption(target.axis(c.main)))
        }
        if (stale) {
            Small(tr(R.string.mt_clip_repair))
            var name by remember { mutableStateOf("") }
            Input(name,tr(R.string.trial_fork_name),"rescue-name") { name = it }
            Apply(R.string.mt_repair_save,"rescue-piece", !c.busy && b.accepts(name)) {
                c.commit(true) { b.recoverChanged(c.main,piece,name) }
            }
        } else {
            var review by remember(b,piece) { mutableStateOf(false) }
            val proposal = remember(b,c.main,piece) { runCatching { b.restorePiece(c.main,piece) }.getOrNull() }
            if (proposal == null) Small(tr(R.string.mt_clip_invalid))
            else if (!review) TextButton(tr(R.string.mt_restore), { review = true },androidx.compose.ui.Modifier.testTag("review-restore-${piece.id}"))
            else Actions {
                TextButton(tr(R.string.label_cancel), { review = false })
                Apply(R.string.mt_restore,"restore-${piece.id}",!c.busy) { c.commit { proposal } }
            }
        }
        val options = b.lines.filter { it != b.main && it != line }
        if (moved == null && options.isNotEmpty()) {
            var target by remember(b) { mutableStateOf(options.first().id) }
            Actions { for (other in options) Pick(other.label(), target == other.id) { target = other.id } }
            var move by remember { mutableStateOf(false) }
            var retime by remember(target) { mutableStateOf(false) }
            val choices = remember(target,move) { mutableStateMapOf<String,ClipChoice>() }
            val substitutions = remember(target,move) { mutableStateMapOf<String,String>() }
            val dates = remember(target,retime) { mutableStateMapOf<String, com.whitemoon319.ocvault.data.model.Stamp>() }
            Actions {
                Pick(tr(R.string.mt_copy),!move) { move = false }
                if (!stale) Pick(tr(R.string.mt_move),move) { move = true }
                Pick(tr(R.string.mt_retime),retime) { retime = !retime }
            }
            if (move) {
                Small(tr(R.string.mt_clip_keep))
                Small(tr(R.string.mt_frozen_route))
                for (route in b.clipRoutes(piece)) key(route.key) {
                    Text(route.label + " · " + (piece.events.find { it.id==route.event }?.title ?: route.event))
                    Actions { for (choice in ClipChoice.entries) Pick(choice.label(),choice == (choices[route.key] ?: ClipChoice.Keep)) {
                        choices[route.key]=choice
                    } }
                }
            }
            for (id in piece.outside()) key(id) {
                val ref = "external/$id"
                val to = b.line(target)
                val chosen = to.axis(c.main).events.find { it.id == (substitutions[id] ?: id) }
                Section(tr(R.string.mt_external) + " · " + (axis.events.find { it.id==id }?.title ?: id))
                if (move) Pick(tr(R.string.mt_pending_link),choices[ref] == ClipChoice.Pending) {
                    if (choices[ref] == ClipChoice.Pending) choices.remove(ref) else choices[ref]=ClipChoice.Pending
                }
                if (choices[ref] != ClipChoice.Pending) EventPicks(to,c.main,chosen,"dependency-$id") { substitutions[id]=it.id }
            }
            if (retime) for (e in piece.events) key(e.id) {
                com.whitemoon319.ocvault.ui.timeline.StampField(e.caption(axis),dates[e.id] ?: e.stamp,b.line(target).axis(c.main).eras) {
                    if (it == null) dates.remove(e.id) else dates[e.id] = it
                }
            }
            var review by remember(b,move,target,retime,dates.toMap(),choices.toMap(),substitutions.toMap()) { mutableStateOf<ProjectLines?>(null) }
            var invalid by remember(b,move,target,retime,dates.toMap(),choices.toMap(),substitutions.toMap()) { mutableStateOf(false) }
            TextButton(tr(R.string.mt_clip_preview), {
                review = runCatching { b.attach(piece,target,move,dates.toMap(),choices=choices.toMap(),reconnect=substitutions.toMap()).also { proposed ->
                    for (cause in proposed.studio.causes) if (cause !in b.studio.causes) require(cause.current(proposed,c.main))
                    for (link in proposed.studio.links) if (link !in b.studio.links) proposed.checkMeeting(c.main,c.live,link)
                } }.getOrNull()
                invalid = review == null
            })
            if (invalid) Small(tr(R.string.mt_clip_invalid))
            review?.let { next ->
                Section(line.label() + " → " + next.active.label())
                for (e in next.active.added.takeLast(piece.events.size)) Small(e.title + " · " + com.whitemoon319.ocvault.ui.timeline.stampText(next.active.axis(c.main).eras,e.stamp))
                Actions {
                    TextButton(tr(R.string.label_cancel), { review = null })
                    Apply(if (move) R.string.mt_move else R.string.mt_copy,"attach-piece",!c.busy) { c.commit(true) { next } }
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
    var reader by remember(selected) { mutableStateOf(false) }
    if (!reader) {
        Section(tr(R.string.mt_article))
        ChoiceList("chapter",chapters.map { it.id to it.title.ifBlank { it.id.take(8) } },setOf(selected)) { selected=it }
    }
    val article = chapters.find { it.id == selected } ?: return Small(tr(R.string.mt_missing))
    val items = c.studio.scenes.filter { it.article == selected }
    if (items.isNotEmpty()) {
        Section(tr(R.string.mt_scenes))
        ReadingPanel(c.vm, b, c.busy, selected)
        if (items.map { it.at.line }.distinct().size > 1) Small(tr(R.string.mt_mixed))
        Actions {
            Pick(tr(R.string.mt_author_mode),!reader,"scene-author") { reader=false }
            Pick(tr(R.string.mt_reader),reader,"scene-reader") { reader=true }
        }
        val mask = remember(reader,items,c.main,c.live,b) {
            if (reader) b.readerMask(c.main,c.live,items.filter { !it.revealed || it.revealChapter != null })
            else { label: String -> label }
        }
        if (reader) Text(mask(article.title))
        for ((i, scene) in items.withIndex()) {
            val line = b.line(scene.at.line)
            val fresh = scene.at.current(b, c.main) && (scene.original == null || scene.original in article.scenes)
            if (!fresh && reader) {
                Small(tr(R.string.mt_changed))
                continue
            }
            Text("${i + 1} · " + mask(scene.title))
            if (reader && scene.observedAs.isNotBlank() && (!scene.revealed || scene.revealChapter != null)) Small(mask(scene.observedAs))
            if (scene.viewpoint != null && (!reader || scene.revealed && scene.revealChapter == null)) {
                val names = remember(line, c.main, c.live, scene.at) { b.localNames(c.main,line, scene.at.event, c.live) }
                Small(names[scene.viewpoint] ?: tr(R.string.mt_missing))
            }
            if (!reader) {
                Small(line.label() + " · " + scene.at.event.caption(line.axis(c.main)))
                if (!fresh) Small(tr(R.string.mt_changed))
                key(scene.id) { SceneCorrection(c,scene,chapters.filter { it.workId == article.workId }) }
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
        event?.let { b.localNames(c.main,c.line, it, c.live) }.orEmpty()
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

@Composable private fun SceneCorrection(c: DeskContext, scene: LineScene, chapters: List<Article>) {
    var open by remember(scene) { mutableStateOf(false) }
    if (!open) return TextButton(tr(R.string.mt_edit_link), { open = true })
    var name by remember { mutableStateOf(scene.title) }
    var point by remember { mutableStateOf(scene.at) }
    var alias by remember { mutableStateOf(scene.observedAs) }
    var reveal by remember { mutableStateOf(scene.revealed) }
    var chapter by remember { mutableStateOf(scene.revealChapter) }
    var viewpoint by remember { mutableStateOf(scene.viewpoint) }
    Input(name,tr(R.string.mt_scene_name),"edit-scene") { name = it }
    EventPicks(c.line,c.main,point.event,"scene-relink") { point = Focus(c.book.selected,it); viewpoint=null; reveal=false;chapter=null }
    val people = c.book.localNames(c.main,c.book.line(point.line),point.event,c.live)
    Names(c.copyNames(people),setOfNotNull(viewpoint),"viewpoint") { viewpoint = it.takeUnless { it==viewpoint }; reveal = false;chapter=null }
    Input(alias,tr(R.string.mt_alias),"scene-alias") { if (it.length <= 100) alias=it }
    var witness by remember(point,viewpoint) { mutableStateOf(scene.witness.takeIf { scene.at==point && scene.viewpoint==viewpoint }) }
    var corrected by remember(witness,point) { mutableStateOf(scene.corrected.takeIf { witness==scene.witness && point==scene.at }) }
    if (viewpoint != null && alias.isNotBlank()) {
        Small(tr(R.string.mt_observer_hint))
        Names(c.copyNames(people),setOfNotNull(witness),"witness") { witness = it.takeUnless { it==witness } }
        if (witness != null) {
            Small(tr(R.string.mt_correction))
            val timeline=c.book.line(point.line).axis(c.main)
            val rows=timeline.chronological()
            Actions { for (event in rows.drop(rows.indexOf(point.event)+1)) Pick(event.caption(timeline),corrected==event,"correction-${event.id}") {
                corrected = event.takeUnless { it==corrected }
            } }
        }
    }
    if (viewpoint != null) Pick(tr(R.string.mt_reveal),reveal) { reveal = !reveal }
    if (reveal) {
        Small(tr(R.string.mt_reveal_chapter))
        Actions { for (row in chapters) Pick(row.title,chapter == row.id) { chapter = row.id.takeUnless { it == chapter } } }
    }
    val observer = witness?.takeIf { alias.isNotBlank() && viewpoint != null }
    val next = scene.copy(title=name.trim(),at=point,observedAs=alias,viewpoint=viewpoint,revealed=reveal,
        witness=observer,corrected=corrected?.takeIf { observer != null },
        revealChapter=chapter.takeIf { reveal },original=scene.original?.takeIf { it in chapters.single { a -> a.id == scene.article }.scenes })
    var removing by remember { mutableStateOf(false) }
    Actions {
        TextButton(tr(R.string.label_cancel), { open = false })
        Apply(R.string.mt_save_link,"update-scene",!c.busy && name.isNotBlank() && next.at.current(c.book,c.main) && (viewpoint == null || viewpoint in people)) {
            c.commit { c.book.reviseScene(c.main,scene,next) }
        }
        if (!removing) TextButton(tr(R.string.label_delete), { removing=true }) else Apply(R.string.mt_remove_scene,"remove-scene",!c.busy) {
            c.commit { c.book.reviseScene(c.main,scene,null) }
        }
    }
}

@Composable private fun ClipChoice.label() = tr(when (this) {
    ClipChoice.Keep -> R.string.mt_keep_origin
    ClipChoice.Follow -> R.string.mt_follow_one
    ClipChoice.Pending -> R.string.mt_pending_link
})
