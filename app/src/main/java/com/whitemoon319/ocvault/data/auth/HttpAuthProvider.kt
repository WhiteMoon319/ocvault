package com.whitemoon319.ocvault.data.auth

import com.whitemoon319.ocvault.data.net.ApiException
import com.whitemoon319.ocvault.data.net.MeResponse
import com.whitemoon319.ocvault.data.net.OcApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * 真登录。
 *
 * ── 几条守则 ──────────────────────────────────────────────────
 *
 * 1. **服务不可达 ≠ 未登录**。网络抖动时把本地 session 清掉，用户会被莫名
 *    踢回登录页。只有后端明确回 401 才清。
 * 2. **登出先请求后端再清本地**，但后端失败也照样清 —— 退不出去比
 *    「服务端还留着一个已作废的 token」更难受，而那个 token 14 天后自己过期。
 * 3. **expiresAt 单位不保证**。后端从 ds-account 原样透传，可能是秒也可能是
 *    毫秒，差三个数量级。混了的话 `isAlive()` 会把刚登录的会话判成已过期。
 */
class HttpAuthProvider(private val store: TokenStore) : AuthProvider {

    private val _session = MutableStateFlow(store.load())

    override val session: StateFlow<Session?> = _session.asStateFlow()

    override suspend fun login(username: String, password: String): Result<Session> {
        if (username.isBlank() || password.isBlank()) {
            return Result.failure(IllegalArgumentException("用户名和密码不能为空"))
        }
        return runCatching {
            val r = OcApi.login(username, password)
            if (r.token.isBlank()) error("服务端没有返回 token")

            val s = Session(
                token = r.token,
                userId = r.user.id,
                username = r.user.username.ifBlank { username.trim() },
                displayName = r.user.displayName.ifBlank {
                    r.user.username.ifBlank { username.trim() }
                },
                expiresAt = normalizeExpiry(r.expiresAt),
                mock = false,
            )
            store.save(s)
            _session.value = s
            s
        }
    }

    override suspend fun logout() {
        val token = _session.value?.takeIf { !it.mock }?.token
        if (token != null) OcApi.logout(token)   // 内部已经 runCatching，失败不抛
        forget()
    }

    override fun current(): Session? {
        val s = _session.value ?: return null
        if (!s.isAlive()) {
            // 本地过期：不用问服务端，清掉即可
            forget()
            return null
        }
        return s
    }

    /**
     * 拉用户信息 + 余额 + AI 用量。
     *
     * 顺带当「token 是否还有效」的探针：如果服务端已经把会话吊销了，
     * 这里会拿到 401，然后把本地清掉，UI 自动退回未登录。
     * 这就是 M2 验收里「吊销后能回登录页」那条的实现。
     */
    suspend fun me(): Result<MeResponse> {
        val s = current() ?: return Result.failure(
            ApiException(401, "no_session", "还没登录")
        )
        return runCatching { OcApi.me(s.token) }
            .onFailure { e ->
                if (e is ApiException && e.isUnauthorized) forget()
            }
    }

    /** 清掉本地会话。被踢下线、过期、用户主动登出都走这里。 */
    fun forget() {
        store.clear()
        _session.value = null
    }

    /**
     * 把 expiresAt 归一到毫秒。
     *
     * 判据：1e11。秒级时间戳现在约 1.7e9，毫秒级约 1.7e12，
     * 中间空出一大段，用 1e11 当分界不会误判。
     */
    private fun normalizeExpiry(raw: Long): Long {
        if (raw <= 0L) return System.currentTimeMillis() + DEFAULT_TTL_MS
        return if (raw < 100_000_000_000L) raw * 1000L else raw
    }

    private companion object {
        /** 后端不下发 expiresAt 时的兜底：14 天，和账号服务一致 */
        const val DEFAULT_TTL_MS = 14L * 24 * 3600 * 1000
    }
}