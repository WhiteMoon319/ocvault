package com.whitemoon319.ocvault.ui.article

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.whitemoon319.ocvault.R
import com.whitemoon319.ocvault.data.model.*
import com.whitemoon319.ocvault.data.roleplay.SliceAnchor
import com.whitemoon319.ocvault.data.roleplay.worldsAt
import com.whitemoon319.ocvault.ui.VaultViewModel
import com.whitemoon319.ocvault.ui.design.*
import com.whitemoon319.ocvault.ui.relation.pairRoute
import com.whitemoon319.ocvault.ui.roleplay.sliceRoute
import com.whitemoon319.ocvault.ui.text.tr
import com.whitemoon319.ocvault.ui.theme.Spacing
import com.whitemoon319.ocvault.ui.timeline.*
import com.whitemoon319.ocvault.ui.world.worldHubRoute

/** Inline on phones so the cursor and the manuscript remain in the editor. */
@Composable
internal fun SceneReference(vm: VaultViewModel, axis: Timeline, scene: ChapterScene, linked: List<String>,
    close: () -> Unit, open: (String) -> Unit) {
    val people by vm.ocs.collectAsStateWithLifecycle()
    val relations by vm.relations.collectAsStateWithLifecycle()
    val worlds by vm.worlds.collectAsStateWithLifecycle()
    val tables by vm.countryReigns.collectAsStateWithLifecycle()
    val pid = axis.projectId
    val reading = remember(axis, scene, linked, people, relations) { SceneIndex(axis).reading(scene, linked, people, relations) }
    var detail by remember(axis, scene.id) { mutableStateOf<String?>(null) }
    Row(Modifier.fillMaxWidth().padding(horizontal = Spacing.md), verticalAlignment = Alignment.Top) {
        Column(Modifier.weight(1f).heightIn(max = 172.dp).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
            Text(listOf(scene.title, scene.place).filter { it.isNotBlank() }.joinToString(" · "),
                style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
            if (scene.note.isNotBlank()) Text(scene.note, style = MaterialTheme.typography.bodyMedium)
            scene.quote?.let { SceneQuote(vm, pid, it) }
            if (reading == null) {
                scene.eventId?.let { ReignHint(sceneLabels(axis)[it] ?: tr(R.string.plan_missing)) }
                ReignHint(tr(R.string.scene_nodate))
            } else {
                val at = reading.date
                val names = reading.cast.values.toList().ocOptions().toMap()
                ReignHint(TimelineMath.timelineStampLabel(axis.eras, at) + " · " + tr(R.string.scene_day))
                val countries = remember(axis, at, worlds, tables) {
                    val available = axis.worldsAt(worlds.filter { it.projectId == pid }, SliceAnchor(at)).associateBy { it.id }
                    tables.filter { it.projectId == pid }.mapNotNull { t -> available[t.countryId]?.let { it to ReignIndex(t, axis.eras) } }
                }
                EventReigns(ReignDisplay(countries) { id ->
                    val root = WorldTree(worlds.filter { it.projectId == pid }).rootById[id] ?: id
                    open(worldHubRoute(root, id, at))
                }, at)
                for (oc in reading.participants) {
                    val prefix = if (oc.id == scene.viewpointId) tr(R.string.scene_pov) + " · " else ""
                    ReignLink(prefix + listOfNotNull(names[oc.id], oc.role.takeIf { it.isNotBlank() }).joinToString(" · ")) {
                        open(sliceRoute(pid, oc.id, at))
                    }
                }
                for (r in reading.relations) {
                    val a = names[r.fromId].orEmpty()
                    val b = names[r.toId].orEmpty()
                    ReignLink("$a · ${r.typeList.joinToString(" / ")} · $b") { open(pairRoute(pid, r.fromId, r.toId, at)) }
                    if (r.fromAddress.isNotBlank()) ReignHint(tr(R.string.scene_address, a, b, r.fromAddress))
                    if (r.toAddress.isNotBlank()) ReignHint(tr(R.string.scene_address, b, a, r.toAddress))
                }
                val labels = axis.eventOptions().toMap()
                reading.events.forEachIndexed { i, e ->
                    if (i == 1) ReignHint(tr(R.string.scene_more))
                    ReignLink(labels[e.id].orEmpty()) { detail = e.id }
                }
            }
        }
        IconButton(close) { Icon(Icons.Outlined.Close, tr(R.string.label_close)) }
    }
    WorkDivider()
    detail?.let { EventDetails(axis, people, it) { detail = null } }
}
