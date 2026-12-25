package com.whitemoon319.ocvault.ui.relation

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.transformable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.ArrowForward
import androidx.compose.material.icons.outlined.CenterFocusStrong
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.Save
import com.whitemoon319.ocvault.ui.design.OcDialog
import com.whitemoon319.ocvault.ui.design.Card
import androidx.compose.material3.CardDefaults
import com.whitemoon319.ocvault.ui.design.OcAssistChip
import com.whitemoon319.ocvault.ui.design.OcFilterChip
import com.whitemoon319.ocvault.ui.design.OcExtendedFab
import com.whitemoon319.ocvault.ui.design.Icon
import com.whitemoon319.ocvault.ui.design.IconButton
import androidx.compose.material3.MaterialTheme
import com.whitemoon319.ocvault.ui.design.Scaffold
import com.whitemoon319.ocvault.ui.design.Surface
import com.whitemoon319.ocvault.ui.design.Text
import com.whitemoon319.ocvault.ui.design.TextButton
import com.whitemoon319.ocvault.ui.design.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.whitemoon319.ocvault.ui.theme.OpaqueTheme
import com.whitemoon319.ocvault.data.model.Oc
import com.whitemoon319.ocvault.data.model.Relation
import com.whitemoon319.ocvault.data.model.RelationDirection
import com.whitemoon319.ocvault.data.model.Stamp
import com.whitemoon319.ocvault.data.model.TimelineMath
import com.whitemoon319.ocvault.ui.timeline.StampDialog
import com.whitemoon319.ocvault.ui.timeline.stampText
import com.whitemoon319.ocvault.ui.VaultViewModel
import com.whitemoon319.ocvault.ui.components.OcAvatar
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random
import com.whitemoon319.ocvault.R
import com.whitemoon319.ocvault.ui.theme.Radius
import com.whitemoon319.ocvault.ui.theme.Spacing
import com.whitemoon319.ocvault.ui.text.tr

/*
 * 关系图这块「画布」：节点框（SlotBox）、可拖动缩放的手绘图区（GraphArea）、
 * 右侧的关系面板（RelationPanel）与列表行（RelationRow）。
 *
 * 从 RelationScreen.kt 搬出来的。画布本身是个独立的东西 —— 它需要
 * 「谁、谁跟谁、位置、筛选」这四样入口，不关心页面顶栏长什么样。
 */

/* ------------------------- 关系抽屉：触发按钮 + 面板 ------------------------- */

/**
 * 「全部关系 (N)」的触发胶囊。
 *
 * 原来是常驻在页面最底部的贴底面板 —— 它和悬浮底栏上下直接相接，
 * 两块毛玻璃挤成一条，看起来像同一个控件被切成了两半，谁也不像悬浮的。
 *
 * 改成「一颗浮起来的胶囊 + 点开才有抽屉」之后：
 *   · 平时只占一行高度，图区（关系网）完整露出来；
 *   · 真正要看清单时才有面板，而且面板盖在底栏之上、自带圆角与阴影，
 *     层次是「内容 < 胶囊 < 抽屉 < 底栏」里最清楚的一种。
 */
