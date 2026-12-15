package com.whitemoon319.ocvault.ui.theme.design

import androidx.core.content.edit
import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * 设计语言：整个 App 的「外壳」长什么样。
 *
 * ── 为什么是一个全局开关，而不是给每个组件加参数 ────────────────
 *
 * 底栏、卡片、首页背景这些是**成套**的。如果做成「底栏用玻璃、卡片用实色」
 * 这种可混搭的开关，组合数会爆炸，而没有任何一种组合是有人认真调过的。
 * 一个二选一的开关，意味着两套都能各自调到「成立」。
 *
 * ── 为什么默认是 Material3 ──────────────────────────────────
 *
 * 老用户升级上来不该发现界面变了。新风格必须是**用户自己去开**的，
 * 而不是某次更新后突然出现在脸上。
 */
enum class DesignLanguage {
    /** Material 3：贴底导航栏、纯色面板。默认值。 */
    Material3,

    /**
     * MIUI X：悬浮胶囊底栏 + 液态玻璃。
     *
     * 玻璃依赖 `miuix-blur` 的真实背景采集（`Backdrop`），在 API 31 以下
     * 没有 RenderEffect，会退化成「半透明 + 描边」——描边仍然成立，
     * 只是没有模糊。见 [LiquidGlass.isSupported]。
     */
    Miuix,
}

/**
 * 设计语言的持久化与订阅。
 *
 * 照 [com.whitemoon319.ocvault.ui.appearance.Backdrop] 的形状写：
 * `attach(ctx)` 在 Activity 启动时读一次，之后全靠 StateFlow。
 * 不用 DataStore —— 这里只有一个枚举，为一个枚举引一个依赖不划算。
 */
object Design {
    private const val PREFS = "oc_design"
    private const val KEY_LANGUAGE = "language"

    private val _language = MutableStateFlow(DesignLanguage.Material3)

    /** 当前设计语言。UI 直接 collect，切换即时生效，不需重启。 */
    val language: StateFlow<DesignLanguage> = _language.asStateFlow()

    private fun prefs(ctx: Context) =
        ctx.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    /** 启动时读一次。值认不出来（改过枚举名 / 数据损坏）就退回默认 */
    fun attach(ctx: Context) {
        val name = prefs(ctx).getString(KEY_LANGUAGE, null)
        _language.value = DesignLanguage.entries.firstOrNull { it.name == name }
            ?: DesignLanguage.Material3
    }

    fun setLanguage(ctx: Context, value: DesignLanguage) {
        _language.value = value
        prefs(ctx).edit { putString(KEY_LANGUAGE, value.name) }
    }
}
