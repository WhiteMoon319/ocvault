package com.whitemoon319.ocvault.data.ai

import androidx.core.content.edit
import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * AI 服务配置 —— 让作者用自己的 API Key 直连任意 OpenAI 兼容接口。
 *
 * ── 为什么要有这条路 ──────────────────────────────────────────
 *
 * 内置的 AI 走自建后端（`/oc/ai/…`）：要注册账号，费用由服务端代付。
 * 但很多人手里已经有 key（OpenAI、DeepSeek、通义、各种中转站），让他们
 * 再走一遍服务端，既多花一份钱，也多一次「登录失效」的可能。
 *
 * 两条路用的 prompt 完全一致 —— 否则同一个功能在两边给出不同结果，
 * 用户无法判断哪个可信。
 *
 * ── 为什么 key 单独存 ─────────────────────────────────────────
 *
 * 其余三项（开关 / 地址 / 模型）是普通偏好，读出来要进 StateFlow 给 UI 用；
 * API Key 不一样：它是钱。所以它放在 EncryptedSharedPreferences 里
 * （与登录 token 同一套 Android Keystore 加密），且**不进 StateFlow** ——
 * UI 只能知道「有没有设置过」，不能把明文读出来显示。
 */
object AiConfig {

    private const val PREFS = "oc_ai"
    private const val SECURE_PREFS = "oc_ai_secure"

    private const val KEY_USE_OWN = "use_own_key"
    private const val KEY_BASE = "base_url"
    private const val KEY_MODEL = "model"
    private const val KEY_API_KEY = "api_key"

    /** 默认指向官方。大多数中转站只是把 host 换掉，路径仍是 /v1 */
    const val DEFAULT_BASE = "https://api.openai.com/v1"

    /**
     * 默认模型。选它是因为便宜且够用 —— 这几个任务（出题 / 拆字段 / 校对）
     * 都不需要最强模型，反而是要跑很多次。
     */
    const val DEFAULT_MODEL = "gpt-4o-mini"

    data class State(
        val useOwnKey: Boolean = false,
        val baseUrl: String = DEFAULT_BASE,
        val model: String = DEFAULT_MODEL,
        /** 只表示「存过 key」，不是 key 本身 */
        val hasApiKey: Boolean = false,
        // 仅用于使旧确认失效，不持久化，也不包含密钥内容。
        val revision: Long = 0,
    ) {
        internal fun revised(next: State, keyWritten: Boolean = false): State =
            if (keyWritten || next != this) next.copy(revision = revision + 1) else this
    }

    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state.asStateFlow()

    /** 当前是否应该走自带 key 这条路 */
    fun isActive(): Boolean = _state.value.let { it.useOwnKey && it.hasApiKey }

    private fun prefs(ctx: Context) =
        ctx.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private fun secure(ctx: Context): SharedPreferences {
        val key = MasterKey.Builder(ctx)
            .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
            .build()
        return EncryptedSharedPreferences.create(
            ctx,
            SECURE_PREFS,
            key,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
        )
    }

    /**
     * 启动时读一次。
     *
     * 解密失败（Keystore 被清、换设备恢复备份）时 `hasApiKey` 一律当 false，
     * 不抛 —— 抛的话 App 启动就崩，而用户只是需要重新填一次 key。
     */
    @Synchronized
    fun attach(ctx: Context) {
        val p = prefs(ctx)
        val hasKey = runCatching {
            secure(ctx).getString(KEY_API_KEY, null)?.isNotBlank() == true
        }.getOrDefault(false)
        val current = _state.value
        _state.value = current.revised(current.copy(
            useOwnKey = p.getBoolean(KEY_USE_OWN, false),
            baseUrl = p.getString(KEY_BASE, DEFAULT_BASE)?.takeIf { it.isNotBlank() } ?: DEFAULT_BASE,
            model = p.getString(KEY_MODEL, DEFAULT_MODEL)?.takeIf { it.isNotBlank() } ?: DEFAULT_MODEL,
            hasApiKey = hasKey,
        ))
    }

    /** 只有真正要发请求时才读明文 */
    fun apiKey(ctx: Context): String? = runCatching {
        secure(ctx).getString(KEY_API_KEY, null)?.takeIf { it.isNotBlank() }
    }.getOrNull()

    fun setUseOwnKey(ctx: Context, value: Boolean) =
        update(ctx) { it.copy(useOwnKey = value) }

    fun setBaseUrl(ctx: Context, value: String) =
        update(ctx) { it.copy(baseUrl = value.trim().ifBlank { DEFAULT_BASE }) }

    fun setModel(ctx: Context, value: String) =
        update(ctx) { it.copy(model = value.trim().ifBlank { DEFAULT_MODEL }) }

    /** 传空串表示清除 */
    @Synchronized
    fun setApiKey(ctx: Context, value: String) {
        val written = runCatching {
            if (value.isBlank()) secure(ctx).edit { remove(KEY_API_KEY) }
            else secure(ctx).edit { putString(KEY_API_KEY, value.trim()) }
        }.isSuccess
        val available = !apiKey(ctx).isNullOrBlank()
        update(ctx, keyWritten = written) { it.copy(hasApiKey = available) }
    }

    @Synchronized
    private fun update(ctx: Context, keyWritten: Boolean = false, block: (State) -> State) {
        val current = _state.value
        val next = current.revised(block(current), keyWritten)
        _state.value = next
        prefs(ctx).edit {
            putBoolean(KEY_USE_OWN, next.useOwnKey)
            putString(KEY_BASE, next.baseUrl)
            putString(KEY_MODEL, next.model)
        }
    }

    /**
     * 把用户填的地址补成完整的 chat/completions 端点。
     *
     * 用户可能填三种东西：
     *   https://api.openai.com           → 补 /v1/chat/completions
     *   https://api.openai.com/v1        → 只补 /chat/completions
     *   https://x.com/v1/chat/completions → 原样使用
     *
     * 判断依据是「路径里是否已经出现过 /v1」，而不是看结尾 —— 中转站
     * 常见 `https://x.com/openai/v1` 这种带前缀的写法。
     */
    fun chatEndpoint(baseUrl: String): String {
        val b = baseUrl.trim().trimEnd('/')
        if (b.isEmpty()) return DEFAULT_BASE + "/chat/completions"
        if (b.endsWith("/chat/completions")) return b
        if (b.contains("/v1")) return "$b/chat/completions"
        return "$b/v1/chat/completions"
    }
}