@Composable
internal fun RelationScopeButton(
    relations: List<Relation>,
    selectedName: String?,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Surface(
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        tonalElevation = 3.dp,
        modifier = modifier
            .shadow(6.dp, CircleShape)
            .clickable { onClick() },
    ) {
        Row(
            Modifier.padding(horizontal = Spacing.listHorizontal, vertical = Spacing.listItemVertical),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
        ) {
            Text(
                if (selectedName != null) {
                    tr(R.string.rel_scope_one, selectedName.ifBlank { tr(R.string.ed_untitled) }, relations.size)
                } else {
                    tr(R.string.rel_scope_all, relations.size)
                },
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Icon(
                imageVector = Icons.Outlined.ExpandLess,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

/**
 * 从底部升起的「全部关系」抽屉。
 *
 * 底部留 `barInset` 让给悬浮底栏：抽屉自己的底边停在胶囊上沿以上，
 * 于是两块玻璃之间有明确的间隔，不再互相压。
 */
@Composable
internal fun RelationSheet(
    onGroupPlay: (List<String>) -> Unit,
    onChronicle: (Relation) -> Unit,
    visible: Boolean,
    relations: List<Relation>,
    ocById: Map<String, Oc>,
    selectedName: String?,
    barInset: androidx.compose.ui.unit.Dp,
    onDismiss: () -> Unit,
    onOpen: (String) -> Unit,
) {
    Box(Modifier.fillMaxSize()) {
        AnimatedVisibility(
            visible = visible,
            enter = fadeIn(tween(180)),
            exit = fadeOut(tween(180)),
        ) {
            Box(
                Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.32f))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = onDismiss,
                    ),
            )
        }
        AnimatedVisibility(
            visible = visible,
            enter = slideInVertically(tween(260)) { it } + fadeIn(tween(160)),
            exit = slideOutVertically(tween(220)) { it } + fadeOut(tween(160)),
            modifier = Modifier.align(Alignment.BottomCenter),
        ) {
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                /* 四角圆角：它是一张浮起来的卡片，不是贴底的抽屉 */
                shape = RoundedCornerShape(Radius.card),
                tonalElevation = 3.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    /* 整张卡片停在胶囊上方 —— 白色底面不能铺到屏幕底，
                       否则底栏会像一张贴纸粘在抽屉下沿 */
                    .padding(start = Spacing.md, end = Spacing.md, bottom = barInset)
                    .shadow(16.dp, RoundedCornerShape(Radius.card)),
            ) {
                Column(
                    Modifier
                        .fillMaxWidth(),
                ) {
                    /* 抓手：告诉用户这块能往下拖/关 */
                    Box(
                        Modifier
                            .padding(top = Spacing.snug)
                            .align(Alignment.CenterHorizontally)
                            .width(36.dp)
                            .height(4.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)),
                    )
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .padding(start = Spacing.xl, end = Spacing.sm, top = Spacing.snug, bottom = Spacing.tight),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            if (selectedName != null) {
                                tr(R.string.rel_scope_one, selectedName.ifBlank { tr(R.string.ed_untitled) }, relations.size)
                            } else {
                                tr(R.string.rel_scope_all, relations.size)
                            },
                            style = MaterialTheme.typography.titleMedium,
                            modifier = Modifier.weight(1f),
                        )
                        IconButton(onClick = onDismiss) {
                            Icon(
                                Icons.Outlined.ExpandMore,
                                contentDescription = tr(R.string.rel_collapse_list),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }

                    if (relations.isNotEmpty()) {
                        val actors = relations.flatMap { listOf(it.fromId, it.toId) }.distinct()
                        TextButton(tr(R.string.gp_new), { onGroupPlay(actors) },
                            Modifier.padding(start = Spacing.listHorizontal, end = Spacing.listHorizontal, bottom = Spacing.sm))
                    }
                    if (relations.isEmpty()) {
                        Box(
                            Modifier.fillMaxWidth().height(96.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                tr(R.string.rel_scope_empty),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    } else {
                        LazyColumn(
                            modifier = Modifier.fillMaxWidth().heightIn(max = 360.dp),
                            contentPadding = PaddingValues(
                                start = Spacing.lg,
                                end = Spacing.lg,
                                bottom = Spacing.lg,
                            ),
                            verticalArrangement = Arrangement.spacedBy(Spacing.sm),
                        ) {
                            items(relations, key = { it.id }) { rel ->
                                RelationRow(
                                    rel = rel,
                                    from = ocById[rel.fromId],
                                    to = ocById[rel.toId],
                                    onClick = { onOpen(rel.id) },
                                )
                                TextButton(tr(R.string.bond_log), { onChronicle(rel) })
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun RelationRow(rel: Relation, from: Oc?, to: Oc?, onClick: () -> Unit) {
    Card(
        onClick = onClick,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
        shape = MaterialTheme.shapes.medium,
    ) {
        Row(
            Modifier.fillMaxWidth().padding(Spacing.snug),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (from != null) OcAvatar(from, size = 28.dp)
            Column(Modifier.weight(1f).padding(horizontal = Spacing.snug)) {
                Text(
                    "${from?.name?.ifBlank { "?" } ?: "?"} ${when (rel.direction) {
                        RelationDirection.Mutual -> "↔"
                        RelationDirection.Undirected -> "—"
                        RelationDirection.Directed -> "→"
                    }} ${to?.name?.ifBlank { "?" } ?: "?"}",
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    buildString {
                        append(rel.type)
                        if (rel.note.isNotBlank()) append(" · ").append(rel.note)
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                repeat(5) { i ->
                    Box(
                        Modifier
                            .size(5.dp)
                            .background(
                                if (i < rel.intensity) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.outline.copy(alpha = 0.35f),
                                CircleShape,
                            )
                    )
                }
            }
        }
    }
}
