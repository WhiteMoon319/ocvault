package com.whitemoon319.ocvault

import android.app.Application
import com.whitemoon319.ocvault.data.CrashReporter
import com.whitemoon319.ocvault.data.auth.HttpAuthProvider
import com.whitemoon319.ocvault.data.auth.TokenStore
import com.whitemoon319.ocvault.data.db.AppDb
import com.whitemoon319.ocvault.data.repo.VaultRepo
import com.whitemoon319.ocvault.notify.Reminder
import com.whitemoon319.ocvault.data.sync.SyncEngine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.distinctUntilChanged

/**
 * 手写依赖注入：三个单例，不值得为它引 Hilt。
 *
 * 什么时候该换成 Hilt：有第二个 Activity、或者需要按屏幕作用域（如编辑页
 * 持有半成品草稿）的时候。现在没有，就不加。
 */
class OcApp : Application() {

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        com.whitemoon319.ocvault.data.AvatarStore.clearCache()
    }

    lateinit var db: AppDb
        private set

    lateinit var repo: VaultRepo
        private set

    /**
     * 声明成具体类型 [HttpAuthProvider] 而不是接口 [com.whitemoon319.ocvault.data.auth.AuthProvider]：
     * 设置页要用 `me()`（拉余额与用量）和 `logoutConfirmed()`（确认云端撤销），
     * 这两个不该塞进通用接口 —— 本地模拟身份没有「云端余额」可言。
     */
    lateinit var auth: HttpAuthProvider
        private set

    /** 同步引擎。无状态（进度存在 Room 里），所以单例够用 */
    lateinit var sync: SyncEngine
        private set

    override fun onCreate() {
        super.onCreate()
        /*
         * 崩溃收集要抢在所有可能崩的初始化之前 —— 晚于它的崩溃抓不到。
         * 所以放在第一行，连 db 都还没建。
         */
        CrashReporter.install(this)
        db = AppDb.get(this)
        repo = VaultRepo(db)
        // TokenStore 构造时会解密一次本地会话，几毫秒，放 onCreate 可以接受
        auth = HttpAuthProvider(TokenStore(this), report = { problem ->
            android.util.Log.w("OcSession", "${problem.step} (${problem.errorType})")
        })
        com.whitemoon319.ocvault.data.net.OcApi.auth = auth
        sync = SyncEngine(this, repo, auth)

        /*
         * 通知渠道在进程一启动就建好，而不是等到第一次要发通知时。
         *
         * 原因：Android 8+ 要求发通知前渠道必须存在，而广播接收器被唤醒时
         * 进程是冷的，那时候再建渠道要多花一次 binder 往返。提前建、幂等建
         * （ensureChannel 里会先查再建）成本几乎为零。
         */
        Reminder.ensureChannel(this)
        // The vault owns the cross-device preference. Keep the receiver's local cache in sync
        // on first launch, after a pull, and after an explicit conflict decision.
        CoroutineScope(Dispatchers.IO).launch {
            db.items().observeItem(repo.uid, VaultRepo.SETTINGS_ID).distinctUntilChanged().map {
                val value = repo.loadSettings()
                Triple(value.dailyReminder, value.reminderHour, value.reminderMinute)
            }.distinctUntilChanged().collect { (enabled, hour, minute) ->
                Reminder.applySettings(this@OcApp, enabled, hour, minute)
            }
        }
        /*
         * 补交上次崩掉的堆栈。
         *
         * 用 application 作用域而不是页面的 lifecycleScope：这里没有 Activity，
         * 而且补交该活到进程结束，不该跟着某个页面一起被取消。
         * 失败不影响任何东西 —— flush 内部自己兜住了，最坏情况是文件留着下次再试。
         */
        CoroutineScope(Dispatchers.IO).launch {
            try {
                runCatching { auth.renewIfNeeded() }.onFailure { if (it is kotlinx.coroutines.CancellationException) throw it }
                CrashReporter.flush(this@OcApp, auth)
            } catch (cancel: kotlinx.coroutines.CancellationException) {
                throw cancel
            } catch (e: Exception) {
                android.util.Log.w("CrashReporter", "上次的崩溃报告将在下次启动时重试", e)
            }
        }
    }
}