package com.whitemoon319.ocvault.data.auth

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
}

interface AuthProvider {
    suspend fun login(username: String, password: String): Result<Session>
    suspend fun logout()
    fun current(): Session?
}

/**
 * M1 用的假身份。
 *
 * 存在的意义不是「先占位」，而是让上层接口从第一天起就按「可能没登录、
 * 可能登录过期」来写。等 M2 换成真的，调用方一行都不用改。
 */
class MockAuthProvider : AuthProvider {

    private var session: Session? = Session(
        token = "mock-local-token",
        userId = "local",
        username = "local",
        displayName = "本地档案库",
        // 永不过期：本地模式下没有「重新登录」这个动作可做
        expiresAt = Long.MAX_VALUE,
        mock = true,
    )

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
        session = s
        return Result.success(s)
    }

    override suspend fun logout() {
        session = null
    }

    override fun current(): Session? = session
}