package com.whitemoon319.ocvault.ui.roleplay

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import com.whitemoon319.ocvault.R
import com.whitemoon319.ocvault.data.roleplay.*
import com.whitemoon319.ocvault.ui.design.*
import com.whitemoon319.ocvault.ui.text.tr
import com.whitemoon319.ocvault.ui.theme.Spacing

private val IdentityMode.title get() = when (this) {
    IdentityMode.Free -> R.string.rp_free
    IdentityMode.Stranger -> R.string.rp_stranger
    IdentityMode.Character -> R.string.rp_peer
}

@Composable
internal fun IdentityPicker(
    casting: Casting, mode: IdentityMode, peer: Contact?, enabled: Boolean,
    onMode: (IdentityMode) -> Unit, onPeer: (String) -> Unit,
) {
    var picking by rememberSaveable { mutableStateOf(false) }
    SectionTitle(tr(R.string.rp_identity))
    Actions {
        IdentityMode.entries.forEach { choice ->
            OcFilterChip(mode == choice, { onMode(choice) }, { Text(tr(choice.title)) }, enabled = enabled)
        }
    }
    if (mode == IdentityMode.Stranger) Hint(tr(R.string.rp_stranger_hint))
    if (mode != IdentityMode.Character) return
    OcTextButtonEx(peer?.let { partnerLabel(casting, it) } ?: tr(R.string.rp_peer_select), { picking = true }, enabled = enabled)
    peer?.age?.let { Hint(tr(R.string.slice_age, it)) }
    Hint(tr(if (casting.contacts.isEmpty()) R.string.rp_peer_none else R.string.rp_peer_hint))
    if (picking) {
        var query by rememberSaveable { mutableStateOf("") }
        val matches = remember(query, casting) {
            casting.contacts.filter { it.name.contains(query.trim(), ignoreCase = true) }
        }
        val duplicates = remember(matches) { matches.groupingBy { it.name }.eachCount() }
        val relations = remember(casting) { casting.options.groupBy { it.peerId } }
        OcDialog(
            onDismissRequest = { picking = false },
            title = { Text(tr(R.string.rp_peer_select)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                    TextField(query, { query = it }, Modifier.fillMaxWidth(),
                        label = tr(R.string.rp_peer_find), singleLine = true)
                    Column(Modifier.verticalScroll(rememberScrollState())) {
                        if (matches.isEmpty()) Hint(tr(R.string.rp_peer_none))
                        matches.forEach { contact ->
                            Column(Modifier.fillMaxWidth().clickable {
                                onPeer(contact.id)
                                picking = false
                            }.padding(vertical = Spacing.md)) {
                                Text(contact.name, style = MaterialTheme.typography.titleMedium)
                                contact.age?.let { Hint(tr(R.string.slice_age, it)) }
                                relations[contact.id].orEmpty().filter {
                                    casting.permits(it, Identity(IdentityMode.Character, contact = contact))
                                }.forEach { Hint(it.text) }
                                if (duplicates.getValue(contact.name) > 1) Hint(contact.id.takeLast(8))
                            }
                        }
                    }
                }
            },
            confirmButton = { OcTextButtonEx(tr(R.string.label_cancel), { picking = false }) },
        )
    }
}

@Composable
internal fun PartnerPreview(session: RoleplaySession) {
    val direct = session.persona.details.filter(session::isPartnerRelation)
    val deferred = session.lookup.filter(session::isPartnerRelation)
    if (direct.isEmpty() && deferred.isEmpty()) {
        Hint(tr(R.string.rp_peer_no_relation))
        return
    }
    SectionTitle(tr(R.string.rp_peer_view, session.persona.name, session.identity.contact?.name.orEmpty()))
    for (item in direct + deferred) {
        val mode = tr(if (item in deferred) R.string.rp_lookup_mode else R.string.rp_lookup_always)
        Text(item.text.ifBlank { item.label }, maxLines = 3, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
        Hint(listOfNotNull(mode, item.intensity?.let { tr(R.string.red_intensity, it) }).joinToString(" · "))
    }
    Hint(tr(R.string.rp_peer_direction))
}

@Composable
internal fun IdentityDetails(session: RoleplaySession) {
    val identity = session.identity
    if (session.template >= 2) {
        SectionTitle(tr(R.string.rp_identity))
        Text(identity.contact?.name ?: tr(identity.mode.title))
        identity.contact?.age?.let { Hint(tr(R.string.slice_age, it)) }
        if (identity.description.isNotBlank()) Text(identity.description)
    }
    if (session.persona.scene.isNotBlank()) Text(session.persona.scene)
    if (session.supplement.isNotBlank()) Text(session.supplement)
}
