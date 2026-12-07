package com.whitemoon319.ocvault.ui.theme

import android.annotation.SuppressLint
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.core.graphics.scale
import com.google.android.material.color.utilities.DynamicColor
import com.google.android.material.color.utilities.DynamicScheme
import com.google.android.material.color.utilities.MaterialDynamicColors
import com.google.android.material.color.utilities.Hct
import com.google.android.material.color.utilities.QuantizerCelebi
import com.google.android.material.color.utilities.SchemeTonalSpot
import com.google.android.material.color.utilities.Score

/**
 * 原生莫奈取色：用 Material Color Utilities（与系统动态取色同一套算法）从背景图
 * 提取种子色，生成整套 [ColorScheme]。
 *
 * 移植自 Aliothmoon/MAA-Meow 的 `theme/Monet.kt`，逻辑未改。
 *
 * 图片过小或无法取色时返回 null，由调用方回退到原配色 —— 这条兜底很重要：
 * 一张纯黑或纯白的图取不出有意义的种子色，硬用会得到一套灰扑扑的配色，
 * 比原配色难看，还不如不换。
 */
@SuppressLint("RestrictedApi")
fun monetColorScheme(image: ImageBitmap, dark: Boolean): ColorScheme? {
    val seed = extractSeedColor(image) ?: return null
    return SchemeTonalSpot(Hct.fromInt(seed), dark, 0.0).toComposeColorScheme()
}

/** 取色用的采样边长上限；先降采样到该量级再取像素，避免高分辨率壁纸产生大块临时分配 */
private const val TARGET_SAMPLE_SIDE = 64

/** 降采样到约 [TARGET_SAMPLE_SIDE] 像素量级后量化取种子色。 */
@SuppressLint("RestrictedApi")
private fun extractSeedColor(image: ImageBitmap): Int? {
    val source = image.asAndroidBitmap()
    val width = source.width
    val height = source.height
    if (width <= 0 || height <= 0) return null
    return runCatching {
        val longSide = maxOf(width, height)
        val scaled = if (longSide > TARGET_SAMPLE_SIDE) {
            val ratio = TARGET_SAMPLE_SIDE.toFloat() / longSide
            source.scale(
                (width * ratio).toInt().coerceAtLeast(1),
                (height * ratio).toInt().coerceAtLeast(1),
                filter = false,
            )
        } else {
            null
        }
        try {
            val sample = scaled ?: source
            val buffer = IntArray(sample.width * sample.height)
            sample.getPixels(buffer, 0, sample.width, 0, 0, sample.width, sample.height)
            if (buffer.isEmpty()) return null
            val quantized = QuantizerCelebi.quantize(buffer, 128)
            Score.score(quantized).firstOrNull()
        } finally {
            /* 只回收自己创建的缩放副本，源位图归 ImageBitmap 所有 */
            scaled?.recycle()
        }
    }.getOrNull()
}

/**
 * 把 MCU 动态方案映射为 Compose 配色。
 *
 * [DynamicScheme] 上只有 palette（primaryPalette 之类），没有 primary / onPrimary
 * 这些语义色 —— 语义层在 [MaterialDynamicColors] 上，每个颜色是一个
 * [DynamicColor]，必须拿 scheme 去求值（getArgb）。
 */
@SuppressLint("RestrictedApi")
private fun DynamicScheme.toComposeColorScheme(): ColorScheme {
    val mdc = MaterialDynamicColors()
    fun c(color: DynamicColor) = Color(color.getArgb(this))
    return (if (isDark) darkColorScheme() else lightColorScheme()).copy(
        primary = c(mdc.primary()),
        onPrimary = c(mdc.onPrimary()),
        primaryContainer = c(mdc.primaryContainer()),
        onPrimaryContainer = c(mdc.onPrimaryContainer()),
        secondary = c(mdc.secondary()),
        onSecondary = c(mdc.onSecondary()),
        secondaryContainer = c(mdc.secondaryContainer()),
        onSecondaryContainer = c(mdc.onSecondaryContainer()),
        tertiary = c(mdc.tertiary()),
        onTertiary = c(mdc.onTertiary()),
        tertiaryContainer = c(mdc.tertiaryContainer()),
        onTertiaryContainer = c(mdc.onTertiaryContainer()),
        error = c(mdc.error()),
        onError = c(mdc.onError()),
        errorContainer = c(mdc.errorContainer()),
        onErrorContainer = c(mdc.onErrorContainer()),
        background = c(mdc.background()),
        onBackground = c(mdc.onBackground()),
        surface = c(mdc.surface()),
        onSurface = c(mdc.onSurface()),
        surfaceVariant = c(mdc.surfaceVariant()),
        onSurfaceVariant = c(mdc.onSurfaceVariant()),
        surfaceTint = c(mdc.primary()),
        inverseSurface = c(mdc.inverseSurface()),
        inverseOnSurface = c(mdc.inverseOnSurface()),
        inversePrimary = c(mdc.inversePrimary()),
        outline = c(mdc.outline()),
        outlineVariant = c(mdc.outlineVariant()),
        scrim = c(mdc.scrim()),
        surfaceBright = c(mdc.surfaceBright()),
        surfaceDim = c(mdc.surfaceDim()),
        surfaceContainer = c(mdc.surfaceContainer()),
        surfaceContainerHigh = c(mdc.surfaceContainerHigh()),
        surfaceContainerHighest = c(mdc.surfaceContainerHighest()),
        surfaceContainerLow = c(mdc.surfaceContainerLow()),
        surfaceContainerLowest = c(mdc.surfaceContainerLowest()),
    )
}