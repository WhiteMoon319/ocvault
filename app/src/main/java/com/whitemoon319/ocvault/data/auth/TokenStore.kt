package com.whitemoon319.ocvault.data.auth

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey

/**
 * 登录态的本地存储。
 *
 * 为什么不用普通 SharedPreferences：token 就是一把能读能写云端全部档案的
 * 钥匙，明文躺在 /data/data/.../shared_prefs 里，root 机器或有 adb backup
 * 权限的人直接读走。EncryptedSharedPreferences 把密钥放进 Android
 * Keystore（硬件支持的话在 TEE 里），文件本身是密文。
 *
 * 存的是整份会话而不只是 token —— 冷启动时要立刻知道「上次是谁」，
 * 不能先渲染成「未登录」再闪一下变成已登录。
 */
internal class TokenStore(private val context: Context) : LoginStore {

    private var cached: SharedPreferences? = null
    private val sp: SharedPreferences get() = cached ?: open().also { cached = it }

    private fun open(): SharedPreferences {
        val key = MasterKey.Builder(context)
            .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
            .build()
        return EncryptedSharedPreferences.create(
            context,
            FILE,
            key,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
        )
    }

    override fun save(login: StoredLogin) {
        val session = login.session
        check(sp.edit().apply {
            putString("refresh", login.refresh)
            putString("nonce", login.nonce)
            putString(K_TOKEN, session.token)
            putString(K_UID, session.userId)
            putString(K_NAME, session.username)
            putString(K_DISPLAY, session.displayName)
            putLong(K_EXP, session.expiresAt)
        }.commit())
    }

    // Only a missing login means signed out. CredentialStorage handles decryption errors.
    override fun load(): StoredLogin? {
        cached = null
        val token = sp.getString(K_TOKEN, null) ?: return null
        if (token.isBlank()) return null
        return StoredLogin(Session(
            token = token,
            userId = sp.getString(K_UID, "").orEmpty(),
            username = sp.getString(K_NAME, "").orEmpty(),
            displayName = sp.getString(K_DISPLAY, "").orEmpty(),
            expiresAt = sp.getLong(K_EXP, 0L),
            mock = false,
        ), sp.getString("refresh", "").orEmpty(), sp.getString("nonce", "").orEmpty())
    }

    // The shared master key also protects AI and WebDAV preferences. Never remove that key.
    override fun rebuild() {
        cached = null
        check(context.deleteSharedPreferences(FILE))
    }

    override fun clear() {
        // A failed clear can still have updated the in-process preferences. Write an encrypted
        // signed-out marker to ensure that a retry commits a new value even on an empty cache.
        check(sp.edit().clear().putString(K_TOKEN, "").commit())
    }

    private companion object {
        const val FILE = "oc_secure_session"
        const val K_TOKEN = "token"
        const val K_UID = "uid"
        const val K_NAME = "username"
        const val K_DISPLAY = "display"
        const val K_EXP = "expires_at"
    }
}