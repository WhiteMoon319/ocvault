package com.whitemoon319.ocvault.ui.time

import androidx.compose.runtime.*
import kotlinx.serialization.encodeToString
import com.whitemoon319.ocvault.R
import com.whitemoon319.ocvault.data.db.ConflictEntity
import com.whitemoon319.ocvault.data.time.*
import com.whitemoon319.ocvault.ui.design.*
import com.whitemoon319.ocvault.ui.text.tr
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** A compressed book cannot be compared field by field. Keep the decision tied to both exact payloads. */
@Composable internal fun TrackConflict(conflict: ConflictEntity, local: () -> Unit, remote: () -> Unit, merge: (String) -> Unit = {}) {
    var sides by remember(conflict) { mutableStateOf<Pair<ProjectLines?, ProjectLines?>?>(null) }
    val app = androidx.compose.ui.platform.LocalContext.current.applicationContext as? com.whitemoon319.ocvault.OcApp
    LaunchedEffect(conflict) {
        sides = withContext(Dispatchers.Default) {
            suspend fun decode(text: String) = runCatching {
                if (app == null) TimeTrack.read(conflict.itemId,text) else app.db.items().readBook(app.repo.uid,conflict.itemId,text)
            }.getOrNull()
            decode(conflict.localPayload) to decode(conflict.serverPayload)
        }
    }
    Section(tr(R.string.mt_home))
    val pair = sides ?: return androidx.compose.material3.LinearProgressIndicator()
    Text(pair.first?.projectId ?: pair.second?.projectId ?: conflict.itemId)
    Small(tr(R.string.mt_candidate_hint))
    val here = pair.first
    val there = pair.second
    Section(tr(R.string.mt_candidate_here))
    if (conflict.localDeleted) Small(tr(R.string.conf_deleted_local))
    if (here != null) Candidate(here, there) else if (!conflict.localDeleted) Small(tr(R.string.mt_slice_error))
    Section(tr(R.string.mt_candidate_there))
    if (conflict.serverDeleted) Small(tr(R.string.conf_deleted_remote))
    if (there != null) Candidate(there, here) else if (!conflict.serverDeleted) Small(tr(R.string.mt_slice_error))
    Small(tr(R.string.mt_both_saved))
    if (here != null && there != null && !conflict.localDeleted && !conflict.serverDeleted) {
        var first by remember(conflict) { mutableStateOf(if (here.studio.end == 0) "0" else "1") }
        var last by remember(conflict) { mutableStateOf(here.studio.end.toString()) }
        var chosen by remember(conflict) { mutableStateOf(emptySet<String>()) }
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
                if (localNode != otherNode) Small(tr(R.string.mt_node,n+1) + " · " +
                    (localNode?.ticks?.values?.joinToString() ?: "—") + " → " + (otherNode?.ticks?.values?.joinToString() ?: "—"))
            }
            Pick(tr(R.string.mt_cloud_clock),remoteClock) { remoteClock=!remoteClock }
        }
        val localLabels=here.studio.recordLabels()
        val cloudLabels=there.studio.recordLabels()
        if (here.studio != there.studio && cloudLabels.isNotEmpty()) {
            Small(tr(R.string.mt_cloud_items))
            for ((id,label) in cloudLabels) if (id in localLabels) Pick(localLabels.getValue(id) + " → " + label,
                id in records,"cloud-$id") { records = records.flip(id) } else Small("+ " + label)
        }
        val pick = TrackSelection(first.toIntOrNull() ?: -1,last.toIntOrNull() ?: -1,chosen,remoteClock,records)
        val combined = remember(here,there,pick) { runCatching { here.resolveRange(there,pick) }.getOrNull() }
        if (combined == null) Small(tr(R.string.mt_range_invalid)) else {
            Candidate(combined,here)
            TextButton(tr(R.string.mt_range_apply), { merge(trialJson.encodeToString(pick)) })
        }
    }
    Actions {
        TextButton(tr(R.string.conf_keep_local), local, enabled = here != null || conflict.localDeleted)
        TextButton(tr(R.string.conf_keep_server), remote, enabled = there != null || conflict.serverDeleted)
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
