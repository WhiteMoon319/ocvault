package com.whitemoon319.ocvault.ui.settings

import android.app.Application
import android.content.Context
import android.content.Intent
import androidx.compose.runtime.*
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.whitemoon319.ocvault.BuildConfig
import com.whitemoon319.ocvault.data.update.*
import kotlinx.coroutines.*

internal enum class UpdateStep { Hidden, Checking, Current, Offer, Download, Verify, Ready, Failed }
internal data class UpdateState(
    val step: UpdateStep = UpdateStep.Hidden, val release: Release? = null, val error: UpdateError? = null,
    val bytes: Long = 0, val fallback: Boolean = false,
)

/** Activity lifetime. No dependency on the account, sync engine, Room, or navigation back stack. */
internal class UpdateModel(app: Application) : AndroidViewModel(app) {
    private val schedule = UpdateSchedule(app.getSharedPreferences("public_updates", Context.MODE_PRIVATE))
    private val client by lazy { UpdateClient(PublicHttp()) }
    private val installer = AndroidInstaller(app)
    var automatic by mutableStateOf(schedule.enabled)
        private set
    var state by mutableStateOf(UpdateState())
        private set
    private var job: Job? = null
    private var started = false

    fun start() {
        if (started) return
        started = true
        viewModelScope.launch(Dispatchers.IO) {
            val cutoff = System.currentTimeMillis() - DAY
            val dir = installer.directory
            for (folder in listOf(dir, java.io.File(dir, "ready"))) {
                folder.listFiles()?.filter { it.isFile && it.lastModified() < cutoff }?.forEach { it.delete() }
            }
        }
        if (automatic) checkNow(false)
    }

    fun toggle() {
        automatic = !automatic
        schedule.enabled = automatic
        if (!automatic && state.step == UpdateStep.Hidden) job?.cancel()
    }

    fun checkNow(manual: Boolean = true) {
        if (state.step !in listOf(UpdateStep.Hidden, UpdateStep.Failed)) return
        job?.cancel()
        state = if (manual) UpdateState(UpdateStep.Checking) else UpdateState()
        job = viewModelScope.launch {
            try {
                if (!manual) {
                    val claimed = withContext(Dispatchers.IO) { schedule.claim(System.currentTimeMillis()) }
                    if (!claimed || !automatic) return@launch
                }
                val release = withContext(Dispatchers.IO) { client.latest() }
                state = when {
                    release.offer(BuildConfig.VERSION_CODE, manual, schedule.skipped) -> UpdateState(UpdateStep.Offer, release)
                    manual -> UpdateState(UpdateStep.Current)
                    else -> UpdateState()
                }
            } catch (e: Exception) {
                ensureActive()
                if (manual) state = UpdateState(UpdateStep.Failed, error = (e as? UpdateFailure)?.reason ?: UpdateError.Network)
            }
        }
    }

    fun dismiss(skip: Boolean = false) {
        val shown = state
        job?.cancel()
        if (shown.step in listOf(UpdateStep.Download, UpdateStep.Verify)) {
            state = UpdateState(UpdateStep.Offer, shown.release)
            return
        }
        shown.release?.let { schedule.dismiss(it.versionCode, skip, System.currentTimeMillis()) }
        state = UpdateState()
    }

    fun download() {
        val release = state.release ?: return
        if (state.step != UpdateStep.Offer || BuildConfig.APPLICATION_ID != OFFICIAL_PACKAGE) return
        state = UpdateState(UpdateStep.Download, release)
        job = viewModelScope.launch {
            val task = coroutineContext.job
            try {
                withContext(Dispatchers.IO) {
                    client.download(release, installer.directory, { file ->
                        viewModelScope.launch { if (task.isActive) state = UpdateState(UpdateStep.Verify, release) }
                        installer.inspect(release, file)
                    }) { bytes, fallback ->
                        viewModelScope.launch {
                            if (task.isActive && state.step == UpdateStep.Download)
                                state = state.copy(bytes = bytes, fallback = fallback)
                        }
                    }
                }
                state = UpdateState(UpdateStep.Ready, release)
            } catch (e: Exception) {
                ensureActive()
                state = UpdateState(UpdateStep.Offer, release, (e as? UpdateFailure)?.reason ?: UpdateError.Network)
            }
        }
    }

    fun permissionReturned() {
        if (state.step == UpdateStep.Ready) state = state.copy(error =
            if (runCatching { installer.allowed() }.getOrDefault(false)) null else UpdateError.Permission)
    }

    fun install(request: (Intent) -> Unit, show: (Intent) -> Unit) {
        val release = state.release ?: return
        if (state.step != UpdateStep.Ready) return
        state = UpdateState(UpdateStep.Verify, release)
        job = viewModelScope.launch {
            try {
                if (!installer.allowed()) {
                    state = UpdateState(UpdateStep.Ready, release, UpdateError.Permission)
                    request(installer.permission())
                    return@launch
                }
                val intent = withContext(Dispatchers.IO) { installer.intent(release) }
                state = UpdateState(UpdateStep.Ready, release)
                show(intent)
            } catch (e: Exception) {
                ensureActive()
                val reason = (e as? UpdateFailure)?.reason ?: UpdateError.Installer
                val retry = reason == UpdateError.Permission || reason == UpdateError.Installer
                state = UpdateState(if (retry) UpdateStep.Ready else UpdateStep.Offer, release, reason)
            }
        }
    }
}
