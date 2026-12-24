package com.whitemoon319.ocvault.data.auth

import com.whitemoon319.ocvault.data.net.ApiException
import com.whitemoon319.ocvault.data.net.MeResponse
import com.whitemoon319.ocvault.data.net.OcApi
import com.whitemoon319.ocvault.data.net.Renewal
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

// Keep refresh credentials out of the observable UI session. Persist a nonce before
// sending it so a process restart after a lost reply repeats the exact exchange.
internal class StoredLogin(
    val session: Session,
    val refresh: String = "",
    val nonce: String = "",
) {
    val credential get() = refresh.ifEmpty { session.token }
}

internal interface LoginStore {
    fun load(): StoredLogin?
    fun save(login: StoredLogin)
    fun clear()
}

class HttpAuthProvider internal constructor(
    private val store: LoginStore,
    private val exchange: suspend (String, String) -> Renewal = OcApi::refresh,
    private val revoke: suspend (String, String) -> Unit = OcApi::logout,
) : AuthProvider {
    private val lock = Mutex()
    private var saved = store.load()
    private val state = MutableStateFlow(saved?.session)
    private var retryAfterNanos = 0L
    private val previous = mutableSetOf<String>()
    override val session: StateFlow<Session?> = state.asStateFlow()
    override fun current() = state.value

    private fun publish(login: StoredLogin?) {
        if (login == null) store.clear() else store.save(login)
        saved = login
        state.value = login?.session
    }

    override suspend fun login(username: String, password: String): Result<Session> = runCatching {
        require(username.isNotBlank() && password.isNotBlank()) { "用户名和密码不能为空" }
        val r = OcApi.login(username, password)
        check(r.token.isNotBlank() && r.user.id.isNotBlank() && r.expiresAt > 0)
        val name = r.user.username.ifBlank { username.trim() }
        val s = Session(r.token, r.user.id, name, r.user.displayName.ifBlank { name }, millis(r.expiresAt))
        withContext(Dispatchers.IO) {
            lock.withLock {
                publish(StoredLogin(s))
                previous.clear()
                retryAfterNanos = 0L
            }
        }
        access(s.token)
    }

    /** Only resolve tokens belonging to this login. Never send an old task under a new account. */
    internal suspend fun access(token: String, rejected: Boolean = false): Session = withContext(Dispatchers.IO) {
        lock.withLock {
            var login = saved ?: changed()
            val s = login.session
            if (token != s.token && token !in previous) changed()
            val forced = rejected && token == s.token
            if (!forced && login.refresh.isNotBlank() && login.nonce.isEmpty() &&
                s.expiresAt - System.currentTimeMillis() > 3L * 86400000) return@withLock s
            if (!forced && s.isAlive() && retryAfterNanos != 0L && System.nanoTime() - retryAfterNanos < 0) {
                return@withLock s
            }
            if (login.nonce.isEmpty()) {
                val nonce = (UUID.randomUUID().toString() + UUID.randomUUID()).replace("-", "")
                login = StoredLogin(s, login.refresh, nonce)
                publish(login)
            }
            try {
                val r = exchange(login.credential, login.nonce)
                check(r.userId == s.userId && r.token.isNotBlank() && r.refreshToken.startsWith("ocr_") &&
                    r.expiresAt > 0 && r.refreshExpiresAt >= r.expiresAt) { "账号续期响应异常" }
                val next = s.copy(token = r.token, expiresAt = millis(r.expiresAt))
                publish(StoredLogin(next, r.refreshToken))
                retryAfterNanos = 0L
                previous.add(s.token)
                next
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                if (e is ApiException && e.status == 401 && e.code == "invalid_session") {
                    publish(null)
                    previous.clear()
                    throw e
                }
                // A transient failure must not erase the login or send an expired credential.
                if (forced || !s.isAlive()) throw e
                retryAfterNanos = System.nanoTime() + 30_000_000_000L
                s
            }
        }
    }

    internal suspend fun renewIfNeeded() { current()?.let { access(it.token) } }

    internal suspend fun logoutConfirmed(): Boolean = withContext(Dispatchers.IO) {
        lock.withLock {
            val login = saved ?: return@withLock true
            publish(null)
            previous.clear()
            try {
                revoke(login.credential, login.nonce)
                true
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) { false }
        }
    }
    override suspend fun logout() { logoutConfirmed() }

    suspend fun me(): Result<MeResponse> = runCatching {
        val s = current() ?: throw ApiException(401, "no_session", "还没登录")
        OcApi.me(s.token).also { if (current()?.userId != s.userId) changed() }
    }

    private fun changed(): Nothing = throw ApiException(409, "session_changed", "登录账号已切换")
    private fun millis(raw: Long) = if (raw < 100_000_000_000L) raw * 1000L else raw
}
