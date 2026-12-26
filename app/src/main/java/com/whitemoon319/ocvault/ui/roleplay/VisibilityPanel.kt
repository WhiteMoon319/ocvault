package com.whitemoon319.ocvault.ui.roleplay

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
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
import kotlinx.serialization.json.Json
import java.security.MessageDigest

internal fun detailVersion(detail: Detail): String = MessageDigest.getInstance("SHA-256")
    .digest(Json.encodeToString(Detail.serializer(), detail).toByteArray()).contentToString()

internal enum class VisibilityFilter(val label: Int) {
    All(R.string.rp_filter_all), Restricted(R.string.rp_filter_limited), Hidden(R.string.rp_vis_hidden),
    Profile(R.string.rp_filter_other), Knowledge(R.string.slice_knowledge), Relations(R.string.slice_relations),
    World(R.string.slice_world), Events(R.string.rp_filter_event);

    fun matches(kind: TraitKind, rule: PlayVisibility) = when (this) {
        All -> true
        Restricted -> rule != PlayVisibility()
        Hidden -> rule.hidden
        Profile -> kind == TraitKind.Role || kind == TraitKind.Subtitle || kind == TraitKind.Field
        Knowledge -> kind == TraitKind.Fact || kind == TraitKind.Belief
        Relations -> kind == TraitKind.Relation
        World -> kind == TraitKind.World
        Events -> kind == TraitKind.Event
    }
}

internal class VisibilityState(
    val query: MutableState<String>, val filter: MutableState<VisibilityFilter>,
    val editing: MutableState<String?>, val editVersion: MutableState<String?>, val rows: List<Detail>,
)

@Composable
internal fun rememberVisibilityState(archive: CharacterArchive, cast: Casting?): VisibilityState {
    val query = rememberSaveable { mutableStateOf("") }
    val filter = rememberSaveable { mutableStateOf(VisibilityFilter.All) }
    val editing = rememberSaveable { mutableStateOf<String?>(null) }
    val editVersion = rememberSaveable { mutableStateOf<String?>(null) }
    val rules = archive.subject.playVisibility
    val rows = remember(cast, rules, query.value, filter.value) {
        val needle = query.value.trim()
        cast?.options.orEmpty().filter {
            filter.value.matches(it.kind, rules[it.ruleKey] ?: PlayVisibility()) &&
                (it.label.contains(needle, true) || it.text.contains(needle, true))
        }
    }
    return VisibilityState(query, filter, editing, editVersion, rows)
}

@Composable
internal fun VisibilityDraft(vm: VaultViewModel, archive: CharacterArchive, cast: Casting?, state: VisibilityState) {
    val key = state.editing.value ?: return
    val current = cast?.options?.firstOrNull { it.ruleKey == key }
    val rule = archive.subject.playVisibility[key] ?: PlayVisibility()
    val savedRule = rememberSaveable(key) { Json.encodeToString(PlayVisibility.serializer(), rule) }
    val old = remember(savedRule) { Json.decodeFromString(PlayVisibility.serializer(), savedRule) }
    // Keep a fingerprint, not the entire world entry, in the activity state.
    val version = remember(current) { current?.let(::detailVersion) }
    val expected = state.editVersion.value
    VisibilityEditor(vm, archive, cast, current, old, version == null || version != expected || rule != old) {
        state.editing.value = null
    }
}

