package com.whitemoon319.ocvault.ui.theme.design

import androidx.core.content.edit
import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * 外观设置 —— 结构照搬 SukiSU-Nova 的 `AppSettings` / `ThemeController`。
 *
 * ── 为什么是「四个开关」而不是「一堆色值」 ──────────────────────
 *
 * SukiSU 的主题里没有任何一处手写颜色。用户能调的只有四件事：
 *
 *   1. ColorMode     —— 跟系统 / 强制浅 / 强制深
 *   2. keyColor      —— 一颗种子色
 *   3. paletteStyle  —— 怎么从种子里取色（tonal spot / vibrant / …）
 *   4. colorSpec     —— 用哪一代 Material 色彩规范（2021 / 2025）
 *
 * 52 个 token 全部由这四项推导出来。所以「换主题」不是换一套写死的配色，
 * 而是换一次推导 —— 这是它和我们原来手写 `projectMiuixColors` 的根本区别。
 */

/** 深色模式。对应 SukiSU 的 `ColorMode`（去掉 Monet 系列：本项目不取壁纸色）。 */
enum class ColorMode {
    /** 跟随系统 */
    System,

    /** 强制浅色 */
    Light,

    /** 强制深色 */
    Dark,
}

/**
 * 调色风格。取值与 miuix 的 `ThemePaletteStyle` 一一对应。
 *
 * 不做自由输入：这些是 material-color-utilities 支持的九种算法，
 * 每一种都是一套成熟的取色规则，乱填参数只会得到脏色。
 */
enum class PaletteStyle {
    /** 低饱和、有色调层次。MIUI / iOS 的默认观感 */
    TonalSpot,

    /** 几乎无彩，只有明暗层次 */
    Neutral,

    /** 高饱和 */
    Vibrant,

    /** 强对比、大色相跳变 */
    Expressive,

    /** 彩虹式多色相 */
    Rainbow,

    /** 多色相、低对比 */
    FruitSalad,

    /** 全灰 */
    Monochrome,

    /** 忠于种子色本身 */
    Fidelity,

    /** 从内容图取色（无图时退化为 TonalSpot） */
    Content,
}

/**
 * 深色下的表面色风格。
 *
 * 不是「深色模式开关」，而是深色模式**再往下**的一档：材质是什么颜色。
 * 两个取值对应两种真实的屏幕诉求：
 *
 *   Default —— 由种子推导的深色表面（深灰），卡片与背景之间有细微明暗差，
 *              层级靠明度表达，更接近 MIUI / iOS 的深色观感。
 *   Black   —— 背景与卡片压到 #000。OLED 屏上黑色像素不发光，纯黑更省电，
 *              但代价是卡片之间的明暗差没了，层级只能靠描边和留白。
 *
 * 只在深色下生效。浅色下这个设置被忽略，不去改它 —— 免得用户切回浅色再切
 * 回来时发现设置被重置了。
 */
enum class DarkStyle {
    Default,
    Black,
}

/** 色彩规范版本。2025 的动态色比 2021 更亮、更「有气」；2021 更稳、更灰。 */
enum class ColorSpec {
    Spec2021,
    Spec2025,
}

/** 一整套外观设置。整体替换而不是逐字段写，避免出现「半新半旧」的组合。 */
data class AppearanceState(
    val colorMode: ColorMode = ColorMode.System,
    /** 种子色（ARGB）。0 表示用品牌色 */
    val keyColor: Int = 0,
    val paletteStyle: PaletteStyle = PaletteStyle.TonalSpot,
    val colorSpec: ColorSpec = ColorSpec.Spec2025,
    /** 深色下的表面风格。浅色下不生效 */
    val darkStyle: DarkStyle = DarkStyle.Default,
)

/**
 * 外观设置的持久化与订阅。
 *
 * 形状照 [Design]：`attach(ctx)` 启动时读一次，之后全靠 StateFlow，
 * 切换即时生效不重启。用 SharedPreferences 而不是 DataStore —— 只有四个
 * 标量，引一个依赖不划算。
 */
object Appearance {
    private const val PREFS = "oc_appearance"
    private const val KEY_MODE = "color_mode"
    private const val KEY_SEED = "key_color"
    private const val KEY_STYLE = "palette_style"
    private const val KEY_SPEC = "color_spec"
    private const val KEY_DARK_STYLE = "dark_style"

    private val _state = MutableStateFlow(AppearanceState())

    val state: StateFlow<AppearanceState> = _state.asStateFlow()

    private fun prefs(ctx: Context) =
        ctx.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun attach(ctx: Context) {
        val p = prefs(ctx)
        _state.value = AppearanceState(
            colorMode = ColorMode.entries.firstOrNull { it.name == p.getString(KEY_MODE, null) }
                ?: ColorMode.System,
            keyColor = p.getInt(KEY_SEED, 0),
            paletteStyle = PaletteStyle.entries.firstOrNull { it.name == p.getString(KEY_STYLE, null) }
                ?: PaletteStyle.TonalSpot,
            colorSpec = ColorSpec.entries.firstOrNull { it.name == p.getString(KEY_SPEC, null) }
                ?: ColorSpec.Spec2025,
            darkStyle = DarkStyle.entries.firstOrNull { it.name == p.getString(KEY_DARK_STYLE, null) }
                ?: DarkStyle.Default,
        )
    }

    fun setColorMode(ctx: Context, value: ColorMode) = update(ctx) { it.copy(colorMode = value) }

    fun setKeyColor(ctx: Context, value: Int) = update(ctx) { it.copy(keyColor = value) }

    fun setPaletteStyle(ctx: Context, value: PaletteStyle) =
        update(ctx) { it.copy(paletteStyle = value) }

    fun setColorSpec(ctx: Context, value: ColorSpec) = update(ctx) { it.copy(colorSpec = value) }

    fun setDarkStyle(ctx: Context, value: DarkStyle) = update(ctx) { it.copy(darkStyle = value) }

    private fun update(ctx: Context, block: (AppearanceState) -> AppearanceState) {
        val next = block(_state.value)
        _state.value = next
        prefs(ctx).edit {
            putString(KEY_MODE, next.colorMode.name)
            putInt(KEY_SEED, next.keyColor)
            putString(KEY_STYLE, next.paletteStyle.name)
            putString(KEY_SPEC, next.colorSpec.name)
            putString(KEY_DARK_STYLE, next.darkStyle.name)
        }
    }
}

/**
 * 可选种子色 —— 直接照搬 SukiSU 的 `keyColorOptions`，末尾补上本项目的松烟绿。
 *
 * 这些都是 Material 的标准色板色：红 / 粉 / 紫 / 靛 / 蓝 / 青 / 绿 / 柠檬 / 橙 / 棕 / 灰蓝。
 * 换成任意一颗，整盘 token 一起变，不会出现某个组件不跟手的情况。
 */
val KeyColorOptions: List<Int> = listOf(
    0xFFF44336.toInt(),
    0xFFE91E63.toInt(),
    0xFF9C27B0.toInt(),
    0xFF673AB7.toInt(),
    0xFF3F51B5.toInt(),
    0xFF2196F3.toInt(),
    0xFF00BCD4.toInt(),
    0xFF009688.toInt(),
    0xFF4FAF50.toInt(),
    0xFFFFEB3B.toInt(),
    0xFFFFC107.toInt(),
    0xFFFF9800.toInt(),
    0xFF795548.toInt(),
    0xFF607D8F.toInt(),
    /* 松烟绿：项目品牌色，排在最后一个，和上面的标准色区分开 */
    0xFF3F6B58.toInt(),
)