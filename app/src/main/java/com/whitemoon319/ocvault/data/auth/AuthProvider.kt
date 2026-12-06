package com.whitemoon319.ocvault.data.auth

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * 登录态。
 *
 * 刻意不带 refresh()：后端 token 14 天有效、不发 refresh_token，
 * 过期就是重新登一次。留一个假接口只会让人误以为能自动续期。
 */
data class Session(
    val token: String,
    val userId: String,
    val username: String,
    val displayName: String,
    val expiresAt: Long,
    /** true = 本地模拟身份，没有真 token。M1 全是 true */
    val mock: Boolean = false,
) {
    fun isAlive(now: Long = System.currentTimeMillis()): Boolean = now < expiresAt

    /** 剩余天数，负数是已过期 */
    fun daysLeft(now: Long = System.currentTimeMillis()): Long =
        (expiresAt - now) / (24L * 3600 * 1000)
}

interface AuthProvider {
    /**
     * 当前会话，可观察。
     *
     * 用 StateFlow 而不是 `current()` 轮询：设置页要在登录/登出/被踢下线
     * 时立刻换掉那一块 UI，而这三件事都发生在后台协程里。
     */
    val session: StateFlow<Session?>

    suspend fun login(username: String, password: String): Result<Session>

    suspend fun logout()

    fun current(): Session?
}

/**
 * M1 用的假身份，保留下来当作「纯本地模式」。
 *
 * 它的意义不是占位，而是让上层从第一天起就按「可能没登录、可能登录过期」
 * 来写。切到真实现时调用方一行都不用改 —— 这就是接口早定的价值。
 */
class MockAuthProvider : AuthProvider {

    private val _session = MutableStateFlow<Session?>(
        Session(
            token = "mock-local-token",
            userId = "local",
            username = "local",
            displayName = "本地档案库",
            // 永不过期：本地模式下没有「重新登录」这个动作可做
            expiresAt = Long.MAX_VALUE,
            mock = true,
        )
    )

    override val session: StateFlow<Session?> = _session.asStateFlow()

    override suspend fun login(username: String, password: String): Result<Session> {
        // 本地模式不校验任何东西，输入的密码不会被存下来，也不会被发出去
        val s = Session(
            token = "mock-local-token",
            userId = "local",
            username = username.ifBlank { "local" },
            displayName = username.ifBlank { "本地档案库" },
            expiresAt = Long.MAX_VALUE,
            mock = true,
        )
        _session.value = s
        return Result.success(s)
    }

    override suspend fun logout() {
        _session.value = null
    }

    override fun current(): Session? = _session.value
}