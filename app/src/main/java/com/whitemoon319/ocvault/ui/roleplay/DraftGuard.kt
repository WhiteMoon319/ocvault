package com.whitemoon319.ocvault.ui.roleplay

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import com.whitemoon319.ocvault.R
import com.whitemoon319.ocvault.ui.theme.OpaqueTheme
import com.whitemoon319.ocvault.ui.design.OcDialog
import com.whitemoon319.ocvault.ui.design.OcTextButtonEx
import com.whitemoon319.ocvault.ui.design.Text
import com.whitemoon319.ocvault.ui.text.tr

@Composable
internal fun guardedExit(
    dirty: Boolean, saving: Boolean, question: Int = R.string.slice_discard_question,
    close: () -> Unit,
): () -> Unit {
    // Restore the editor first after recreation. Stacking a restored confirmation
    // before the editor can leave it covered by the editor's window.
    var asking by remember { mutableStateOf(false) }
    if (asking && !saving) OpaqueTheme {
        OcDialog(
            onDismissRequest = { asking = false },
            title = { Text(tr(question)) },
            confirmButton = {
                OcTextButtonEx(tr(R.string.slice_discard), {
                    asking = false
                    close()
                }, Modifier.testTag("draft-discard"), contentColor = MaterialTheme.colorScheme.error)
            },
            dismissButton = { OcTextButtonEx(tr(R.string.rp_review_exit), { asking = false }, Modifier.testTag("draft-continue")) },
        )
    }
    return {
        if (!saving) {
            if (dirty) asking = true else close()
        }
    }
}
