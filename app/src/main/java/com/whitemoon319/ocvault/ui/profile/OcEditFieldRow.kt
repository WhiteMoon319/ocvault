package com.whitemoon319.ocvault.ui.profile

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.foundation.layout.imePadding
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
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.FactCheck
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.Undo
import com.whitemoon319.ocvault.ui.design.OcDialog
import com.whitemoon319.ocvault.ui.design.OcAssistChip
import com.whitemoon319.ocvault.ui.design.Checkbox
import com.whitemoon319.ocvault.ui.design.CircularProgressIndicator
import com.whitemoon319.ocvault.ui.design.OcDropdownMenu
import com.whitemoon319.ocvault.ui.design.OcDropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import com.whitemoon319.ocvault.ui.design.OcFilterChip
import com.whitemoon319.ocvault.ui.design.Icon
import com.whitemoon319.ocvault.ui.design.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import top.yukonga.miuix.kmp.basic.Scaffold
import com.whitemoon319.ocvault.ui.design.Text
import top.yukonga.miuix.kmp.basic.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldColors
import androidx.compose.material3.TextFieldDefaults
import top.yukonga.miuix.kmp.basic.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import com.whitemoon319.ocvault.ui.theme.OpaqueTheme
import com.whitemoon319.ocvault.data.AvatarStore
import com.whitemoon319.ocvault.data.GalleryStore
import com.whitemoon319.ocvault.data.model.Oc
import com.whitemoon319.ocvault.data.model.normalizedAccent
import com.whitemoon319.ocvault.data.model.OcField
import com.whitemoon319.ocvault.data.model.newId
import com.whitemoon319.ocvault.data.model.Stamp
import com.whitemoon319.ocvault.data.model.TimelineMath
import com.whitemoon319.ocvault.ui.VaultViewModel
import com.whitemoon319.ocvault.ui.components.OcAvatar
import com.whitemoon319.ocvault.data.net.FieldSuggestion
import com.whitemoon319.ocvault.data.net.LintIssue
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import com.whitemoon319.ocvault.R
import com.whitemoon319.ocvault.ui.design.OcTextButtonEx
import com.whitemoon319.ocvault.ui.text.tr
import com.whitemoon319.ocvault.ui.timeline.StampField
import com.whitemoon319.ocvault.ui.timeline.StampDialog
import com.whitemoon319.ocvault.ui.timeline.stampText

/*
 * 档案页的「一个字段」那一行：类型标记 + 名称 + 值 + ⋮ 菜单（拖动 / 上下移 / 删）。
 *
 * 从 OcEditScreen.kt 搬出来的。它自己就是个完整的小部件 —— 一共 175 行，
 * 却在 1902 行的文件里跟主布局抢位置，改一次拖动的逻辑要滚三千像素。
 */

