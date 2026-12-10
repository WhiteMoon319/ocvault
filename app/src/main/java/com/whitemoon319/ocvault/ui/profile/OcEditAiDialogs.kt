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
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import com.whitemoon319.ocvault.ui.design.Checkbox
import com.whitemoon319.ocvault.ui.design.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import com.whitemoon319.ocvault.ui.design.Icon
import com.whitemoon319.ocvault.ui.design.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import com.whitemoon319.ocvault.ui.design.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldColors
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TopAppBar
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
import com.whitemoon319.ocvault.ui.text.tr
import com.whitemoon319.ocvault.ui.timeline.StampField
import com.whitemoon319.ocvault.ui.timeline.StampDialog
import com.whitemoon319.ocvault.ui.timeline.stampText

/*
 * AI 的两个窗口：贴小传拆字段（StructureDialog）、挑刺结果（LintDialog）。
 *
 * 这两个对话框的形态完全由 VM 里的状态决定（没跑过 / 跑着 / 跑完 / 失败），
 * 跟档案页的布局没有关系 —— 拎出来之后主文件只剩「页面长什么样」。
 */

/**
 * AI 拆字段：三种形态共用这一个窗口。
 *
 * ── 形态由 [stage] 决定，窗口自己不持有请求 ────────────────
 *
 *   没跑过            → 输入原文，点「开始拆」
 *   busy               → 告诉他可以关掉走人，别盯着转圈
 *   done + 有结果      → 勾选要填进档案的字段
 *   done + 无结果/报错 → 说明原因，关掉
 *
 * 请求本身在 ViewModel 的 viewModelScope 里跑。这是这一版和上一版最根本的
 * 区别：上一版请求挂在对话框的 rememberCoroutineScope 上，窗口一关协程
 * 就被取消，而服务端那边早就开始计费、模型已经在思考 —— 用户看到的是
 * 「取消了，什么都没发生」，实际上钱花了，结果被扔了。
 *
 * ── 为什么是「先看再勾」而不是「一键填充」───────────────
 *
 * 服务端给的每条都带 confidence，但那只是模型的自评，不是事实。模型会：
 *   · 把形容词当字段值（「他很冷漠」→ 性格:很冷漠，这是同义反复）
 *   · 拆出同名的字段，和作者已经写好的重叠
 *   · 在信息不足时硬凑一条低分项
 *
 * 所以这里必须让作者自己勾。
 *
 * ── 同名字段：勾选 = 填进去，不是新增 ───────────────────
 *
 * 最常见的场景恰恰是**字段建好了、值还没填**（预设 18 个字段全是空的），
 * 这时 AI 拆出来的「性格关键词」正是要用它填的那一格。允许勾同名项，
 * 但勾上表示「写进已有那一条」；原值非空的行标「同名 · 覆盖」并把原值
 * 摆出来，而且这次覆盖会进版本历史，回滚一次就拿回来。
 */
