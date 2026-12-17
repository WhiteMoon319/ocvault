package com.whitemoon319.ocvault.ui.world

import android.net.Uri
import androidx.compose.runtime.*
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.whitemoon319.ocvault.R
import com.whitemoon319.ocvault.data.model.*
import com.whitemoon319.ocvault.ui.VaultViewModel
import com.whitemoon319.ocvault.ui.design.TextButton
import com.whitemoon319.ocvault.ui.roleplay.encodeStamp
import com.whitemoon319.ocvault.ui.text.tr

internal class WorldBacklinkIndex(worlds: List<WorldEntry>, notes: List<WorldNote>) {
    private val roots = WorldTree(worlds).rootById
    private val byId = worlds.associateBy { it.id }
    private val ref = notes.filter { roots[it.ownerId] == it.rootId }.flatMap { n ->
        listOfNotNull(n.targetId, n.sourceId, n.eventId).map { it to n.rootId }
    }.groupBy({ it.first }, { it.second })

    fun find(id: String, related: List<String>) =
        (related.mapNotNull(roots::get) + ref[id].orEmpty()).distinct().mapNotNull(byId::get)
}

@Composable
internal fun rememberBacklinks(vm: VaultViewModel): WorldBacklinkIndex {
    val worlds by vm.worlds.collectAsStateWithLifecycle()
    val notes by vm.worldNotes.collectAsStateWithLifecycle()
    return remember(worlds, notes) { WorldBacklinkIndex(worlds, notes) }
}

@Composable
internal fun WorldBacklinks(vm: VaultViewModel, id: String, at: Stamp?, related: List<String>, open: (String) -> Unit) =
    BacklinkRows(rememberBacklinks(vm), id, at, related, open)

@Composable
internal fun BacklinkRows(index: WorldBacklinkIndex, id: String, at: Stamp?, related: List<String>, open: (String) -> Unit) {
    index.find(id, related).forEach { w ->
        TextButton(tr(R.string.hub_related) + " · " + w.title.ifBlank { tr(R.string.ed_untitled) }, {
            open("world-hub/${Uri.encode(w.id)}/${Uri.encode(id)}?at=${Uri.encode(encodeStamp(at))}")
        })
    }
}