@Composable
internal fun FieldRow(
    field: OcField,
    colors: TextFieldColors,
    dragging: Boolean,
    canMoveUp: Boolean,
    canMoveDown: Boolean,
    onDragStart: () -> Unit,
    onDrag: (Float) -> Unit,
    onDragEnd: () -> Unit,
    onChange: (OcField) -> Unit,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
    onRemove: () -> Unit,
) {
    /*
     * 删除确认。
     *
     * 这个按钮原来是一点就删，而它在每一行的最右边 —— 右侧正好是拇指
     * 滑动的落点，又和「值」输入框只隔 8dp。手指在长文本里定位的时候，
     * 误触一次就是整段没了；字段本身还有 id，删掉再加回来在版本历史里
     * 看起来是「删一建一」，不是「删了又填回来」。
     *
     * 确认框里带上字段名和值的前几个字，让作者确认的是**这一条**，
     * 而不是一个抽象的「确定要删吗」。
     */
    var confirmRemove by remember(field.id) { mutableStateOf(false) }

    Row(
        verticalAlignment = Alignment.Top,
        /*
         * 拖动中的行给一块底色。
         *
         * 交换式拖拽不会让行跟手移动，所以「当前在拖哪一行」必须靠别的信号
         * 让人看见 —— 否则手指在动、界面像是没反应。底色 + 把手变色，两样
         * 都只在拖动期间出现。
         */
        modifier = if (dragging) {
            Modifier
                .fillMaxWidth()
                .clip(MaterialTheme.shapes.small)
                .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f))
                .padding(vertical = 2.dp)
        } else {
            Modifier
        },
    ) {
        Column(Modifier.width(92.dp)) {
            TextField(
                value = field.name,
                onValueChange = { onChange(field.copy(name = it)) },
                modifier = Modifier.fillMaxWidth(),
                textStyle = MaterialTheme.typography.labelSmall,
                singleLine = true,
                shape = MaterialTheme.shapes.small,
                colors = colors,
            )
        }
        Spacer(Modifier.width(8.dp))
        TextField(
            value = field.value,
            onValueChange = { onChange(field.copy(value = it)) },
            modifier = Modifier.weight(1f),
            placeholder = { Text("…", style = MaterialTheme.typography.bodySmall) },
            textStyle = MaterialTheme.typography.bodyMedium,
            minLines = 1,
            maxLines = 8,
            shape = MaterialTheme.shapes.small,
            colors = colors,
        )
        /*
         * 一行只放一个「⋮」，不塞三个图标。
         *
         * 行的宽度是抢来的：字段名 92dp 定宽、值那一栏要尽可能宽。再加两个
         * 箭头图标，值就只剩不到 190dp，长句子的换行密度肉眼可见地变差。
         * 调顺序不是高频动作，收进菜单，把位置留给正文。
         */
        var menuOpen by remember(field.id) { mutableStateOf(false) }
        Box {
            IconButton(
                onClick = { menuOpen = true },
                modifier = Modifier
                    .padding(top = 4.dp)
                    /*
                     * 长按 = 拖动排序。
                     *
                     * 手势挂在按钮自己身上，不挂整行：值输入框要能上下滑着
                     * 看长文本，drag 挂到行上，手指在框里滑动就会变成拖行。
                     */
                    .pointerInput(field.id) {
                        detectDragGesturesAfterLongPress(
                            onDragStart = { onDragStart() },
                            onDrag = { change, amount ->
                                change.consume()
                                onDrag(amount.y)
                            },
                            onDragEnd = { onDragEnd() },
                            onDragCancel = { onDragEnd() },
                        )
                    },
            ) {
                Icon(
                    Icons.Outlined.MoreVert,
                    contentDescription = tr(R.string.ed_field_more),
                    tint = if (dragging) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.outline
                    },
                    modifier = Modifier.size(18.dp),
                )
            }
            OcDropdownMenu(
                expanded = menuOpen,
                onDismissRequest = { menuOpen = false },
            ) {
                OcDropdownMenuItem(
                    text = { Text(tr(R.string.ed_move_up)) },
                    enabled = canMoveUp,
                    onClick = {
                        menuOpen = false
                        onMoveUp()
                    },
                )
                OcDropdownMenuItem(
                    text = { Text(tr(R.string.ed_move_down)) },
                    enabled = canMoveDown,
                    onClick = {
                        menuOpen = false
                        onMoveDown()
                    },
                )
                OcDropdownMenuItem(
                    text = { Text(tr(R.string.ed_field_delete), color = MaterialTheme.colorScheme.error) },
                    onClick = {
                        menuOpen = false
                        confirmRemove = true
                    },
                )
            }
        }
    }

    if (confirmRemove) {
        val label = field.name.ifBlank { tr(R.string.ed_field_scope) }
        val preview = field.value.replace("\n", " ").trim()
        OpaqueTheme {
            OcDialog(
                onDismissRequest = { confirmRemove = false },
                title = { Text(tr(R.string.ed_field_delete_title, label)) },
                text = {
                    Text(
                        if (preview.isBlank()) {
                            tr(R.string.ed_field_delete_empty)
                        } else {
                            tr(R.string.ed_field_delete_preview, preview.take(60)) +
                                if (preview.length > 60) "…" else ""
                        },
                        style = MaterialTheme.typography.bodyMedium,
                    )
                },
                confirmButton = {
                    OcTextButtonEx(tr(R.string.ed_field_delete_ok), onClick = {
                        confirmRemove = false
                        onRemove()
                    }, contentColor = MaterialTheme.colorScheme.error)
                },
                dismissButton = {
                    TextButton(tr(R.string.ed_nevermind), onClick = { confirmRemove = false })
                },
            )
        }
    }
}
