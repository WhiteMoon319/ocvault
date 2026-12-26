package com.whitemoon319.ocvault.ui.roleplay

import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.whitemoon319.ocvault.R
import com.whitemoon319.ocvault.data.roleplay.*
import com.whitemoon319.ocvault.ui.VaultViewModel
import com.whitemoon319.ocvault.ui.design.*
import com.whitemoon319.ocvault.ui.text.tr
import com.whitemoon319.ocvault.ui.theme.Spacing
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map

@Composable
internal fun observeChanges(vm: VaultViewModel, session: RoleplaySession): SnapshotChanges? = key(session) {
    val compare = remember {
        vm.characters.observe(session.projectId, session.ocId).map { read ->
            if (read == ArchiveRead.Loading) null
            else session.review((read as? ArchiveRead.Ready)?.archive)
        }.flowOn(Dispatchers.Default)
    }
    compare.collectAsStateWithLifecycle(initialValue = null).value
}

@Composable
internal fun ChangedDetails(session: RoleplaySession, diff: SnapshotChanges, start: () -> Unit) {
    if (!diff.changed) return
    Hint(tr(R.string.rp_vis_frozen))
    val current = diff.current
    if (current == null) {
        Hint(tr(if (diff.boundaryChanged) R.string.point_chat_changed else R.string.point_permissions))
        OcTextButtonEx(tr(if (diff.boundaryChanged) R.string.point_reselect else R.string.point_regrant), start)
        return
    }
    Column(verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
        if (diff.profileChanged) {
            Hint(tr(R.string.rp_diff_old))
            Text(session.persona.name + " · " + session.era.name)
            session.persona.age?.let { Hint(tr(R.string.slice_age, it)) }
            Hint(tr(R.string.rp_diff_now))
            Text(current.name + " · " + current.era.name)
            current.age?.let { Hint(tr(R.string.slice_age, it)) }
        }
        if (diff.peerChanged) {
            Hint(tr(R.string.rp_diff_peer))
            val peer = current.contacts.singleOrNull { it.id == session.identity.contact?.id }
            Text(peer?.name ?: tr(R.string.rp_diff_gone))
            peer?.age?.let { Hint(tr(R.string.slice_age, it)) }
        }
        if (diff.sourcesChanged) Hint(tr(R.string.rp_diff_sources))
        diff.changes.forEach { change ->
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Hint(tr(R.string.rp_diff_old))
            DetailText(change.previous)
            Hint(tr(R.string.rp_diff_now))
            if (change.current == null) Text(tr(R.string.rp_diff_gone)) else DetailText(change.current)
        }
        OcTextButtonEx(tr(R.string.rp_diff_new), start)
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
    }
}