@Composable
internal fun StructureDialog(
    stage: VaultViewModel.StructureState?,
    /** 字段名 → 当前值。用 Map 而不是 Set，是为了能说清「这一格现在写的是什么」 */
    existing: Map<String, String>,
    onRawChange: (String) -> Unit,
    onStart: (String) -> Unit,
    onApply: (List<FieldSuggestion>) -> Unit,
    onDismiss: () -> Unit,
) {
    val raw = stage?.raw.orEmpty()
    val busy = stage?.busy == true
    val done = stage?.done == true
    val fields = stage?.fields.orEmpty()
    val error = stage?.error

    /* 结果换了就重算默认勾选；同一个结果里用户的勾选不被覆盖 */
    var picked by remember(fields) { mutableStateOf<Set<String>>(emptySet()) }
    LaunchedEffect(fields) {
        if (fields.isEmpty()) return@LaunchedEffect
        picked = fields
            .filter {
                val v = existing[it.name]
                /* 新增字段、或同名但值为空 —— 这两种都没有覆盖风险，默认勾上 */
                v == null || v.isBlank()
            }
            .map { it.name }
            .toSet()
    }

    val showResult = done && fields.isNotEmpty()

    OpaqueTheme {
        AlertDialog(
            onDismissRequest = onDismiss,
            title = {
                Text(
                    when {
                        busy -> tr(R.string.ed_structure_busy_title)
                        showResult -> tr(R.string.ed_structure_pick)
                        else -> tr(R.string.ed_structure_title)
                    }
                )
            },
            text = {
                Column(
                    modifier = Modifier
                        .verticalScroll(rememberScrollState())
                        .imePadding(),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    when {
                        busy -> {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(18.dp),
                                    strokeWidth = 2.dp,
                                )
                                Spacer(Modifier.width(10.dp))
                                Text(
                                    tr(R.string.ed_bg_sent),
                                    style = MaterialTheme.typography.bodySmall,
                                )
                            }
                            Text(
                                tr(R.string.ed_bg_can_close) +
                                    tr(R.string.ed_bg_will_notify),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }

                        done && error != null -> Text(
                            error,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                        )

                        done && fields.isEmpty() -> Text(
                            tr(R.string.ed_structure_none) +
                                tr(R.string.ed_structure_none_why) +
                                tr(R.string.ed_structure_none_hint),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )

                        showResult -> {
                            fields.forEach { f ->
                                val dupValue: String? = existing[f.name]
                                val dup = dupValue != null
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Checkbox(
                                        checked = f.name in picked,
                                        onCheckedChange = { on ->
                                            picked = if (on) picked + f.name else picked - f.name
                                        },
                                    )
                                    Column(Modifier.weight(1f)) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Text(
                                                f.name,
                                                style = MaterialTheme.typography.titleSmall,
                                                fontWeight = FontWeight.SemiBold,
                                            )
                                            Spacer(Modifier.width(6.dp))
                                            Text(
                                                "${(f.confidence * 100).toInt()}%",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.outline,
                                            )
                                            if (dup) {
                                                Spacer(Modifier.width(6.dp))
                                                Text(
                                                    if (dupValue.isNullOrBlank()) tr(R.string.ed_dup_fill) else tr(R.string.ed_dup_overwrite),
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = if (dupValue.isNullOrBlank()) {
                                                        MaterialTheme.colorScheme.tertiary
                                                    } else {
                                                        MaterialTheme.colorScheme.error
                                                    },
                                                )
                                            }
                                        }
                                        Text(
                                            f.value,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 3,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        /*
                                         * 会覆盖的时候把原值也摆出来。
                                         *
                                         * 不摆的话，「覆盖」两个字没有分量 —— 作者不知道
                                         * 自己将要丢掉的是什么，也就不会去看。原值在这里
                                         * 只截两行，够他认出「这是我写过的那段」。
                                         */
                                        if (dup && !dupValue.isNullOrBlank()) {
                                            Text(
                                                tr(R.string.ed_dup_now, dupValue.replace("\n", " ").take(60)) +
                                                    if (dupValue.length > 60) "…" else "",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.outline,
                                                maxLines = 2,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        else -> {
                            OutlinedTextField(
                                value = raw,
                                onValueChange = onRawChange,
                                modifier = Modifier.fillMaxWidth(),
                                placeholder = { Text(tr(R.string.ed_raw_hint)) },
                                minLines = 6,
                                maxLines = 12,
                                shape = MaterialTheme.shapes.small,
                            )
                            Text(
                                tr(R.string.ed_raw_note, raw.length),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Text(
                                tr(R.string.ed_raw_note2) +
                                    tr(R.string.ed_raw_note3),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.outline,
                            )
                        }
                    }
                }
            },
            confirmButton = {
                when {
                    busy -> TextButton(onClick = onDismiss) { Text(tr(R.string.ed_got_it)) }
                    showResult -> TextButton(
                        enabled = picked.isNotEmpty(),
                        onClick = {
                            onApply(fields.filter { it.name in picked })
                            onDismiss()
                        },
                    ) { Text(tr(R.string.ed_apply_n, picked.size)) }
                    else -> TextButton(onClick = onDismiss) { Text(tr(R.string.ed_close)) }
                }
            },
            dismissButton = {
                if (!busy && !showResult) {
                    TextButton(
                        enabled = raw.isNotBlank(),
                        onClick = { onStart(raw) },
                    ) { Text(tr(R.string.ed_start_structure)) }
                }
            },
        )
    }
}

/**
 * AI 挑刺的结果窗口。
 *
 * 和 [StructureDialog] 的关键区别：**它没有可「应用」的东西**。挑刺只输出
 * 文字提醒，不改任何数据，所以流程是单向的 —— 看完点关闭。
 *
 * 请求也不在这里发：点「挑刺」那一刻已经在后台跑了。所以这个窗口只有
 * 「结果」和「失败」两种形态，没有转圈形态 —— 转圈对外面那枚 chip 负责。
 */
@Composable
internal fun LintDialog(
    stage: VaultViewModel.LintState?,
    onDismiss: () -> Unit,
) {
    val issues = stage?.issues
    val error = stage?.error
    val truncated = stage?.truncated == true

    OpaqueTheme {
        AlertDialog(
            onDismissRequest = onDismiss,
            title = { Text(tr(R.string.ed_lint_title)) },
            properties = DialogProperties(decorFitsSystemWindows = false),
            text = {
                Column(
                    modifier = Modifier
                        .verticalScroll(rememberScrollState())
                        .imePadding(),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    when {
                        stage?.busy == true -> Row(verticalAlignment = Alignment.CenterVertically) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp,
                            )
                            Spacer(Modifier.width(10.dp))
                            Text(
                                tr(R.string.ed_lint_running),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }

                        error != null -> Text(
                            error,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                        )

                        issues == null || issues.isEmpty() -> Text(
                            tr(R.string.ed_lint_clean),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )

                        else -> {
                            issues.forEach { issue ->
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Box(
                                        Modifier
                                            .padding(top = 6.dp)
                                            .size(8.dp)
                                            .clip(CircleShape)
                                            .background(levelColor(issue.level)),
                                    )
                                    Column(Modifier.weight(1f)) {
                                        Text(
                                            issue.message,
                                            style = MaterialTheme.typography.bodyMedium,
                                        )
                                        Spacer(Modifier.height(4.dp))
                                        if (issue.evidence.isNotBlank()) {
                                            Text(
                                                tr(R.string.ed_lint_evidence, issue.evidence),
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                        } else {
                                            /*
                                             * 没给依据的提示，可信度低一档。
                                             * 必须说出来 —— 否则作者会把模型随口一句
                                             * 当成结论去改设定。
                                             */
                                            Text(
                                                tr(R.string.ed_lint_no_evidence),
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.outline,
                                            )
                                        }
                                    }
                                }
                            }
                            if (truncated) {
                                Text(
                                    tr(R.string.ed_lint_partial),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.tertiary,
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = onDismiss) { Text(tr(R.string.ed_close)) }
            },
        )
    }
}

/** error 红 / warn 黄 / 其他灰。未知 level 一律当 info，不假设服务端永远白名单 */
@Composable
internal fun levelColor(level: String) = when (level) {
    "error" -> MaterialTheme.colorScheme.error
    "warn" -> MaterialTheme.colorScheme.tertiary
    else -> MaterialTheme.colorScheme.outline
}
