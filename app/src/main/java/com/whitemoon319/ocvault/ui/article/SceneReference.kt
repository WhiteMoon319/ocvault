package com.whitemoon319.ocvault.ui.article

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.whitemoon319.ocvault.R
import com.whitemoon319.ocvault.data.model.*
import com.whitemoon319.ocvault.data.roleplay.SliceClock
import com.whitemoon319.ocvault.data.roleplay.worldsAt
import com.whitemoon319.ocvault.ui.VaultViewModel
import com.whitemoon319.ocvault.ui.design.*
import com.whitemoon319.ocvault.ui.relation.pairRoute
import com.whitemoon319.ocvault.ui.roleplay.pointLabel
import com.whitemoon319.ocvault.ui.roleplay.pointRoute
import com.whitemoon319.ocvault.ui.roleplay.pointSide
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
    var before by rememberSaveable(pid, scene.id, scene.eventId) { mutableStateOf(false) }
    var trial by rememberSaveable(pid, scene.id, scene.eventId) { mutableStateOf(false) }
    val reading = remember(axis, scene, linked, people, relations, before) {
        SceneIndex(axis).reading(scene, linked, people, relations, before)
    }
    val boundary = remember(axis, reading?.anchor) {
        reading?.anchor?.copy(before = false)?.let {
            it.stamp.toString() + "/" + SliceClock(axis, it).orderDigest()
        }
    }
    var reviewed by rememberSaveable(pid, scene.id, scene.eventId) { mutableStateOf(boundary) }
    val moved = reviewed != boundary
    var detail by remember(axis, scene.id) { mutableStateOf<String?>(null) }
    Row(Modifier.fillMaxWidth().padding(horizontal = Spacing.md), verticalAlignment = Alignment.Top) {
        Column(Modifier.weight(1f).heightIn(max = 172.dp).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
            Text(listOf(scene.title, scene.place).filter { it.isNotBlank() }.joinToString(" · "),
                style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
            if (scene.note.isNotBlank()) Text(scene.note, style = MaterialTheme.typography.bodyMedium)
            scene.quote?.let { SceneQuote(vm, pid, it) }
            if (moved) {
                ReignHint(tr(R.string.scene_boundary_changed), true)
                TextButton(tr(R.string.point_view), { reviewed = boundary; trial = false })
            } else if (reading == null) {
                scene.eventId?.let { ReignHint(sceneLabels(axis)[it] ?: tr(R.string.plan_missing)) }
                ReignHint(tr(R.string.scene_nodate))
            } else {
                val at = reading.date
                val names = reading.cast.values.toList().ocOptions().toMap()
                val anchor = reading.anchor
                val exact = anchor.eventId != null
                val clock = remember(axis, anchor) { SliceClock(axis, anchor) }
                ReignHint(pointLabel(axis, anchor))
                if (!exact) {
                    ReignHint(tr(R.string.point_unknown))
                    if (!before) ReignHint(tr(R.string.scene_day))
                }
                if (clock.between) ReignHint(tr(R.string.point_mid))
                Actions {
                    for (side in listOf(true, false)) OcFilterChip(before == side, { before = side }, {
                        Text(if (exact) pointSide(side) else tr(if (side) R.string.gp_before else R.string.gp_after))
                    })
                    if (remember(axis, at) { DayIndex(axis).sameDay(at).size > 1 }) {
                        TextButton(tr(R.string.point_test), { trial = true })
                    }
                }
                val countries = remember(axis, anchor, worlds, tables) {
                    val available = axis.worldsAt(worlds.filter { it.projectId == pid }, anchor).associateBy { it.id }
                    tables.filter { it.projectId == pid }.mapNotNull { t -> available[t.countryId]?.let { it to ReignIndex(t, axis.eras) } }
                }
                if (!before && !clock.between) EventReigns(ReignDisplay(countries) { id ->
                    val root = WorldTree(worlds.filter { it.projectId == pid }).rootById[id] ?: id
                    open(worldHubRoute(root, id, at))
                }, at)
                for (oc in reading.participants) {
                    val prefix = if (oc.id == scene.viewpointId) tr(R.string.scene_pov) + " · " else ""
                    ReignLink(prefix + listOfNotNull(names[oc.id], oc.role.takeIf { it.isNotBlank() }).joinToString(" · ")) {
                        open(pointRoute(pid, oc.id, anchor))
                    }
                }
                for (r in reading.relations) {
                    val a = names[r.fromId].orEmpty()
                    val b = names[r.toId].orEmpty()
                    val text = "$a · ${r.typeList.joinToString(" / ")} · $b"
                    if (before || clock.between) Text(text)
                    else ReignLink(text) { open(pairRoute(pid, r.fromId, r.toId, at)) }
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
    if (trial) scene.eventId?.let { DayOrderDialog(vm, axis, it, people, { trial = false }, preferredPerson = scene.viewpointId) }
    detail?.let { EventDetails(axis, people, it) { detail = null } }
}
