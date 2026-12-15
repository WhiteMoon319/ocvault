package com.whitemoon319.ocvault.ui.text

import androidx.core.content.edit
import android.content.Context
import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.res.stringResource
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * 文风偏好：雅言 / 白话。
 *
 * ── 为什么不是语言包 ──────────────────────────────────────
 *
 * 资源目录能表达的维度是「语言 / 地区 / 脚本」，表达不了「同一种语言里的两种
 * 文风」。想用 `values-zh-rCN` 装白话、默认装雅言是不行的：zh-CN 设备永远会
 * 命中 zh-rCN，于是中文用户再也切不回雅言；反过来把雅言放 zh-rCN，白话就成
 * 了「只有外国设备才看得到」的东西。
 *
 * 所以文风不交给 Locale，交给一个开关：每个界面文案在 strings.xml 里有两个
 * key（`X` 白话、`X_lit` 雅言），[tr] 依这个开关选一个。
 *
 * 这样三个维度互不干扰：
 *   系统语言  → 中文 / 英文（保留了 en 语言包）
 *   文风开关  → 雅言 / 白话（两种中文写法都留着）
 *
 * 用 SharedPreferences 而不是 Room：这是纯显示偏好，不属于档案内容，也没必要
 * 跟着同步走 —— 一台机器爱雅言、另一台爱白话，各随其便。
 */
object StylePref {
    private const val PREFS = "oc_style"
    private const val KEY = "literary"

    private var loaded = false

    /** 默认雅言：这是这个 App 的眉眼，不该让新用户先看到一份平白的版本 */
    private val _literary = MutableStateFlow(true)
    val literary: StateFlow<Boolean> = _literary.asStateFlow()

    /** 在 composition 一开始调一次。重复调用无害（loaded 挡住） */
    fun attach(ctx: Context) {
        if (loaded) return
        loaded = true
        val p = ctx.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        _literary.value = p.getBoolean(KEY, true)
    }

    fun set(ctx: Context, on: Boolean) {
        val p = ctx.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        p.edit { putBoolean(KEY, on) }
        _literary.value = on
    }
}

/**
 * 当前文风。由 MainActivity 在 OcTheme 里提供，全局只此一处。
 *
 * 用 static 而不是 dynamic：文风不会频繁变（只在设置里点一下），
 * 而它是**每次读字符串都要查**的东西，dynamic 会让所有读文案的组合都参与重订阅。
 */
val LocalLiterary = staticCompositionLocalOf { true }

/**
 * 取一条界面文案。
 *
 * 白话版本永远存在（原 key）；雅言版本可能没有（没写 `_lit`），那就退回白话 ——
 * 宁可让某一句话显得平一点，也不要因为它缺翻译而空白或崩溃。
 */
@Composable
fun tr(@StringRes plainId: Int): String {
    if (!LocalLiterary.current) return stringResource(plainId)
    val litId = LiteraryMap.litOf(plainId)
    return stringResource(if (litId != 0) litId else plainId)
}

/** 带着参数的版本。参数个数与占位符一一对应，和 stringResource 一样。 */
@Composable
fun tr(@StringRes plainId: Int, vararg args: Any): String {
    if (!LocalLiterary.current) return stringResource(plainId, *args)
    val litId = LiteraryMap.litOf(plainId)
    return stringResource(if (litId != 0) litId else plainId, *args)
}