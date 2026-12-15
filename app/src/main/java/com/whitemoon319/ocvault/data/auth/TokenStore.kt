package com.whitemoon319.ocvault.data.auth

import androidx.core.content.edit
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
class TokenStore(context: Context) {

    private val sp: SharedPreferences by lazy {
        val key = MasterKey.Builder(context)
            .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
            .build()
        EncryptedSharedPreferences.create(
            context,
            FILE,
            key,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
        )
    }

    fun save(session: Session) {
        sp.edit {
            putString(K_TOKEN, session.token)
            putString(K_UID, session.userId)
            putString(K_NAME, session.username)
            putString(K_DISPLAY, session.displayName)
            putLong(K_EXP, session.expiresAt)
        }
    }

    /**
     * 读回会话。
     *
     * 任何一步不对劲（字段缺失、解密失败、Keystore 被清）都当没有会话 ——
     * 这里抛异常没有任何好处，只会让 App 启动就崩。
     */
    fun load(): Session? = runCatching {
        val token = sp.getString(K_TOKEN, null) ?: return null
        if (token.isBlank()) return null
        Session(
            token = token,
            userId = sp.getString(K_UID, "").orEmpty(),
            username = sp.getString(K_NAME, "").orEmpty(),
            displayName = sp.getString(K_DISPLAY, "").orEmpty(),
            expiresAt = sp.getLong(K_EXP, 0L),
            mock = false,
        )
    }.getOrNull()

    fun clear() {
        runCatching { sp.edit { clear() } }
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