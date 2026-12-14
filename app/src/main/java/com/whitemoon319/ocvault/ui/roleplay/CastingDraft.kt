package com.whitemoon319.ocvault.ui.roleplay

import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import com.whitemoon319.ocvault.data.roleplay.IdentityMode
import com.whitemoon319.ocvault.data.roleplay.RoleplaySession

/** Text belongs to the author. Selection indices belong only to the verified casting revision. */
internal class CastingDraft(
    val scene: MutableState<String>,
    val description: MutableState<String>,
    val supplement: MutableState<String>,
    val mode: MutableState<IdentityMode>,
    val peer: MutableState<String?>,
    val tools: MutableState<Boolean>,
) {
    fun changedFrom(previous: RoleplaySession?) =
        scene.value != previous?.persona?.scene.orEmpty() ||
            description.value != previous?.identity?.description.orEmpty() ||
            supplement.value != previous?.supplement.orEmpty() ||
            mode.value != (previous?.identity?.mode ?: IdentityMode.Free) ||
            peer.value != previous?.identity?.contact?.id || tools.value != (previous?.memoryTools ?: true)
}

@Composable
internal fun rememberCastingDraft(previous: RoleplaySession?) = CastingDraft(
    rememberSaveable { mutableStateOf(previous?.persona?.scene.orEmpty()) },
    rememberSaveable { mutableStateOf(previous?.identity?.description.orEmpty()) },
    rememberSaveable { mutableStateOf(previous?.supplement.orEmpty()) },
    rememberSaveable { mutableStateOf(previous?.identity?.mode ?: IdentityMode.Free) },
    rememberSaveable { mutableStateOf(previous?.identity?.contact?.id) },
    rememberSaveable { mutableStateOf(previous?.memoryTools ?: true) },
)

// An index has meaning only within its original casting. A reviewed revision
// starts empty so excluded or on-demand details can never become automatic.
internal inline fun openingOptions(refreshed: Boolean, defaults: () -> List<Int>): List<Int> =
    if (refreshed) emptyList() else defaults()
