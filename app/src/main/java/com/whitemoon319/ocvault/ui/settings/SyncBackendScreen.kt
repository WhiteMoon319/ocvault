package com.whitemoon319.ocvault.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ArrowBack
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.whitemoon319.ocvault.R
import com.whitemoon319.ocvault.data.sync.SyncBackendConfig
import com.whitemoon319.ocvault.data.sync.SyncBackendStore
import com.whitemoon319.ocvault.data.sync.SyncBackendType
import com.whitemoon319.ocvault.data.webdav.WebDavClient
import com.whitemoon319.ocvault.ui.components.ListItemDivider
import com.whitemoon319.ocvault.ui.components.SettingRow
import com.whitemoon319.ocvault.ui.components.SettingsGroup
import com.whitemoon319.ocvault.ui.design.Button
import com.whitemoon319.ocvault.ui.design.Icon
import com.whitemoon319.ocvault.ui.design.IconButton
import com.whitemoon319.ocvault.ui.design.OcTopAppBar
import com.whitemoon319.ocvault.ui.design.Text
import top.yukonga.miuix.kmp.basic.TextField
import com.whitemoon319.ocvault.ui.text.tr
import kotlinx.coroutines.launch

/**
 * 同步后端设置。
 *
 * ── 为什么单独一页 ──────────────────────────────────────────
 *
 * WebDAV 要三个字段（地址 / 用户名 / 密码），其中一个是密码框。
 * 塞进设置首页会把「同步」这个高频入口挤到很下面，而这三个字段填完之后
 * 可能几个月不再打开。
 *
 * ── 什么时候落库 ────────────────────────────────────────────
 *
 * 不跟随输入实时保存：三个字段连起来才是一个可用配置，边打字边写会让
 * 「地址填了一半就触发一次同步」变成可能。所以用本地草稿 + 「保存」按钮，
 * 点下去才生效。
 */
@Composable
fun SyncBackendScreen(onBack: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val saved by SyncBackendStore.config.collectAsStateWithLifecycle()

    /* 草稿。已保存的配置变了（换后端）就重新初始化 */
    var type by remember(saved.type) { mutableStateOf(saved.type) }
    var url by remember(saved.davUrl) { mutableStateOf(saved.davUrl) }
    var user by remember(saved.davUser) { mutableStateOf(saved.davUser) }
    var pass by remember(saved.davPassword) { mutableStateOf(saved.davPassword) }
    var note by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }

    /*
     * 文案先取好。tr() 是 @Composable，只能在这里调 ——
     * 放到 onClick 或协程里会直接编译失败（Composable invocations can only…）。
     */
    val okText = tr(R.string.dav_test_ok)
    val failTemplate = androidx.compose.ui.res.stringResource(R.string.dav_test_fail)
    val needUrlText = tr(R.string.dav_need_url)
    val savedText = tr(R.string.action_save)

    androidx.compose.material3.Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            OcTopAppBar(
                title = tr(R.string.set_sync_backend),
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.Outlined.ArrowBack, contentDescription = tr(R.string.label_back))
                    }
                },
            )
        },
    ) { pad ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(top = pad.calculateTopPadding()),
            contentPadding = PaddingValues(vertical = 12.dp),
        ) {
            /* ── 后端类型 ── */
            item {
                SettingsGroup {
                    SettingRow(
                        title = tr(R.string.set_sync_backend_service),
                        description = tr(R.string.set_sync_backend_service_desc),
                        onClick = { type = SyncBackendType.OcService; note = "" },
                        trailing = {
                            if (type == SyncBackendType.OcService) {
                                Text("✓", color = MaterialTheme.colorScheme.primary)
                            }
                        },
                    )
                    ListItemDivider()
                    SettingRow(
                        title = tr(R.string.set_sync_backend_dav),
                        description = tr(R.string.set_sync_backend_dav_desc),
                        onClick = { type = SyncBackendType.WebDav; note = "" },
                        trailing = {
                            if (type == SyncBackendType.WebDav) {
                                Text("✓", color = MaterialTheme.colorScheme.primary)
                            }
                        },
                    )
                }
            }

            /* ── WebDAV 三个字段（只在该类型下出现） ── */
            if (type == SyncBackendType.WebDav) {
                item {
                    SettingsGroup {
                        Column(Modifier.padding(horizontal = 16.dp, vertical = 10.dp)) {
                            TextField(
                                value = url,
                                onValueChange = { url = it; note = "" },
                                modifier = Modifier.fillMaxWidth(),
                                label = tr(R.string.dav_url),
                                useLabelAsPlaceholder = true,
                                singleLine = true,
                            )
                            TextField(
                                value = user,
                                onValueChange = { user = it; note = "" },
                                modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
                                label = tr(R.string.dav_user),
                                useLabelAsPlaceholder = true,
                                singleLine = true,
                            )
                            TextField(
                                value = pass,
                                onValueChange = { pass = it; note = "" },
                                modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
                                label = tr(R.string.dav_pass),
                                useLabelAsPlaceholder = true,
                                singleLine = true,
                                visualTransformation = PasswordVisualTransformation(),
                            )
                        }
                    }
                }
                item {
                    Text(
                        text = tr(R.string.dav_note),
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            /* ── 结果提示 ── */
            if (note.isNotBlank()) {
                item {
                    Text(
                        text = note,
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            /* ── 保存 + 测试 ── */
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Button(
                        onClick = {
                            SyncBackendStore.save(
                                ctx,
                                SyncBackendConfig(
                                    type = type,
                                    davUrl = url.trim(),
                                    davUser = user.trim(),
                                    davPassword = pass,
                                ),
                            )
                            note = "✓ " + savedText
                        },
                        modifier = Modifier.weight(1f),
                    ) {
                        Text(tr(R.string.action_save))
                    }
                    if (type == SyncBackendType.WebDav) {
                        Button(
                            onClick = {
                                if (url.isBlank()) {
                                    note = needUrlText
                                    return@Button
                                }
                                busy = true
                                note = ""
                                scope.launch {
                                    val result = runCatching {
                                        WebDavClient(url.trim(), user.trim(), pass).list("")
                                    }
                                    busy = false
                                    note = result.fold(
                                        onSuccess = { okText },
                                        onFailure = {
                                            failTemplate.replace("%1\$s", it.message.orEmpty().take(60))
                                        },
                                    )
                                }
                            },
                            enabled = !busy,
                            modifier = Modifier.weight(1f),
                        ) {
                            Text(tr(R.string.dav_test))
                        }
                    }
                }
            }
        }
    }
}