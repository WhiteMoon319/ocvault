package com.whitemoon319.ocvault.ui.relation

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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ArrowBack
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.whitemoon319.ocvault.ui.theme.OpaqueTheme
import com.whitemoon319.ocvault.data.model.Relation
import com.whitemoon319.ocvault.ui.VaultViewModel
import kotlinx.coroutines.delay
import kotlin.math.roundToInt
import com.whitemoon319.ocvault.R
import com.whitemoon319.ocvault.ui.text.tr

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RelationEditScreen(vm: VaultViewModel, id: String, onBack: () -> Unit) {
    var draft by remember(id) { mutableStateOf<Relation?>(null) }
    var loaded by remember(id) { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    val ocs by vm.ocs.collectAsStateWithLifecycle()

    LaunchedEffect(id) {
        draft = vm.loadRelation(id)
        loaded = true
    }

    LaunchedEffect(draft) {
        val d = draft
        if (!loaded || d == null) return@LaunchedEffect
        delay(500)
        vm.saveRelation(d)
    }

    /*
     * 删除标记。删除确认后立刻 onBack()，onDispose 里那道「离开前保存」
     * 会把已打墓碑的记录再写一次 —— 写回 deleted=false 就复活了。
     * Repo 层已经拦了（write 拒绝写墓碑），这里是第二道，让它压根不发。
     */
    val deletedNow = remember { mutableStateOf(false) }

    DisposableEffect(id) {
        onDispose { if (!deletedNow.value) draft?.let { vm.saveRelation(it) } }
    }

    val rel = draft
    if (rel == null) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text(if (loaded) tr(R.string.red_gone) else tr(R.string.ed_loading),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        return
    }

    val fromName = ocs.firstOrNull { it.id == rel.fromId }?.name ?: "？"
    val toName = ocs.firstOrNull { it.id == rel.toId }?.name ?: "？"

    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.Outlined.ArrowBack, contentDescription = tr(R.string.ed_back))
                    }
                },
                title = { Text("$fromName ↔ $toName", style = MaterialTheme.typography.titleLarge) },
                actions = {
                    IconButton(onClick = { confirmDelete = true }) {
                        Icon(Icons.Outlined.DeleteOutline, contentDescription = tr(R.string.ed_delete),
                            tint = MaterialTheme.colorScheme.error)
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
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            item {
                Text(tr(R.string.red_kinds), style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(
                    tr(R.string.red_kinds_note),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.outline,
                )
                Spacer(Modifier.height(6.dp))
            }
            item {
                /*
                 * 两行 chips，避免一行塞不下。选中态来自 typeList 而不是
                 * types：老记录只有 type 没有 types，直接读 types 会让它
                 * 显示成「一个都没选」，作者一碰就把它清空了。
                 */
                val pickedTypes = rel.typeList
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Relation.TYPES.chunked(4).forEach { rowTypes ->
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            rowTypes.forEach { type ->
                                FilterChip(
                                    selected = type in pickedTypes,
                                    onClick = {
                                        /*
                                         * 切换而不只是「设为」。取消掉最后一个也算
                                         * 合法状态（type 变空串），关系图上就不画
                                         * 标签 —— 比逼用户至少选一个要诚实。
                                         */
                                        val next = if (type in pickedTypes) {
                                            pickedTypes - type
                                        } else {
                                            pickedTypes + type
                                        }
                                        draft = rel.withTypes(next)
                                    },
                                    label = { Text(type) },
                                )
                            }
                        }
                    }
                }
                if (pickedTypes.isEmpty()) {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        tr(R.string.red_kinds_empty),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.outline,
                    )
                }
            }

            item {
                Text(
                    tr(R.string.red_intensity, rel.intensity),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Slider(
                    value = rel.intensity.toFloat(),
                    onValueChange = {
                        val v = it.roundToInt().coerceIn(1, 5)
                        if (v != rel.intensity) draft = rel.copy(intensity = v)
                    },
                    valueRange = 1f..5f,
                    steps = 3,
                )
            }

            item {
                OutlinedTextField(
                    value = rel.fromView,
                    onValueChange = { draft = rel.copy(fromView = it) },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text(tr(R.string.red_view_how, fromName, toName)) },
                    placeholder = { Text(tr(R.string.red_view_ab_hint)) },
                    minLines = 3,
                    maxLines = 10,
                    shape = MaterialTheme.shapes.medium,
                )
            }

            item {
                OutlinedTextField(
                    value = rel.toView,
                    onValueChange = { draft = rel.copy(toView = it) },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text(tr(R.string.red_view_how, toName, fromName)) },
                    placeholder = { Text(tr(R.string.red_view_note)) },
                    minLines = 3,
                    maxLines = 10,
                    shape = MaterialTheme.shapes.medium,
                )
            }

            item {
                OutlinedTextField(
                    value = rel.note,
                    onValueChange = { draft = rel.copy(note = it) },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text(tr(R.string.red_note)) },
                    placeholder = { Text(tr(R.string.red_note_hint)) },
                    singleLine = true,
                    shape = MaterialTheme.shapes.medium,
                )
            }

            item {
                Spacer(Modifier.height(8.dp))
                Text(
                    tr(R.string.world_autosave_hint),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }

    if (confirmDelete) {
        OpaqueTheme {
            AlertDialog(
                onDismissRequest = { confirmDelete = false },
                title = { Text(tr(R.string.red_delete_title)) },
                text = { Text(tr(R.string.red_delete_body)) },
                confirmButton = {
                    TextButton(onClick = {
                        confirmDelete = false
                        deletedNow.value = true
                        vm.deleteRelation(rel.id) { onBack() }
                    }) { Text(tr(R.string.ed_delete), color = MaterialTheme.colorScheme.error) }
                },
                dismissButton = {
                    TextButton(onClick = { confirmDelete = false }) { Text(tr(R.string.ed_nevermind)) }
                },
            )
        }
    }
}