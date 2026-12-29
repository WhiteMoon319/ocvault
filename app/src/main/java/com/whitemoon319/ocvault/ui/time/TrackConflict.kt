package com.whitemoon319.ocvault.ui.time

import androidx.compose.runtime.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import kotlinx.serialization.encodeToString
import com.whitemoon319.ocvault.R
import com.whitemoon319.ocvault.data.db.ConflictEntity
import com.whitemoon319.ocvault.data.time.*
import com.whitemoon319.ocvault.ui.design.*
import com.whitemoon319.ocvault.ui.text.tr
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private enum class Resolution { Review, Local, Server }

/** A compressed book cannot be compared field by field. Keep the decision tied to both exact payloads. */
@Composable internal fun TrackConflict(conflict: ConflictEntity, local: () -> Unit, remote: () -> Unit, merge: (String) -> Unit = {}) {
    var sides by remember(conflict) { mutableStateOf<Pair<ProjectLines?, ProjectLines?>?>(null) }
    val app = androidx.compose.ui.platform.LocalContext.current.applicationContext as? com.whitemoon319.ocvault.OcApp
    var retry by remember(conflict) { mutableIntStateOf(0) }
    val blocks = remember(app) { app?.db?.items()?.observeBlockCount(app.repo.uid) }
    val count = blocks?.collectAsState(initial = -1)?.value
    LaunchedEffect(conflict, count, retry) {
        val loaded = sides
        if (loaded != null && (loaded.first != null || conflict.localDeleted) &&
            (loaded.second != null || conflict.serverDeleted)) return@LaunchedEffect
        sides = withContext(Dispatchers.Default) {
            suspend fun decode(text: String) = runCatching {
                if (app == null) TimeTrack.read(conflict.itemId,text) else app.db.items().readBook(app.repo.uid,conflict.itemId,text)
            }.getOrNull()
            decode(conflict.localPayload) to decode(conflict.serverPayload)
        }
    }
    Section(tr(R.string.mt_home))
    val pair = sides ?: return LinearProgressIndicator()
    Small(pair.first?.projectId ?: pair.second?.projectId ?: conflict.itemId)
    Small(tr(R.string.mt_candidate_hint))
    val here = pair.first
    val there = pair.second
    StudioCard {
        Text(tr(R.string.mt_candidate_here),style=MaterialTheme.typography.titleMedium)
        if (conflict.localDeleted) Small(tr(R.string.conf_deleted_local))
        if (here != null) Candidate(here, there) else if (!conflict.localDeleted) Small(tr(R.string.mt_slice_error))
    }
    StudioCard {
        Text(tr(R.string.mt_candidate_there),style=MaterialTheme.typography.titleMedium)
        if (conflict.serverDeleted) Small(tr(R.string.conf_deleted_remote))
        if (there != null) Candidate(there, here) else if (!conflict.serverDeleted) Small(tr(R.string.mt_slice_error))
    }
    if ((!conflict.localDeleted && here == null) || (!conflict.serverDeleted && there == null)) {
        Small(tr(R.string.mt_pending_blocks))
        TextButton(tr(R.string.trial_retry), { retry++ }, Modifier.testTag("retry-candidates"))
        return
    }
    Small(tr(R.string.mt_both_saved))
    var mode by remember(conflict) { mutableStateOf<Resolution?>(null) }
    Actions {
        if (here!=null && there!=null && !conflict.localDeleted && !conflict.serverDeleted)
            Pick(tr(R.string.mt_merge_review),mode == Resolution.Review,"compare-range") { mode = Resolution.Review }
        if (here!=null || conflict.localDeleted) Pick(tr(R.string.conf_keep_local),mode == Resolution.Local,"choose-local") { mode = Resolution.Local }
        if (there!=null || conflict.serverDeleted) Pick(tr(R.string.conf_keep_server),mode == Resolution.Server,"choose-remote") { mode = Resolution.Server }
    }
    if (mode == Resolution.Local || mode == Resolution.Server) {
        StudioCard {
            Text(tr(if (mode == Resolution.Local) R.string.conf_keep_local else R.string.conf_keep_server),style=MaterialTheme.typography.titleMedium)
            Small(tr(R.string.mt_whole_side))
            Actions {
                TextButton(tr(R.string.label_cancel),{mode = null})
                Apply(R.string.mt_confirm_version,"choose-complete") { if (mode == Resolution.Local) local() else remote() }
            }
        }
    }
    if (mode != Resolution.Review) return
    if (here != null && there != null && !conflict.localDeleted && !conflict.serverDeleted) {
        var first by remember(conflict) { mutableStateOf(if (here.studio.end == 0) "0" else "1") }
        var last by remember(conflict) { mutableStateOf(here.studio.end.toString()) }
        var chosen by remember(conflict) { mutableStateOf(emptySet<String>()) }
        val diffs=remember(here,there) { here.studio.imageDifferences(there.studio) }
        var images by remember(conflict) { mutableStateOf(emptyMap<String,ImageChoice>()) }
        if (diffs.isNotEmpty()) ImageChoices(diffs,images,here,there) { id,value -> images=images+(id to value) }
        StudioHeading(tr(R.string.mt_range_selection))
        Small(tr(R.string.mt_range_hint))
        for (line in there.lines.filter { remoteLine -> here.lines.any { it.id == remoteLine.id && it != remoteLine } }) {
            Pick(line.label(),line.id in chosen,"merge-${line.id}") {
                chosen = if (line.id in chosen) chosen - line.id else chosen + line.id
            }
        }
        Input(first,tr(R.string.mt_range_start),"merge-from") { first = it }
        Input(last,tr(R.string.mt_range_end),"merge-to") { last = it }
        var remoteClock by remember(conflict) { mutableStateOf(false) }
        var records by remember(conflict) { mutableStateOf(emptySet<String>()) }
        if (here.studio.nodes != there.studio.nodes) {
            Section(tr(R.string.mt_clock))
            for (n in 0 until maxOf(here.studio.end,there.studio.end)) {
                val localNode=here.studio.nodes.getOrNull(n)
                val otherNode=there.studio.nodes.getOrNull(n)
                if (localNode != otherNode) {
                    Small(tr(R.string.mt_node,n+1))
                    for (line in (here.lines+there.lines).distinctBy { it.id }) {
                        val a=localNode?.ticks?.get(line.id)
                        val b=otherNode?.ticks?.get(line.id)
                        val x=localNode?.events?.find { it.line==line.id }?.event?.title
                        val y=otherNode?.events?.find { it.line==line.id }?.event?.title
                        if (a!=b || x!=y) Small(line.label()+" · "+listOfNotNull(a?.let { tr(R.string.mt_hours,it) } ?: "—",x).joinToString(" · ")+
                            " → "+listOfNotNull(b?.let { tr(R.string.mt_hours,it) } ?: "—",y).joinToString(" · "))
                    }
                }
            }
            Pick(tr(R.string.mt_cloud_clock),remoteClock) { remoteClock=!remoteClock }
        }
        val localLabels=here.studio.recordLabels() - here.studio.links.filter { it.projection }.map { it.id }.toSet()
        val cloudLabels=there.studio.recordLabels() - there.studio.links.filter { it.projection }.map { it.id }.toSet()
        if (here.studio != there.studio && cloudLabels.isNotEmpty()) {
            Small(tr(R.string.mt_cloud_items))
            for ((id,label) in cloudLabels) if (id in localLabels) Pick(localLabels.getValue(id) + " → " + label,
                id in records,"cloud-$id") { records = records.flip(id) } else Small("+ " + label)
        }
        val pick = TrackSelection(first.toIntOrNull() ?: -1,last.toIntOrNull() ?: -1,chosen,remoteClock,records,images)
        val combined = remember(here,there,pick) { runCatching { here.resolveRange(there,pick) }.getOrNull() }
        if (combined == null) Small(tr(R.string.mt_range_invalid)) else {
            StudioCard {
                Text(tr(R.string.mt_after_merge),style=MaterialTheme.typography.titleMedium)
                Candidate(combined,here)
                if (diffs.isNotEmpty()) Small(tr(R.string.mt_image_total,combined.studio.links.count { it.projection },
                    combined.studio.links.sumOf { it.image?.learned?.size ?: 0 }))
                Apply(R.string.mt_range_apply,"commit-range") { merge(trialJson.encodeToString(pick)) }
            }
        }
    }
}

