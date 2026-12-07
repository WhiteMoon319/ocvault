package com.whitemoon319.ocvault.ui.theme

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.FloatState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** 模糊滑块 100% 对应的最大模糊半径 */
const val MaxBackgroundBlur: Dp = 24.dp

/** 视差单侧最大横移，占屏宽比例 */
private const val PARALLAX_SHIFT = 0.04f

/** 视差恒定放大：两侧各溢出 5%，大于 [PARALLAX_SHIFT] 才不会横移到露边 */
private const val PARALLAX_ZOOM = 1.1f

/**
 * 背景图层。移植自 Aliothmoon/MAA-Meow 的 `theme/MaaBackground.kt`。
 *
 * 三件事叠在同一个 Image 的 modifier 链上，顺序不能换：
 * 1. 先恒定放大 1.1 —— 给视差留出横向余量，否则移到尽头会露出底色边；
 * 2. 再按当前 Tab 位置横移 ≤4% 屏宽；
 * 3. 最后才 blur —— 先移后糊，边缘才不会糊出屏幕外。
 */
@Composable
private fun BoxScope.BackgroundImageLayer(
    image: ImageBitmap,
    imageAlpha: Float,
    scrimColor: Color,
    scrimAlpha: Float,
    blurRadius: Dp,
    parallax: (() -> Float)?,
) {
    /* 先恒定放大留出溢出量，再随位置连续横移，静止时每个 Tab 停在不同位置 */
    val parallaxLayer = parallax?.let { readPosition ->
        Modifier.graphicsLayer {
            scaleX = PARALLAX_ZOOM
            scaleY = PARALLAX_ZOOM
            translationX = readPosition().coerceIn(-1f, 1f) * size.width * PARALLAX_SHIFT
        }
    } ?: Modifier
    Image(
        bitmap = image,
        contentDescription = null,
        contentScale = ContentScale.Crop,
        alpha = imageAlpha.coerceIn(0f, 1f),
        modifier = Modifier
            .matchParentSize()
            .then(parallaxLayer)
            .then(if (blurRadius > 0.dp) Modifier.blur(blurRadius) else Modifier),
    )
    if (scrimAlpha > 0f) {
        Box(
            modifier = Modifier
                .matchParentSize()
                .background(scrimColor.copy(alpha = scrimAlpha.coerceIn(0f, 1f))),
        )
    }
}

/**
 * 应用级背景包装：有背景图时套用玻璃配色并在内容之下绘制背景，无图时透传内容。
 *
 * 挂在根层（`MainActivity` 的 `setContent`），让主界面与所有子页面共用同一背景与配色。
 *
 * ── 与 MAA-Meow 的唯一差异 ──────────────────────────────────
 *
 * 多一个 [surfaceAlpha] 参数。MAA-Meow 是「有图即玻璃」，没有开关；本项目设置页里
 * 有「玻璃卡片」这一项（用户会关掉它看实心卡片），所以把 surface 的不透明度
 * 提成参数：`GLASS_SURFACE_ALPHA`（0.82）= 开，`1f` = 关。
 *
 * 注意「关」不等于「退回原配色」—— 有图时底色必须仍然透明，否则
 * `Scaffold(containerColor = background)` 会把图整片盖住。这是上一个 bug 的根因。
 *
 * @param parallax 主界面分页位置（-1~1），由 VaultApp 上报；减弱动效时不启用视差
 */
@Composable
fun AppBackgroundHost(
    image: ImageBitmap?,
    imageAlpha: Float,
    scrimAlpha: Float,
    blurRadius: Dp,
    monetFromWallpaper: Boolean,
    parallax: FloatState,
    surfaceAlpha: Float = GLASS_SURFACE_ALPHA,
    content: @Composable () -> Unit,
) {
    val baseScheme = MaterialTheme.colorScheme
    val isDark = baseScheme.background.luminance() < 0.5f
    /* 取色（含缩放与大图取样）较重，放后台线程算；算完前先用原配色，避免组合期阻塞主线程 */
    var monetScheme by remember(image, isDark, monetFromWallpaper) {
        mutableStateOf<ColorScheme?>(null)
    }
    LaunchedEffect(image, isDark, monetFromWallpaper) {
        monetScheme = if (image != null && monetFromWallpaper) {
            withContext(Dispatchers.Default) { monetColorScheme(image, isDark) }
        } else {
            null
        }
    }
    val hasImage = image != null
    val effectiveBase = if (hasImage) monetScheme ?: baseScheme else baseScheme
    val activeScheme = remember(hasImage, effectiveBase, surfaceAlpha) {
        when {
            !hasImage -> effectiveBase
            surfaceAlpha >= 1f -> effectiveBase.withTransparentBackground()
            else -> effectiveBase.toGlass(surfaceAlpha)
        }
    }
    /* 取值函数保持同一实例，免得每次重组都重建 modifier 链 */
    val readParallax = remember(parallax) { { parallax.floatValue } }
    val reduceMotion = LocalReduceMotion.current
    /* 单一组合槽位，切壁纸不重建导航子树 */
    CompositionLocalProvider(LocalOpaqueColorScheme provides effectiveBase) {
        ProvideColorScheme(activeScheme) {
            Box(modifier = Modifier.fillMaxSize()) {
                if (image != null) {
                    BackgroundImageLayer(
                        image = image,
                        imageAlpha = imageAlpha,
                        scrimColor = effectiveBase.background,
                        scrimAlpha = scrimAlpha,
                        blurRadius = blurRadius,
                        parallax = if (reduceMotion) null else readParallax,
                    )
                }
                content()
            }
        }
    }
}