package com.whitemoon319.ocvault.ui
import com.whitemoon319.ocvault.OcApp
import com.whitemoon319.ocvault.data.db.SyncStateEntity
import com.whitemoon319.ocvault.data.model.Timeline
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first

class SyncController internal constructor(
    app: OcApp,
    private val scope: kotlinx.coroutines.CoroutineScope,
    private val _currentProjectId: StateFlow<String>,
    private val _timeline: MutableStateFlow<Timeline>,
    private val editor: TimelineEditor,
    private val reloadSettings: suspend () -> Unit,
) {
    private val repo = app.repo
    private val syncEngine = app.sync
    private val auth = app.auth

    /* ═══════════════════ M3：同步 ═══════════════════ */

    private val _syncBusy = MutableStateFlow(false)
    val syncBusy: StateFlow<Boolean> = _syncBusy.asStateFlow()

    /**
     * 上一次同步的一句话结果。null = 还没同步过。
     *
     * 不做成弹窗/toast：同步是后台行为，成功不需要打断用户。
     * 失败时这行字会留在设置页，他什么时候看都行。
     */
    private val _syncNote = MutableStateFlow<String?>(null)
    val syncNote: StateFlow<String?> = _syncNote.asStateFlow()
    /**
     * 同步状态：上次成功的时间、上次失败的原因。
     *
     * 这个字段（`SyncStateEntity`）从建表起就在写，但**从来没有被读过** ——
     * 界面上只能看到「已同步 / N 条待同步」，看不到「上次是什么时候」
     * 和「上次为什么失败」。同步悄悄失败了，用户只会觉得数据没上去。
     */
    val syncState: StateFlow<SyncStateEntity?> = repo.observeSyncState()
        .stateIn(scope, SharingStarted.WhileSubscribed(5_000), null)

    private val _pendingTarget = MutableStateFlow<String?>(null)
    val pendingTarget = _pendingTarget.asStateFlow()
    fun dismissTarget() { _pendingTarget.value = null }

    init {
        scope.launch {
            // Wait for the final local write even when leaving the page synced a pending turn.
            kotlinx.coroutines.flow.merge(repo.roleplay.localChanges, repo.groups.localChanges).collectLatest {
                delay(750)
                awaitSyncSlot(syncBusy, ::remainingDelay)
                autoSync()
            }
        }
    }

    private suspend fun runSync(manual: Boolean, confirmed: String? = null) {
        val before = _timeline.value
        try {
            val report = syncEngine.syncNow(confirmed)
            _syncNote.value = report.summary
            if (manual) _pendingTarget.value = report.pendingTarget
            if (report.pushed > 0 || report.pulled > 0) reloadSettings()
            val project = _currentProjectId.value
            val latest = editor.load(project)
            if (project == _currentProjectId.value && before === _timeline.value) {
                _timeline.value = latest
            }
        } finally {
            _syncBusy.value = false
        }
    }

    fun syncNow(confirmed: String? = null) = scope.launch {
        if (com.whitemoon319.ocvault.BuildConfig.TIME_TRIAL) return@launch
        if (_syncBusy.value) return@launch
        _syncBusy.value = true
        _syncNote.value = null
        runSync(true, confirmed)
    }

    /**
     * 自动同步。
     *
     * 触发点：应用启动、离开编辑页。
     *
     * 和 [syncNow] 的区别：
     *
     * 1. **静默** —— 失败不弹任何东西。离线是常态，出门就没网，
     *    每次退出编辑都弹一个「同步失败」等于天天报假警。
     * 2. **节流 5 秒** —— 连着开关几个编辑页不该发几次请求。
     * 3. **未登录直接跳过** —— 没账号的人本来就没有同步这件事。
     *
     * 真正的内容安全由本地库保证：所有编辑都先落本地，同步只是把本地
     * 推上去的附加动作。同步失败不会丢一个字。
     */
    fun autoSync() {
        if (com.whitemoon319.ocvault.BuildConfig.TIME_TRIAL) return
        if (_syncBusy.value) return
        /*
         * 能不能自动同步，取决于当前后端「准备好了没有」，而不是「登没登录」。
         *
         * 原来这里写的是 `auth.current() == null` 就 return —— 换成 WebDAV 之后
         * 那条判断会让整个自动同步永久失效：WebDAV 用户根本不登录，
         * 于是应用启动、离开编辑页都不再触发同步，而他不会看到任何报错。
         */
        val cfg = com.whitemoon319.ocvault.data.sync.SyncBackendStore.config.value
        val ready = when (cfg.type) {
            com.whitemoon319.ocvault.data.sync.SyncBackendType.OcService -> auth.current() != null
            com.whitemoon319.ocvault.data.sync.SyncBackendType.WebDav -> cfg.davReady
        }
        if (!ready) return

        if (remainingDelay() > 0) return
        lastAutoSyncAt = android.os.SystemClock.elapsedRealtime()

        scope.launch {
            _syncBusy.value = true
            runSync(false)
        }
    }

    private var lastAutoSyncAt = -AUTO_SYNC_MIN_GAP_MS
    private fun remainingDelay() =
        lastAutoSyncAt + AUTO_SYNC_MIN_GAP_MS - android.os.SystemClock.elapsedRealtime()

    private companion object {
        /**
         * 自动同步最小间隔。
         *
         * 5 秒足够挡住「连续退出几个编辑页」这种抖动，又不会让用户等太久。
         * 这个值不需要精确 —— 同步本来就只是把本地推上去，晚 5 秒没有代价。
         */
        const val AUTO_SYNC_MIN_GAP_MS = 5_000L
    }

    fun clearSyncNote() {
        _syncNote.value = null
    }
}

internal suspend fun awaitSyncSlot(busy: StateFlow<Boolean>, remaining: () -> Long) {
    while (true) {
        busy.first { !it }
        val wait = remaining()
        if (wait <= 0) return
        delay(wait)
    }
}