@Composable internal fun ImageChoices(diffs: Map<String,Pair<Encounter?,Encounter?>>, choices: Map<String,ImageChoice>,
    localBook: ProjectLines? = null, serverBook: ProjectLines? = null, change: (String,ImageChoice) -> Unit) {
    StudioHeading(tr(R.string.mt_image_disputes))
    Small(tr(R.string.mt_image_disputes_note))
    for ((id,sides) in diffs) key(id) {
        val choice=choices[id] ?: ImageChoice.Omit
        StudioCard {
            Text((sides.first ?: requireNotNull(sides.second)).caption,style=MaterialTheme.typography.titleMedium)
            for ((title,item) in listOf(R.string.mt_candidate_here to sides.first,R.string.mt_candidate_there to sides.second)) {
                val status=if (item==null) tr(R.string.mt_image_absent) else tr(R.string.mt_image_audience,item.viewers.size,item.image?.learned?.size ?: 0)
                Text(tr(title),style=MaterialTheme.typography.labelLarge,color=MaterialTheme.colorScheme.primary)
                Small(status)
                if (item!=null) {
                    val source=if (title==R.string.mt_candidate_here) localBook else serverBook
                    if (sides.first?.caption!=sides.second?.caption && item!=sides.first && sides.first!=null) Text(item.caption)
                    source?.let { book ->
                        val track=book.line(item.to.line)
                        Small(book.line(item.from.line).label()+" → "+track.label()+" · "+item.to.event.title)
                        for (id in item.viewers) {
                            val name=track.base?.facts?.people?.find { it.id==id }?.name ?: track.base?.people?.get(id)?.name ?: id.take(12)
                            val learned=item.image?.learned?.get(id)
                            Small("·  "+name+" · "+if (learned==null) tr(R.string.mt_view_only) else tr(R.string.mt_learned_at,learned.title))
                        }
                        item.image?.expires?.let { Small(tr(R.string.mt_until_event)+" · "+it.title) }
                    }
                }
            }
            Actions {
                Pick(tr(R.string.mt_image_omit),choice==ImageChoice.Omit,"omit-$id") { change(id,ImageChoice.Omit) }
                if (sides.first!=null) Pick(tr(R.string.mt_image_use_local),choice==ImageChoice.Local,"local-$id") { change(id,ImageChoice.Local) }
                if (sides.second!=null) Pick(tr(R.string.mt_image_use_server),choice==ImageChoice.Server,"remote-$id") { change(id,ImageChoice.Server) }
            }
            if (choice!=ImageChoice.Omit) Text(tr(R.string.mt_image_restore_note),color=MaterialTheme.colorScheme.error,
                modifier=Modifier.testTag("restore-alert-$id"),style=MaterialTheme.typography.bodyMedium)
        }
    }
}

