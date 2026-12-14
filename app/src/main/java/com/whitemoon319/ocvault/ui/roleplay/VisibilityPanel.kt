package com.whitemoon319.ocvault.ui.roleplay

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import com.whitemoon319.ocvault.R
import com.whitemoon319.ocvault.data.model.PlayVisibility
import com.whitemoon319.ocvault.data.roleplay.*
import com.whitemoon319.ocvault.ui.VaultViewModel
import com.whitemoon319.ocvault.ui.design.*
import com.whitemoon319.ocvault.ui.text.tr
import com.whitemoon319.ocvault.ui.theme.Spacing
import com.whitemoon319.ocvault.ui.timeline.StampField
import com.whitemoon319.ocvault.ui.timeline.stampText
import kotlinx.coroutines.launch

internal fun LazyListScope.visibilityRows(vm: VaultViewModel, archive: CharacterArchive, cast: Casting) {
    val eras = archive.timeline.eras
    val clock = SliceClock(eras, cast.anchor)
    item("visibilityHint") { Hint(tr(R.string.rp_vis_intro)) }
    if (cast.options.isEmpty()) item("noOptions") { Hint(tr(R.string.slice_empty)) }
    itemsIndexed(cast.options, key = { i, _ -> "visibility-$i" }) { _, detail ->
        val rule = archive.subject.playVisibility[detail.ruleKey] ?: PlayVisibility()
        var edit by remember(archive, cast.anchor, detail) { mutableStateOf(false) }
        Column(Modifier.fillMaxWidth().clickable { edit = true }.padding(vertical = Spacing.sm),
            verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
            val status = when {
                rule.hidden -> R.string.rp_vis_hidden
                !clock.active(rule.from, rule.until) -> R.string.rp_vis_inactive
                else -> R.string.rp_vis_active
            }
            DetailHeading(detail)
            Text(detail.label, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (detail.text.isNotBlank()) Text(detail.text, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Hint(tr(status))
            rule.from?.let { Hint(tr(R.string.rp_vis_from) + " · " + stampText(eras, it)) }
            rule.until?.let { Hint(tr(R.string.rp_vis_to) + " · " + stampText(eras, it)) }
            rule.partnerId?.let { id ->
                val contact = cast.contacts.find { it.id == id }
                Hint(if (contact == null) tr(R.string.rp_vis_missing) else tr(R.string.rp_vis_bound, partnerLabel(cast, contact)))
            }
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        if (edit) VisibilityEditor(vm, archive, cast, detail, rule) { edit = false }
    }
}

@Composable
private fun VisibilityEditor(
    vm: VaultViewModel, archive: CharacterArchive, cast: Casting, detail: Detail, old: PlayVisibility, close: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val eras = archive.timeline.eras
    var hidden by rememberSaveable { mutableStateOf(old.hidden) }
    var start by rememberSaveable { mutableStateOf(encodeStamp(old.from)) }
    var end by rememberSaveable { mutableStateOf(encodeStamp(old.until)) }
    var partner by rememberSaveable { mutableStateOf(old.partnerId) }
    var menu by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    val selected = cast.contacts.firstOrNull { it.id == partner }
    val rule = PlayVisibility(hidden, decodeStamp(start), decodeStamp(end), partner)
    val issue = when {
        !SliceClock(eras, cast.anchor).valid(rule.from, rule.until) -> R.string.rp_vis_range
        rule.partnerId != null && selected == null -> R.string.rp_vis_missing
        else -> null
    }
    OcDialog(
        onDismissRequest = { if (!busy) close() },
        title = { Text(tr(R.string.rp_visibility)) },
        text = {
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                DetailText(detail)
                Actions {
                    OcFilterChip(!hidden, { hidden = false }, { Text(tr(R.string.rp_vis_allow)) }, enabled = !busy)
                    OcFilterChip(hidden, { hidden = true }, { Text(tr(R.string.rp_vis_hidden)) }, enabled = !busy)
                }
                if (!hidden || issue != null) {
                    StampField(tr(R.string.rp_vis_from), rule.from, eras, enabled = !busy) { start = encodeStamp(it) }
                    StampField(tr(R.string.rp_vis_to), rule.until, eras, enabled = !busy) { end = encodeStamp(it) }
                    Hint(tr(R.string.rp_vis_partner))
                    Box {
                        OcTextButtonEx(selected?.let { partnerLabel(cast, it) } ?: tr(R.string.rp_vis_any),
                            { menu = true }, enabled = !busy)
                        OcDropdownMenu(menu, { menu = false }) {
                            OcDropdownMenuItem({ Text(tr(R.string.rp_vis_any)) }, { partner = null; menu = false })
                            cast.contacts.forEach { contact ->
                                OcDropdownMenuItem({ Text(partnerLabel(cast, contact)) },
                                    { partner = contact.id; menu = false })
                            }
                        }
                    }
                }
                if (old != PlayVisibility()) OcTextButtonEx(tr(R.string.rp_vis_reset), {
                    hidden = false; start = encodeStamp(null); end = encodeStamp(null); partner = null
                }, enabled = !busy)
                if (issue != null || failed) Text(tr(issue ?: R.string.rp_stale), color = MaterialTheme.colorScheme.error)
            }
        },
        confirmButton = {
            OcTextButtonEx(tr(R.string.action_save), {
                busy = true
                scope.launch {
                    failed = !runCatching { vm.changeVisibility(archive, cast.anchor, detail.ruleKey, rule) }.getOrDefault(false)
                    busy = false
                    if (!failed) close()
                }
            }, enabled = !busy && issue == null && old != rule)
        },
        dismissButton = { OcTextButtonEx(tr(R.string.label_cancel), close, enabled = !busy) },
    )
}

internal fun partnerLabel(cast: Casting, contact: Contact): String {
    val same = cast.contacts.filter { it.name == contact.name }
    return if (same.size == 1) contact.name else contact.name + " · " + contact.id.takeLast(8)
}
