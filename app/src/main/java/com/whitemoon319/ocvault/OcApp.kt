package com.whitemoon319.ocvault

import android.app.Application
import com.whitemoon319.ocvault.data.auth.AuthProvider
import com.whitemoon319.ocvault.data.auth.MockAuthProvider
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

    lateinit var auth: AuthProvider
        private set

    override fun onCreate() {
        super.onCreate()
        db = AppDb.get(this)
        repo = VaultRepo(db)
        auth = MockAuthProvider()
    }
}