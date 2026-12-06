package com.whitemoon319.ocvault

import android.app.Application
import com.whitemoon319.ocvault.data.auth.HttpAuthProvider
import com.whitemoon319.ocvault.data.auth.TokenStore
import com.whitemoon319.ocvault.data.db.AppDb
import com.whitemoon319.ocvault.data.repo.VaultRepo

/**
 * 手写依赖注入：三个单例，不值得为它引 Hilt。
 *
 * 什么时候该换成 Hilt：有第二个 Activity、或者需要按屏幕作用域（如编辑页
 * 持有半成品草稿）的时候。现在没有，就不加。
 */
class OcApp : Application() {

    lateinit var db: AppDb
        private set

    lateinit var repo: VaultRepo
        private set

    /**
     * 声明成具体类型 [HttpAuthProvider] 而不是接口 [com.whitemoon319.ocvault.data.auth.AuthProvider]：
     * 设置页要用 `me()`（拉余额与用量）和 `forget()`（本地清会话），
     * 这两个不该塞进通用接口 —— 本地模拟身份没有「云端余额」可言。
     */
    lateinit var auth: HttpAuthProvider
        private set

    override fun onCreate() {
        super.onCreate()
        db = AppDb.get(this)
        repo = VaultRepo(db)
        // TokenStore 构造时会解密一次本地会话，几毫秒，放 onCreate 可以接受
        auth = HttpAuthProvider(TokenStore(this))
    }
}