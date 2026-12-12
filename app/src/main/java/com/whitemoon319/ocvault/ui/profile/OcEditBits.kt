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
import com.whitemoon319.ocvault.ui.design.OcFilterChip
import com.whitemoon319.ocvault.ui.design.Icon
import com.whitemoon319.ocvault.ui.design.IconButton
import androidx.compose.material3.MaterialTheme
import com.whitemoon319.ocvault.ui.design.TextField
import com.whitemoon319.ocvault.ui.design.Scaffold
import com.whitemoon319.ocvault.ui.design.Text
import com.whitemoon319.ocvault.ui.design.TopAppBar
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
import com.whitemoon319.ocvault.ui.theme.Spacing
import com.whitemoon319.ocvault.ui.text.tr
import com.whitemoon319.ocvault.ui.timeline.StampField
import com.whitemoon319.ocvault.ui.timeline.StampDialog
import com.whitemoon319.ocvault.ui.timeline.stampText

/*
 * 两个小部件：标签编辑（TagEditor）和 图集缩略图（GalleryThumb）。
 */

/**
 * 标签编辑。
 *
 * ── 为什么是「一个输入框 + 回车」而不是标签管理页 ──────────────
 *
 * 标签的价值在**筛选**，不在维护。真正会写标签的时刻，就是新建这个角色的
 * 那一分钟；隔三天再回来整理标签，谁都不愿意做。所以入口必须就地在档案页，
 * 一行输入、回车即加、点 × 即删。
 *
 * 去重与 trim 放在这里，不指望调用方 —— 将来世界条目复用这个组件时，
 * 不必再各自想一遍「空字符串算不算一个标签」。
 */
@Composable
internal fun TagEditor(tags: List<String>, editable: Boolean, onChange: (List<String>) -> Unit) {
    var input by remember { mutableStateOf("") }
    val add = {
        val v = input.trim()
        if (v.isNotEmpty() && v !in tags) onChange(tags + v)
        input = ""
    }
    Column {
        Text(
            tr(R.string.label_tags),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(Spacing.tight))
        if (tags.isEmpty()) {
            Text(
                tr(R.string.tag_empty),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            /*
             * 横向滚动，不折行。
             *
             * 换成 FlowRow 会把编辑器撑高 —— 一个角色的标签可能十来个，
             * 折成三行以后，「角色定位」就被挤到屏幕外，得滑一下才看得到。
             * 横滑一行高固定，手感和下面的 chip 区一致。
             */
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(Spacing.tight),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                tags.forEach { t ->
                    OcAssistChip(
                        enabled = editable,
                        onClick = { onChange(tags - t) },
                        label = { Text(t) },
                        trailingIcon = {
                            Icon(
                                Icons.Outlined.Close,
                                contentDescription = tr(R.string.tag_remove),
                                modifier = Modifier.size(16.dp),
                            )
                        },
                    )
                }
            }
        }
        Spacer(Modifier.height(Spacing.tight))
        if (editable) TextField(
            value = input,
            onValueChange = { input = it },
            modifier = Modifier.fillMaxWidth(),
            label = tr(R.string.tag_add_hint),

            useLabelAsPlaceholder = true,
            singleLine = true,
            keyboardActions = KeyboardActions(onDone = { add() }),
            trailingIcon = {
                if (input.isNotBlank()) {
                    IconButton(onClick = add) {
                        Icon(Icons.Outlined.Add, contentDescription = tr(R.string.label_tags))
                    }
                }
            },
        )
    }
}

/**
 * 图集里的一张缩略图。
 *
 * 解码结果按 base64 字符串 `remember`：这张图在重组之间不会变，但每次重组都
 * 解一遍 base64 + JPEG 是纯浪费（拖动字段时整页在重组）。
 *
 * 解不出来（旧数据被截断、base64 损坏）时画一块占位底色，不崩、也不假装有图 ——
 * 作者至少知道「这里有一张，但读不出来」。
 */
@Composable
internal fun GalleryThumb(b64: String, editable: Boolean, onRemove: () -> Unit) {
    val bitmap = androidx.compose.runtime.key(b64) {
        androidx.compose.runtime.produceState<androidx.compose.ui.graphics.ImageBitmap?>(null) {
            value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
                GalleryStore.decode(b64)?.asImageBitmap()
            }
        }.value
    }
    Box {
        if (bitmap != null) {
            Image(
                bitmap = bitmap,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(72.dp)
                    .clip(MaterialTheme.shapes.small),
            )
        } else {
            Box(
                Modifier
                    .size(72.dp)
                    .clip(MaterialTheme.shapes.small)
                    .background(MaterialTheme.colorScheme.surfaceVariant),
            )
        }
        /* 删除按钮压在右上角：72dp 的缩略图上不另起一行 */
        if (editable) IconButton(
            onClick = onRemove,
            modifier = Modifier
                .align(Alignment.TopEnd)
                .size(24.dp),
        ) {
            Icon(
                Icons.Outlined.Close,
                contentDescription = tr(R.string.ed_gallery_remove),
                tint = MaterialTheme.colorScheme.error,
                modifier = Modifier.size(14.dp),
            )
        }
    }
}
