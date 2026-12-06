package com.whitemoon319.ocvault.ui.theme

import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat

/*
 * 配色只做一套主色 + 中性色阶。
 *
 * 档案类应用的内容是文字，界面越安静越好；彩色留给用户自己给每个 OC
 * 选的那个颜色（Oc.colorArgb），那才是页面上唯一该跳出来的东西。
 */
private val Plum = Color(0xFF6C5CE7)
private val PlumDark = Color(0xFF8B7BF0)
private val Ink = Color(0xFF14131A)
private val Paper = Color(0xFFFAF9FC)
private val Surface1 = Color(0xFFFFFFFF)
private val Surface2 = Color(0xFFF1EFF7)

private val LightColors = lightColorScheme(
    primary = Plum,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFE6E1FF),
    onPrimaryContainer = Color(0xFF1E1338),
    secondary = Color(0xFF5C5A6B),
    background = Paper,
    onBackground = Ink,
    surface = Surface1,
    onSurface = Ink,
    surfaceVariant = Surface2,
    onSurfaceVariant = Color(0xFF4A4757),
    outline = Color(0xFFCFCBDC),
    error = Color(0xFFB3261E),
)

private val DarkColors = darkColorScheme(
    primary = PlumDark,
    onPrimary = Color(0xFF16112B),
    primaryContainer = Color(0xFF302659),
    onPrimaryContainer = Color(0xFFE6E1FF),
    secondary = Color(0xFFB9B5C9),
    background = Color(0xFF0F0E15),
    onBackground = Color(0xFFEBE9F2),
    surface = Color(0xFF17161F),
    onSurface = Color(0xFFEBE9F2),
    surfaceVariant = Color(0xFF232130),
    onSurfaceVariant = Color(0xFFB9B5C9),
    outline = Color(0xFF413D52),
    error = Color(0xFFFFB4AB),
)

/**
 * 中文字形比拉丁字母「矮」且密，行高按 1.5 倍给，默认的 1.2 会挤成一团。
 */
private val AppTypography = Typography(
    headlineMedium = TextStyle(fontSize = 26.sp, lineHeight = 34.sp, fontWeight = FontWeight.SemiBold),
    titleLarge = TextStyle(fontSize = 20.sp, lineHeight = 28.sp, fontWeight = FontWeight.SemiBold),
    titleMedium = TextStyle(fontSize = 16.sp, lineHeight = 24.sp, fontWeight = FontWeight.Medium),
    bodyLarge = TextStyle(fontSize = 15.sp, lineHeight = 23.sp),
    bodyMedium = TextStyle(fontSize = 14.sp, lineHeight = 22.sp),
    bodySmall = TextStyle(fontSize = 12.sp, lineHeight = 18.sp),
    labelSmall = TextStyle(fontSize = 11.sp, lineHeight = 16.sp, fontWeight = FontWeight.Medium),
)

@Composable
fun OcTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    val colors = if (darkTheme) DarkColors else LightColors
    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as Activity).window
            // 状态栏图标颜色跟着主题走，否则深色背景下看不见时间
            WindowCompat.getInsetsController(window, view).isAppearanceLightStatusBars = !darkTheme
        }
    }
    MaterialTheme(colorScheme = colors, typography = AppTypography, content = content)
}