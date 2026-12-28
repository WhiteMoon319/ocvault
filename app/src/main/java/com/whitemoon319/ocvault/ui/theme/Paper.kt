package com.whitemoon319.ocvault.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.whitemoon319.ocvault.R
import com.whitemoon319.ocvault.ui.theme.design.PaperSettings

/** null keeps wallpaper, type, motion and the floating bar under MIUI X control. */
internal val LocalPaper = staticCompositionLocalOf<PaperSettings?> { null }
internal val BrushTitle = FontFamily(Font(R.font.folio_title))
internal val BrushLabel = FontFamily(Font(R.font.folio_label))
private val song = FontFamily(Font(R.font.folio_text))
private fun type(size: Int, leading: Int, face: FontFamily = song) =
    TextStyle(fontFamily = face, fontSize = size.sp, lineHeight = leading.sp)

internal val PaperType = Typography(
    displayLarge = type(50, 62, BrushTitle), displayMedium = type(42, 54, BrushTitle),
    displaySmall = type(34, 44, BrushTitle), headlineLarge = type(28, 38, BrushLabel),
    headlineMedium = type(24, 32, BrushLabel), headlineSmall = type(21, 28, BrushLabel),
    titleLarge = type(21, 28, BrushLabel), titleMedium = type(17, 24), titleSmall = type(15, 22),
    bodyLarge = type(16, 26), bodyMedium = type(14, 22), bodySmall = type(13, 20),
    labelLarge = type(14, 20), labelMedium = type(12, 18), labelSmall = type(11, 16),
)
internal val PaperShapes = Shapes(
    extraSmall = RoundedCornerShape(1.dp), small = RoundedCornerShape(2.dp),
    medium = RoundedCornerShape(3.dp), large = RoundedCornerShape(4.dp), extraLarge = RoundedCornerShape(6.dp),
)

internal fun paperPalette(dark: Boolean): androidx.compose.material3.ColorScheme {
    fun pigment(day: Long, night: Long) = Color(if (dark) night else day)
    val base = pigment(0xFFF7F4E9, 0xFF19241F)
    val ink = pigment(0xFF242921, 0xFFF0E7CF)
    val seal = pigment(0xFF993D2C, 0xFFF0AB8E)
    val pine = pigment(0xFF365E52, 0xFFA5CABA)
    val wood = pigment(0xFF755431, 0xFFE0C491)
    val surface = pigment(0xFFFEFBF1, 0xFF202E27)
    fun wash(density: Float) = lerp(base, ink, density)
    return (if (dark) darkColorScheme() else lightColorScheme()).copy(
        background = base, onBackground = ink, surface = surface, onSurface = ink,
        surfaceTint = surface, surfaceVariant = wash(.08f), onSurfaceVariant = wash(.74f),
        surfaceContainerLowest = base, surfaceContainerLow = wash(.035f), surfaceContainer = wash(.065f),
        surfaceContainerHigh = wash(.09f), surfaceContainerHighest = wash(.13f),
        surfaceBright = if (dark) wash(.16f) else surface, surfaceDim = if (dark) base else wash(.14f),
        outline = wash(.55f), outlineVariant = wash(.23f), inverseSurface = ink,
        inverseOnSurface = base, inversePrimary = pigment(0xFFF0AB8E, 0xFF993D2C),
        primary = seal, onPrimary = base, primaryContainer = lerp(base, seal, .16f), onPrimaryContainer = ink,
        secondary = pine, onSecondary = base, secondaryContainer = lerp(base, pine, .15f), onSecondaryContainer = ink,
        tertiary = wood, onTertiary = base, tertiaryContainer = lerp(base, wood, .16f), onTertiaryContainer = ink,
        error = pigment(0xFF90272A, 0xFFFFABA3), onError = base,
        errorContainer = lerp(base, seal, .22f), onErrorContainer = ink,
    )
}
