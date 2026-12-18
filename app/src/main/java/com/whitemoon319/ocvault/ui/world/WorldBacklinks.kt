package com.whitemoon319.ocvault.ui.world

import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import com.whitemoon319.ocvault.ui.theme.Spacing
import androidx.compose.runtime.*
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.whitemoon319.ocvault.R
import com.whitemoon319.ocvault.data.model.*
import com.whitemoon319.ocvault.ui.VaultViewModel
import com.whitemoon319.ocvault.ui.design.TextButton
import com.whitemoon319.ocvault.ui.roleplay.encodeStamp
import com.whitemoon319.ocvault.ui.text.tr

internal fun worldHubRoute(root: String, focus: String, at: Stamp? = null): String =
    "world-hub/${Uri.encode(root)}/${Uri.encode(focus)}" +
        if (at == null) "" else "?at=${Uri.encode(encodeStamp(at))}"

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
    val roots = index.find(id, related)
    if (roots.isEmpty()) return
    Column(verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
        roots.forEach { w ->
            TextButton(tr(R.string.hub_related) + " · " + w.title.ifBlank { tr(R.string.ed_untitled) }, {
                open(worldHubRoute(w.id, id, at))
            })
        }
    }
}