internal fun LazyListScope.visibilityRows(archive: CharacterArchive, cast: Casting, state: VisibilityState) {
    val eras = archive.timeline.eras
    val clock = SliceClock(archive.timeline, cast.anchor)
    val safe = cast.withoutDisputedFields(com.whitemoon319.ocvault.data.model.DayIndex(archive.timeline)
        .disputedFields(clock::includes))
    val eligible = safe?.restrict(archive.subject.playVisibility, clock)
    item("visibilityHint") {
        Column(verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
            Hint(tr(R.string.rp_vis_intro))
            TextField(state.query.value, { state.query.value = it }, Modifier.fillMaxWidth(),
                label = tr(R.string.search_title), singleLine = true)
            Actions {
                VisibilityFilter.entries.forEach { option ->
                    OcFilterChip(state.filter.value == option, { state.filter.value = option }, { Text(tr(option.label)) })
                }
            }
        }
    }
    if (state.rows.isEmpty()) item("noOptions") {
        Hint(tr(if (cast.options.isEmpty()) R.string.slice_empty else R.string.search_empty_hint))
    }
    items(state.rows) { detail ->
        val rule = archive.subject.playVisibility[detail.ruleKey] ?: PlayVisibility()
        val partner = cast.contacts.firstOrNull { it.id == rule.partnerId }
        Column(Modifier.fillMaxWidth().clickable(onClickLabel = tr(R.string.rp_visibility)) {
            state.editVersion.value = detailVersion(detail)
            state.editing.value = detail.ruleKey
        }.padding(vertical = Spacing.sm),
            verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
            val status = when {
                safe == null -> R.string.point_name_dispute
                detail !in safe.options -> R.string.point_dispute
                rule.hidden -> R.string.rp_vis_hidden
                rule.partnerId != null && (rule.partnerId.isBlank() || partner == null) -> R.string.rp_vis_missing
                !clock.active(rule.from, rule.until) -> R.string.rp_vis_inactive
                detail !in eligible?.options.orEmpty() -> R.string.rp_vis_inactive
                else -> R.string.rp_vis_active
            }
            DetailHeading(detail)
            Text(detail.label, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (detail.text.isNotBlank()) Text(detail.text, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Hint(tr(status))
            rule.from?.let { Hint(tr(R.string.rp_vis_from) + " · " + stampText(eras, it)) }
            rule.until?.let { Hint(tr(R.string.rp_vis_to) + " · " + stampText(eras, it)) }
            partner?.let { Hint(tr(R.string.rp_vis_bound, partnerLabel(cast, it))) }
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
    }
}

@Composable
private fun VisibilityEditor(
    vm: VaultViewModel, archive: CharacterArchive, cast: Casting?, detail: Detail?, old: PlayVisibility, stale: Boolean, close: () -> Unit,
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
    val selected = cast?.contacts?.firstOrNull { it.id == partner }
    val rule = PlayVisibility(hidden, decodeStamp(start), decodeStamp(end), partner)
    val issue = when {
        stale || cast == null -> R.string.rp_stale
        !SliceClock(eras, cast.anchor).valid(rule.from, rule.until) -> R.string.rp_vis_range
        rule.partnerId != null && (rule.partnerId.isBlank() || selected == null) -> R.string.rp_vis_missing
        else -> null
    }
    val editable = !busy && !stale && !failed
    val dismiss = guardedExit(old != rule, busy, close = close)
    OcDialog(
        onDismissRequest = dismiss,
        title = { Text(tr(R.string.rp_visibility)) },
        text = {
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                detail?.let { DetailText(it) }
                Actions {
                    OcFilterChip(!hidden, { hidden = false }, { Text(tr(R.string.rp_vis_allow)) }, enabled = editable)
                    OcFilterChip(hidden, { hidden = true }, { Text(tr(R.string.rp_vis_hidden)) }, enabled = editable)
                }
                if (!hidden || issue != null) {
                    StampField(tr(R.string.rp_vis_from), rule.from, eras, enabled = editable) { start = encodeStamp(it) }
                    StampField(tr(R.string.rp_vis_to), rule.until, eras, enabled = editable) { end = encodeStamp(it) }
                    Hint(tr(R.string.rp_vis_partner))
                    Box {
                        val label = when {
                            partner == null -> tr(R.string.rp_vis_any)
                            selected == null || selected.id.isBlank() -> tr(R.string.rp_vis_missing)
                            else -> partnerLabel(requireNotNull(cast), selected)
                        }
                        OcTextButtonEx(label, { menu = true }, enabled = editable)
                        OcDropdownMenu(menu && editable, { menu = false }) {
                            OcDropdownMenuItem({ Text(tr(R.string.rp_vis_any)) }, { partner = null; menu = false })
                            cast?.contacts?.forEach { contact ->
                                OcDropdownMenuItem({ Text(partnerLabel(cast, contact)) },
                                    { partner = contact.id; menu = false })
                            }
                        }
                    }
                }
                if (old != PlayVisibility()) OcTextButtonEx(tr(R.string.rp_vis_reset), {
                    hidden = false; start = encodeStamp(null); end = encodeStamp(null); partner = null
                }, enabled = editable)
                if (issue != null || failed) Text(tr(issue ?: R.string.rp_stale), color = MaterialTheme.colorScheme.error)
            }
        },
        confirmButton = {
            OcTextButtonEx(tr(R.string.action_save), {
                busy = true
                scope.launch {
                    failed = !runCatching { vm.changeVisibility(archive, requireNotNull(cast).anchor, requireNotNull(detail).ruleKey, rule) }.getOrDefault(false)
                    busy = false
                    if (!failed) close()
                }
            }, enabled = editable && issue == null && old != rule)
        },
        dismissButton = { OcTextButtonEx(tr(R.string.label_cancel), dismiss, enabled = !busy) },
    )
}

internal fun partnerLabel(cast: Casting, contact: Contact): String {
    val same = cast.contacts.filter { it.name == contact.name }
    return if (same.size == 1) contact.name else contact.name + " · " + contact.id.takeLast(8)
}
