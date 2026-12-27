package com.whitemoon319.ocvault.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import com.whitemoon319.ocvault.R
import com.whitemoon319.ocvault.data.auth.CredentialIssue
import com.whitemoon319.ocvault.data.auth.CredentialStep
import com.whitemoon319.ocvault.data.auth.Session
import com.whitemoon319.ocvault.data.net.MeResponse
import com.whitemoon319.ocvault.ui.components.InfoRow
import com.whitemoon319.ocvault.ui.components.ListItemDivider
import com.whitemoon319.ocvault.ui.components.SettingRow
import com.whitemoon319.ocvault.ui.components.SettingsGroup
import com.whitemoon319.ocvault.ui.design.Icon
import com.whitemoon319.ocvault.ui.design.OcDialog
import com.whitemoon319.ocvault.ui.design.Text
import com.whitemoon319.ocvault.ui.design.TextButton
import com.whitemoon319.ocvault.ui.design.TextField
import com.whitemoon319.ocvault.ui.text.tr
import com.whitemoon319.ocvault.ui.theme.OpaqueTheme
import com.whitemoon319.ocvault.ui.theme.Spacing

/** 本地登录信息异常时保留离线入口。一次确认只对应当前这次错误。 */
@Composable
internal fun CredentialRecovery(
    issue: CredentialIssue,
    busy: Boolean,
    notice: String?,
    retry: (confirmed: Boolean) -> Unit,
) {
    var confirming by remember(issue) { mutableStateOf(false) }
    val explanation = tr(when {
        issue.step == CredentialStep.Clear -> R.string.session_clear_error
        issue.step == CredentialStep.Rebuild -> R.string.session_reset_error
        issue.unreadable -> R.string.session_invalid
        issue.step == CredentialStep.Save -> R.string.session_unsaved
        else -> R.string.session_unavailable
    })
    SettingsGroup {
        SettingRow(
            title = tr(R.string.session_retry), modifier = Modifier.testTag("credential-retry"), enabled = !busy,
            description = listOfNotNull(explanation, notice).joinToString("\n"),
            onClick = { retry(false) },
        )
        if (issue.canRebuild) {
            ListItemDivider()
            SettingRow(title = tr(R.string.session_reset), modifier = Modifier.testTag("credential-reset"),
                enabled = !busy, onClick = { confirming = true })
        }
    }
    if (confirming) OpaqueTheme {
        OcDialog(
            onDismissRequest = { confirming = false },
            title = { Text(tr(R.string.session_reset)) },
            text = {
                Column(Modifier.fillMaxWidth().heightIn(max = 360.dp).verticalScroll(rememberScrollState())) {
                    Text(tr(R.string.session_confirm))
                }
            },
            confirmButton = {
                TextButton(tr(R.string.session_reset), onClick = { confirming = false; retry(true) },
                    modifier = Modifier.testTag("credential-confirm"), enabled = !busy)
            },
            dismissButton = { TextButton(tr(R.string.label_cancel), onClick = { confirming = false },
                modifier = Modifier.testTag("credential-cancel")) },
        )
    }
}

@Composable
internal fun AccountSection(
    session: Session?,
    me: MeResponse?,
    error: String?,
    onLoginClick: () -> Unit,
    onLogout: () -> Unit,
) {
    SettingsGroup {
        if (session == null) {
            SettingRow(
                title = tr(R.string.set_login),
                description = tr(R.string.set_login_desc),
                onClick = onLoginClick,
                trailing = {
                    Icon(
                        Icons.Outlined.ChevronRight,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                },
            )
            if (!error.isNullOrBlank()) {
                ListItemDivider(startInset = 0.dp)
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = Spacing.lg, vertical = Spacing.md),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        error,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        } else {
            InfoRow(tr(R.string.label_account), session.displayName.ifBlank { session.username })
            ListItemDivider()
            InfoRow(tr(R.string.set_username), session.username)
            ListItemDivider()
            InfoRow(tr(R.string.set_balance), me?.balance?.text ?: "—")
            ListItemDivider()
            InfoRow(
                tr(R.string.set_expiry),
                if (session.expiresAt == Long.MAX_VALUE) tr(R.string.set_local_mode)
                else tr(R.string.set_expiry_desc, session.daysLeft().coerceAtLeast(0)),
            )
            ListItemDivider()
            SettingRow(
                title = tr(R.string.set_logout),
                onClick = onLogout,
            )
        }
    }
}

/**
 * 登录对话框。
 *
 * 密码框用 [PasswordVisualTransformation]，但**不做拦截式校验** ——
 * 空值只是把按钮禁用，输错了由服务端回 bad_credentials，这里原样显示
 * 后端的 message，不自编一套错误文案。
 */
@Composable
internal fun LoginDialog(
    busy: Boolean,
    error: String?,
    onDismiss: () -> Unit,
    onSubmit: (String, String) -> Unit,
) {
    var username by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    val ready = username.isNotBlank() && password.isNotBlank() && !busy

    OpaqueTheme {
        OcDialog(
            /* 键盘弹起时对话框要浮上去，否则密码框会被盖住 */
            properties = DialogProperties(decorFitsSystemWindows = false),
            onDismissRequest = { if (!busy) onDismiss() },
            title = { Text(tr(R.string.set_sign_in)) },
            text = {
                val scroll = rememberScrollState()
                LaunchedEffect(error) { if (!error.isNullOrBlank()) scroll.scrollTo(0) }
                Column(
                    modifier = Modifier.fillMaxWidth().heightIn(max = 440.dp).imePadding()
                        .verticalScroll(scroll),
                    verticalArrangement = Arrangement.spacedBy(Spacing.md),
                ) {
                    if (!error.isNullOrBlank()) {
                        Text(error, Modifier.testTag("login-error").semantics { liveRegion = LiveRegionMode.Polite },
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                    }
                    TextField(
                        value = username,
                        onValueChange = { username = it },
                        label = tr(R.string.set_username),
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Text,
                            imeAction = ImeAction.Next,
                        ),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    TextField(
                        value = password,
                        onValueChange = { password = it },
                        label = tr(R.string.set_password),
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Password,
                            imeAction = ImeAction.Done,
                        ),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Text(
                        tr(R.string.set_login_note),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            },
            confirmButton = {
                TextButton(if (busy) tr(R.string.set_logging_in) else tr(R.string.set_sign_in), onClick = { onSubmit(username, password) },
                    enabled = ready,)
            },
            dismissButton = {
                TextButton(tr(R.string.label_cancel), onClick = onDismiss, enabled = !busy)
            },
        )
    }
}
