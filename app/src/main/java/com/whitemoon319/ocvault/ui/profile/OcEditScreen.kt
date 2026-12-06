package com.whitemoon319.ocvault.ui.profile

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.ArrowBack
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.whitemoon319.ocvault.data.AvatarStore
import com.whitemoon319.ocvault.data.model.Oc
import com.whitemoon319.ocvault.data.model.OcField
import com.whitemoon319.ocvault.data.model.newId
import com.whitemoon319.ocvault.ui.VaultViewModel
import com.whitemoon319.ocvault.ui.components.OcAvatar
import kotlinx.coroutines.delay

private val PRESET_COLORS = listOf(
    0xFF7C6FF0L, 0xFFE05A6DL, 0xFF2FA8A0L, 0xFFE0913AL,
    0xFF5B8DEFL, 0xFF9B59B6L, 0xFF4CAF7DL, 0xFF8A8F98L,
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OcEditScreen(vm: VaultViewModel, ocId: String, onBack: () -> Unit) {
    var draft by remember(ocId) { mutableStateOf<Oc?>(null) }
    var loaded by remember(ocId) { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }

    val ctx = LocalContext.current
    /*
     * 系统相册选择器（SAF / Photo Picker）。不需要任何存储权限 ——
     * 系统把选中的那一张以 URI 授权给本应用，我们只读一次就落盘。
     */
    val pickAvatar = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            val name = AvatarStore.save(ctx, ocId, uri)
            if (name != null) draft = draft?.copy(avatar = name)
        }
    }

    LaunchedEffect(ocId) {
        draft = vm.loadOc(ocId)
        loaded = true
    }

    /*
     * 自动保存。
     *
     * 不是「点了保存才写」—— 这是个随手记的东西，用户会在等电梯的时候
     * 补两句话然后直接按返回。500ms 防抖，写完立刻落库，返回不需要确认。
     *
     * 依赖 draft 整体：任何一个字段变化都会重置计时器，所以连续打字时
     * 不会每一帧都写一次数据库。
     */
    LaunchedEffect(draft) {
        val d = draft
        if (!loaded || d == null) return@LaunchedEffect
        delay(500)
        vm.saveOc(d)
    }

    /*
     * 离开时再存一次。
     *
     * 上面那个防抖意味着「打完字 500ms 内按返回」会漏掉最后一次改动。
     * onDispose 是最后一道保险 —— 它跑（vm.saveOc 只是往 viewModelScope
     * 扔个任务，不阻塞），比让用户丢一句话强。
     */
    DisposableEffect(ocId) {
        onDispose {
            draft?.let { vm.saveOc(it) }
        }
    }

    val oc = draft
    if (oc == null) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text(if (loaded) "这条记录已经不存在了" else "载入中…",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        return
    }

    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.Outlined.ArrowBack, contentDescription = "返回")
                    }
                },
                title = {
                    Text(
                        oc.name.ifBlank { "未命名" },
                        style = MaterialTheme.typography.titleLarge,
                    )
                },
                actions = {
                    IconButton(onClick = { confirmDelete = true }) {
                        Icon(
                            Icons.Outlined.DeleteOutline,
                            contentDescription = "删除",
                            tint = MaterialTheme.colorScheme.error,
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                ),
            )
        },
    ) { pad ->
        LazyColumn(
            modifier = Modifier.padding(pad).fillMaxSize(),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(
                start = 16.dp, end = 16.dp, bottom = 40.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item { Spacer(Modifier.height(4.dp)) }

            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OcAvatar(
                        oc = oc,
                        size = 88.dp,
                        modifier = Modifier
                            .clip(CircleShape)
                            .clickable { pickAvatar.launch("image/*") },
                    )
                    Spacer(Modifier.width(16.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            "头像",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            "点左边的圆从相册选一张，会自动居中裁成方形。",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        if (oc.avatar.isNotBlank()) {
                            TextButton(
                                onClick = {
                                    AvatarStore.delete(ctx, oc.avatar)
                                    draft = oc.copy(avatar = "")
                                },
                                contentPadding = androidx.compose.foundation.layout.PaddingValues(0.dp),
                            ) {
                                Text("移除头像", color = MaterialTheme.colorScheme.error)
                            }
                        }
                    }
                }
            }

            item {
                OutlinedTextField(
                    value = oc.name,
                    onValueChange = { draft = oc.copy(name = it) },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("名字") },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                )
            }

            item {
                OutlinedTextField(
                    value = oc.subtitle,
                    onValueChange = { draft = oc.copy(subtitle = it) },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("一句话定位") },
                    placeholder = { Text("比如：青云宗外门弟子，剑修，右手有旧伤") },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                )
            }

            item {
                Text("身份", style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Oc.ROLES.forEach { role ->
                        FilterChip(
                            selected = oc.role == role,
                            onClick = { draft = oc.copy(role = role) },
                            label = { Text(role) },
                        )
                    }
                }
            }

            item {
                Text("主题色", style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    PRESET_COLORS.forEach { argb ->
                        val picked = oc.colorArgb == argb
                        Box(
                            Modifier
                                .size(if (picked) 34.dp else 28.dp)
                                .clip(CircleShape)
                                .background(Color(argb.toInt()))
                                .clickable { draft = oc.copy(colorArgb = argb) },
                            contentAlignment = Alignment.Center,
                        ) {
                            if (picked) {
                                Box(
                                    Modifier
                                        .size(10.dp)
                                        .clip(CircleShape)
                                        .background(Color.White)
                                )
                            }
                        }
                    }
                }
            }

            item {
                Spacer(Modifier.height(4.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("档案字段", style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                    Text("${oc.filledCount}/${oc.fields.size}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }

            items(oc.fields, key = { it.id }) { field ->
                FieldRow(
                    field = field,
                    onChange = { updated ->
                        draft = oc.copy(
                            fields = oc.fields.map { if (it.id == field.id) updated else it }
                        )
                    },
                    onRemove = {
                        draft = oc.copy(fields = oc.fields.filterNot { it.id == field.id })
                    },
                )
            }

            item {
                Spacer(Modifier.height(4.dp))
                AssistChip(
                    onClick = {
                        draft = oc.copy(fields = oc.fields + OcField(name = "新字段", value = ""))
                    },
                    label = { Text("加一个字段") },
                    leadingIcon = { Icon(Icons.Outlined.Add, contentDescription = null) },
                )
                Spacer(Modifier.height(24.dp))
                Text(
                    "改动会自动保存到本机。换行、断网都不影响。",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("删除「${oc.name.ifBlank { "未命名" }}」？") },
            text = { Text("会保留一条删除记录，这样以后多端同步时不会又冒出来。") },
            confirmButton = {
                TextButton(onClick = {
                    confirmDelete = false
                    vm.deleteOc(oc.id)
                    onBack()
                }) { Text("删除", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(onClick = { confirmDelete = false }) { Text("算了") }
            },
        )
    }
}

@Composable
private fun FieldRow(
    field: OcField,
    onChange: (OcField) -> Unit,
    onRemove: () -> Unit,
) {
    Row(verticalAlignment = Alignment.Top) {
        Column(Modifier.width(92.dp)) {
            OutlinedTextField(
                value = field.name,
                onValueChange = { onChange(field.copy(name = it)) },
                modifier = Modifier.fillMaxWidth(),
                textStyle = MaterialTheme.typography.labelSmall,
                singleLine = true,
                shape = RoundedCornerShape(10.dp),
            )
        }
        Spacer(Modifier.width(8.dp))
        OutlinedTextField(
            value = field.value,
            onValueChange = { onChange(field.copy(value = it)) },
            modifier = Modifier.weight(1f),
            placeholder = { Text("…", style = MaterialTheme.typography.bodySmall) },
            textStyle = MaterialTheme.typography.bodyMedium,
            minLines = 1,
            maxLines = 8,
            shape = RoundedCornerShape(10.dp),
        )
        IconButton(onClick = onRemove, modifier = Modifier.padding(top = 4.dp)) {
            Icon(
                Icons.Outlined.DeleteOutline,
                contentDescription = "删掉这个字段",
                tint = MaterialTheme.colorScheme.outline,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}