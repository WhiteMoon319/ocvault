package com.whitemoon319.ocvault.ui.time

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import com.whitemoon319.ocvault.R
import com.whitemoon319.ocvault.data.time.TrialBook
import com.whitemoon319.ocvault.ui.text.tr

@Composable
private fun Summary(book: TrialBook) {
    Text(tr(R.string.trial_summary, book.tracks.size, book.tracks.sumOf { it.versions.size }),
        color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.titleMedium)
}

@Composable
internal fun Copies(book: TrialBook, model: TrialController) {
    val write = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        uri?.let(model::export)
    }
    val read = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let { model.review(it) }
    }
    Summary(book)
    Panel {
        Text(tr(R.string.trial_local), style = MaterialTheme.typography.titleLarge)
        Text(tr(R.string.trial_local_note))
        Button({ model.backup(book) }, Modifier.fillMaxWidth().testTag("backup"), enabled = !model.busy) {
            Text(tr(R.string.trial_backup))
        }
        OutlinedButton({ model.review() }, Modifier.fillMaxWidth().testTag("restore"), enabled = !model.busy) {
            Text(tr(R.string.trial_restore))
        }
    }
    Panel {
        Text(tr(R.string.trial_file), style = MaterialTheme.typography.titleLarge)
        Text(tr(R.string.trial_file_note, tr(R.string.trial_app_name), tr(R.string.app_name)))
        OutlinedButton({ write.launch("chisu-trial-${System.currentTimeMillis()}.json") },
            Modifier.fillMaxWidth(), enabled = !model.busy) { Text(tr(R.string.trial_export)) }
        OutlinedButton({ read.launch(arrayOf("application/json", "text/plain", "application/octet-stream")) },
            Modifier.fillMaxWidth(), enabled = !model.busy) { Text(tr(R.string.trial_import)) }
    }
    Button({ model.go(Page.Dav) }, Modifier.fillMaxWidth().testTag("dav"), enabled = !model.busy) {
        Text(tr(R.string.trial_sync))
    }
}

@Composable
internal fun DavForm(book: TrialBook, model: TrialController) {
    var url by remember { mutableStateOf("") }
    var user by remember { mutableStateOf("") }
    var pass by remember { mutableStateOf("") }
    SubHeader(tr(R.string.trial_sync), model.busy) { model.go(Page.Copies) }
    Text(tr(R.string.trial_sync_note))
    OutlinedTextField(url, { url = it }, Modifier.fillMaxWidth().testTag("url"), enabled = !model.busy,
        singleLine = true, label = { Text(tr(R.string.trial_url)) }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri))
    OutlinedTextField(user, { user = it }, Modifier.fillMaxWidth(), enabled = !model.busy,
        singleLine = true, label = { Text(tr(R.string.trial_user)) })
    OutlinedTextField(pass, { pass = it }, Modifier.fillMaxWidth(), enabled = !model.busy,
        singleLine = true, label = { Text(tr(R.string.trial_pass)) }, visualTransformation = PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password))
    Button({ model.checkDav(book, url, user, pass) }, Modifier.fillMaxWidth().testTag("check"),
        enabled = url.isNotBlank() && !model.busy) { Text(tr(R.string.trial_check)) }
}

@Composable
internal fun Preview(candidate: TrialBook, model: TrialController) {
    val plan = model.plan
    SubHeader(tr(if (plan == null) R.string.trial_restore_title else R.string.trial_sync_title),
        model.busy) { model.go(Page.Copies) }
    var only by remember(candidate) { mutableStateOf<String?>(null) }
    val branch = only?.let(candidate::find)
    Text(tr(when {
        branch != null -> R.string.trial_one_note
        plan == null -> R.string.trial_restore_note
        plan.uploads -> R.string.trial_upload
        else -> R.string.trial_download
    }))
    Summary(candidate)
    if (plan == null && candidate.tracks.size > 1) {
        OutlinedButton({ only = null }, Modifier.fillMaxWidth(), enabled = branch != null && !model.busy) {
            Text(tr(R.string.trial_all))
        }
        for (track in candidate.tracks.drop(1)) OutlinedButton({ only = track.id },
            Modifier.fillMaxWidth().testTag("only-${track.id}"), enabled = !model.busy && only != track.id) {
            Text(tr(R.string.trial_only, track.label()))
        }
    }
    if (branch != null) EndingCard(branch) else for (track in candidate.tracks) EndingCard(track)
    Button({ model.confirm(only) }, Modifier.fillMaxWidth().testTag("apply"), enabled = !model.busy) {
        Text(when {
            plan != null -> tr(R.string.trial_sync_ok)
            branch != null -> tr(R.string.trial_restore_branch, branch.label())
            else -> tr(R.string.trial_restore_ok)
        })
    }
    OutlinedButton({ model.go(Page.Copies) }, Modifier.fillMaxWidth(), enabled = !model.busy) {
        Text(tr(R.string.trial_cancel))
    }
}