@Composable private fun Candidate(book: ProjectLines, peer: ProjectLines?) {
    val studio = book.studio
    Text(tr(R.string.mt_candidate_counts, book.lines.size, studio.end, studio.acts.size, studio.scenes.size))
    val other = remember(peer) { peer?.lines.orEmpty().associateBy { it.id } }
    for (line in book.lines) if (other[line.id] != line) {
        Small(line.label() + " · " + tr(R.string.mt_candidate_line, line.added.size, line.clips.size, line.versions.size))
        line.ending?.let { Small(it.text.take(120)) }
    }
    val competing = remember(peer) { peer?.studio?.acts.orEmpty().associateBy { it.id } }
    val diff = remember(studio, competing) { studio.acts.filter { competing[it.id] != it } }
    var count by remember(book) { mutableIntStateOf(8) }
    val names = book.lines.associate { it.history to it.label() }
    fun who(body: BodyRef): String {
        val line = book.byHistory(body.history)
        val name = line.base?.facts?.people?.find { it.id == body.id }?.name ?: line.base?.people?.get(body.id)?.name
        return names[body.history] + " · " + (name ?: body.id)
    }
    for (act in diff.take(count)) {
        Small(tr(R.string.mt_node, act.node) + " · " + tr(moves.getValue(act.move)))
        Text(who(act.body) + (act.other?.let { " → " + who(it) } ?: ""))
    }
    if (diff.size > count) TextButton("+ ${minOf(8, diff.size - count)}", { count += 8 })
}
