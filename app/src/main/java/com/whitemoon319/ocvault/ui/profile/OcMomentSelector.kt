package com.whitemoon319.ocvault.ui.profile

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.whitemoon319.ocvault.R
import com.whitemoon319.ocvault.data.model.*
import com.whitemoon319.ocvault.ui.design.*
import com.whitemoon319.ocvault.ui.roleplay.*
import com.whitemoon319.ocvault.ui.text.tr
import com.whitemoon319.ocvault.ui.theme.OpaqueTheme
import com.whitemoon319.ocvault.ui.theme.Spacing
import com.whitemoon319.ocvault.ui.timeline.*

/** Shared by the two editors. Dates pick a list of sources, never an implicit last writer. */
@Composable
internal fun OcMomentSelector(
    axis: Timeline, target: String, label: String, active: EventEdit?,
    select: (Stamp?, String?) -> Unit, flush: () -> Boolean, clear: (EventEdit) -> Unit,
) {
    val index = remember(axis) { DayIndex(axis) }
    val ordered = remember(index) { index.sorted() }
    val rows = remember(ordered, target, active) {
        ordered.filter { target in it.overrides || it.id == active?.event?.id }.let { entries ->
            if (active == null || entries.any { it.id == active.event.id }) entries else entries + active.event
        }
    }
    var add by rememberSaveable(target) { mutableStateOf(false) }
    var choosing by rememberSaveable(target) { mutableStateOf(encodeStamp(null)) }
    var review by remember(target) { mutableStateOf(false) }
    val stale = active != null && active.expected != axis
    Column(verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
            OcFilterChip(active == null, { select(null, null) }, { Text(tr(R.string.tl_at_base)) })
            for (event in rows.distinctBy { it.id }) key(event.id) {
                OcFilterChip(active?.event?.id == event.id, { select(event.stamp, event.id) }, {
                    Text(stampText(axis.eras, event.stamp) + " · " + event.pointLabel())
                }, modifier = Modifier.testTag("edit-${event.id}"))
            }
            OcAssistChip(onClick = { if (flush()) add = true }, label = { Text(tr(R.string.tl_add_moment)) },
                leadingIcon = { Icon(Icons.Outlined.Add, null, Modifier.size(16.dp)) })
        }
        if (active != null) {
            Text(stampText(axis.eras, active.event.stamp) + " · " + active.event.pointLabel(),
                style = MaterialTheme.typography.titleSmall)
            ReignHint(tr(when {
                stale -> R.string.timeline_edit_failed
                active.unordered -> R.string.timeline_own_record
                active.simultaneous -> R.string.timeline_peer_record
                else -> R.string.tl_at_hint
            }), stale)
            if (target in active.event.overrides) OcTextButtonEx(tr(R.string.tl_clear_moment),
                onClick = { if (flush()) review = true }, modifier = Modifier.testTag("moment-clear-request"),
                enabled = !stale, contentColor = MaterialTheme.colorScheme.error)
        }
    }
    if (add) StampDialog(initial = null, eras = axis.eras, suggestions = ordered, onDismiss = { add = false },
        onConfirm = { day ->
            add = false
            if (index.sameDay(day).isEmpty()) select(day, null) else choosing = encodeStamp(day)
        })
    decodeStamp(choosing)?.let { day -> OpaqueTheme {
        val cancel = { choosing = encodeStamp(null) }
        ReignDialog(tr(R.string.timeline_choose_write), cancel) {
            Text(stampText(axis.eras, day))
            val same = index.sameDay(day).mapTo(hashSetOf()) { it.id }
            for (event in ordered.filter { it.id in same }.distinctBy { it.id }) key(event.id) {
                ReignLink(event.pointLabel()) { cancel(); select(event.stamp, event.id) }
            }
            if (index.records(day).isEmpty()) TextButton(tr(R.string.timeline_new_record), {
                cancel(); select(day, null)
            })
        }
    } }
    if (review && active != null) OpaqueTheme {
        val shown = remember { active }
        val close = { review = false }
        val valid = shown.expected == axis && shown === active
        OcDialog(onDismissRequest = close, title = { Text(tr(R.string.tl_clear_moment_title, label)) }, text = {
            Column(Modifier.heightIn(max = 360.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                Text(stampText(shown.expected.eras, shown.event.stamp) + " · " + shown.event.pointLabel())
                Text(tr(R.string.tl_clear_moment_body, shown.event.overrides[target].orEmpty().size))
                if (!valid) ReignHint(tr(R.string.point_changed), true)
            }
        }, confirmButton = {
            OcTextButtonEx(tr(R.string.tl_clear_moment_ok), { close(); clear(shown) },
                modifier = Modifier.testTag("moment-clear"), enabled = valid, contentColor = MaterialTheme.colorScheme.error)
        }, dismissButton = { TextButton(tr(R.string.tl_cancel), close, Modifier.testTag("moment-clear-cancel")) })
    }
}
