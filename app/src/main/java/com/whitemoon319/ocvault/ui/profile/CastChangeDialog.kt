package com.whitemoon319.ocvault.ui.profile

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.whitemoon319.ocvault.R
import com.whitemoon319.ocvault.data.model.Oc
import com.whitemoon319.ocvault.ui.VaultViewModel
import com.whitemoon319.ocvault.ui.design.*
import com.whitemoon319.ocvault.ui.text.tr
import com.whitemoon319.ocvault.ui.theme.OpaqueTheme

@Composable
internal fun CastChangeDialog(
    vm: VaultViewModel, expected: List<Oc>, destination: String?, title: String, message: String,
    dismiss: () -> Unit, saved: () -> Unit,
) = OpaqueTheme {
    var references by remember(expected) { mutableStateOf<List<String>?>(null) }
    var failed by remember(expected) { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    LaunchedEffect(expected) {
        references = vm.ocReferences(expected)
        failed = references == null
    }
    OcDialog(onDismissRequest = { if (!busy) dismiss() }, title = { Text(title) }, text = {
        Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState())) {
            Text(message)
            when {
                failed -> Text(tr(R.string.hub_changed))
                references == null -> Text(tr(R.string.ed_loading))
                !references.isNullOrEmpty() -> {
                    Text(tr(R.string.cast_references))
                    references.orEmpty().forEach { Text(it) }
                }
            }
        }
    }, confirmButton = {
        TextButton(tr(if (destination == null) R.string.label_delete else R.string.bulk_move), {
            busy = true
            vm.changeCast(expected, destination) { ok ->
                busy = false
                if (ok) saved() else failed = true
            }
        }, enabled = !busy && !failed && references?.isEmpty() == true)
    }, dismissButton = { TextButton(tr(R.string.label_cancel), dismiss, enabled = !busy) })
}
