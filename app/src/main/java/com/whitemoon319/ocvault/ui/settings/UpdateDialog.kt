package com.whitemoon319.ocvault.ui.settings

import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.whitemoon319.ocvault.BuildConfig
import com.whitemoon319.ocvault.R
import com.whitemoon319.ocvault.data.update.*
import com.whitemoon319.ocvault.ui.components.ListItemDivider
import com.whitemoon319.ocvault.ui.components.SettingRow
import com.whitemoon319.ocvault.ui.design.*
import com.whitemoon319.ocvault.ui.text.tr
import com.whitemoon319.ocvault.ui.theme.OpaqueTheme
import com.whitemoon319.ocvault.ui.theme.Spacing
import androidx.compose.ui.platform.LocalLocale

private val LocalUpdates = staticCompositionLocalOf<UpdateModel> { error("Missing activity update model") }

@Composable
internal fun UpdateHost(content: @Composable () -> Unit) {
    val model: UpdateModel = viewModel()
    LaunchedEffect(model) { model.start() }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { model.permissionReturned() }
    val installer = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { model.permissionReturned() }
    CompositionLocalProvider(LocalUpdates provides model) { content() }
    if (model.state.step != UpdateStep.Hidden) {
        UpdateDialog(model.state, BuildConfig.APPLICATION_ID == OFFICIAL_PACKAGE,
            { model.checkNow() }, model::download, { model.install({ permission.launch(it) }, { installer.launch(it) }) },
            { model.dismiss() }, { model.dismiss(true) })
    }
}

@Composable
internal fun UpdateRows() {
    val model = LocalUpdates.current
    SettingRow(tr(R.string.up_check), Modifier.testTag("update-check"), description = tr(R.string.up_public),
        onClick = { model.checkNow() })
    ListItemDivider()
    SettingRow(tr(R.string.up_auto), Modifier.testTag("update-auto"), description = tr(R.string.up_daily),
        toggled = model.automatic, onClick = model::toggle, trailing = { Switch(model.automatic, null) })
    ListItemDivider()
    ReleaseLink(tr(R.string.up_log), "$HOME/releases")
    ListItemDivider()
    ReleaseLink(tr(R.string.up_home), HOME)
}

@Composable
internal fun ReleaseLink(label: String, url: String) {
    val uris = LocalUriHandler.current
    var unavailable by remember(url) { mutableStateOf(false) }
    SettingRow(label, onClick = { unavailable = runCatching { uris.openUri(url) }.isFailure })
    if (unavailable) {
        Column(Modifier.fillMaxWidth().padding(horizontal = Spacing.lg).padding(bottom = Spacing.md),
            verticalArrangement = Arrangement.spacedBy(Spacing.tight)) {
            Text(tr(R.string.up_no_browser), Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
            SelectionContainer { Text(url, style = MaterialTheme.typography.bodyMedium) }
        }
    }
}

@Composable
private fun failure(error: UpdateError) = tr(when (error) {
    UpdateError.Network -> R.string.up_net
    UpdateError.Manifest -> R.string.up_manifest
    UpdateError.Size -> R.string.up_size
    UpdateError.Hash -> R.string.up_hash
    UpdateError.Package -> R.string.up_package
    UpdateError.Version -> R.string.up_version
    UpdateError.Signature -> R.string.up_sign
    UpdateError.Storage -> R.string.up_storage
    UpdateError.Permission -> R.string.up_permission
    UpdateError.Installer -> R.string.up_installer
})

@Composable
internal fun UpdateDialog(s: UpdateState, compatible: Boolean, check: () -> Unit, download: () -> Unit,
    install: () -> Unit, close: () -> Unit, skip: () -> Unit) = OpaqueTheme {
    val r = s.release
    val active = s.step in listOf(UpdateStep.Checking, UpdateStep.Download, UpdateStep.Verify)
    val title = when (s.step) {
        UpdateStep.Current -> R.string.up_current
        UpdateStep.Checking -> R.string.up_checking
        UpdateStep.Failed -> R.string.up_failed
        UpdateStep.Ready -> R.string.up_ready
        UpdateStep.Download -> R.string.up_downloading
        UpdateStep.Verify -> R.string.up_verify
        else -> R.string.up_available
    }
    OcDialog(onDismissRequest = close, title = { Text(tr(title)) }, text = {
        key(s.step, s.error) {
            Column(Modifier.fillMaxWidth().heightIn(max = 420.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                if (s.error != null) Text(failure(s.error),
                    Modifier.testTag("update-error").semantics { liveRegion = LiveRegionMode.Polite },
                    color = MaterialTheme.colorScheme.error)
                Text(tr(R.string.up_installed, BuildConfig.VERSION_NAME, BuildConfig.VERSION_CODE))
                if (r != null) {
                    val mib = String.format(LocalLocale.current.platformLocale, "%.2f", r.size / 1048576.0)
                    Text("v${r.versionName} (${r.versionCode}) · $mib MiB", style = MaterialTheme.typography.titleSmall)
                    when (s.step) {
                        UpdateStep.Download -> {
                            val fraction = s.bytes.toFloat() / r.size
                            LinearProgressIndicator(Modifier.fillMaxWidth()) { fraction }
                            Text((if (s.fallback) "GitHub Releases" else "OCService") + " · ${s.bytes * 100 / r.size}%",
                                Modifier.testTag("update-progress"))
                        }
                        UpdateStep.Verify -> LinearProgressIndicator(Modifier.fillMaxWidth())
                        UpdateStep.Ready -> Text(tr(R.string.up_system))
                        else -> {
                            if (!compatible) Text(tr(R.string.up_debug))
                            Text(r.notes, Modifier.testTag("update-notes"), style = MaterialTheme.typography.bodyMedium)
                            TextButton(tr(R.string.up_skip), skip, Modifier.testTag("update-skip"))
                        }
                    }
                } else if (active) LinearProgressIndicator(Modifier.fillMaxWidth())
            }
        }
    }, confirmButton = {
        when (s.step) {
            UpdateStep.Failed -> TextButton(tr(R.string.up_retry), check, Modifier.testTag("update-retry"))
            UpdateStep.Offer -> if (compatible) TextButton(tr(if (s.error == null) R.string.up_download else R.string.up_retry),
                download, Modifier.testTag("update-download"))
            UpdateStep.Ready -> TextButton(tr(if (s.error == UpdateError.Permission) R.string.up_allow else R.string.up_install),
                install, Modifier.testTag("update-install"))
            else -> Unit
        }
    }, dismissButton = {
        val label = if (active) R.string.label_cancel else if (r != null) R.string.up_later else R.string.label_close
        TextButton(tr(label), close, Modifier.testTag("update-dismiss"))
    })
}
