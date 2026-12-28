package com.whitemoon319.ocvault.data.sync

import androidx.core.content.edit
import android.content.Context
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import com.whitemoon319.ocvault.data.net.OcApi
import com.whitemoon319.ocvault.data.net.SyncOp
import com.whitemoon319.ocvault.data.net.SyncPullResponse
import com.whitemoon319.ocvault.data.net.SyncPushRequest
import com.whitemoon319.ocvault.data.net.SyncStatResponse
import com.whitemoon319.ocvault.data.net.ApiException
import com.whitemoon319.ocvault.data.net.SyncPushResponse
import com.whitemoon319.ocvault.data.auth.Session
import com.whitemoon319.ocvault.data.webdav.WebDavClient
import com.whitemoon319.ocvault.data.webdav.WebDavTransport
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** 同步后端类型 */
enum class SyncBackendType {
    /** 自建服务 creat.whitemoon319.top：要登录，服务端管 rev 与序号 */
    OcService,

    /** 用户自己的 WebDAV：不要登录，靠 ETag */
    WebDav,
}

/** 一份完整的后端配置 */
data class SyncBackendConfig(
    val type: SyncBackendType = SyncBackendType.OcService,
    val davUrl: String = "",
    val davUser: String = "",
    val davPassword: String = "",
) {
    /** WebDAV 至少要填地址才算配置好 */
    val davReady: Boolean get() = davUrl.isNotBlank()
}

/**
 * 同步后端的配置与切换。
 *
 * ── 为什么放在同一个 SharedPreferences 里 ─────────────────────
 *
 * 后端类型和 WebDAV 的三个参数是**一起**才构成「用哪个后端」这件事。
 * 拆成两个文件的话，切换瞬间可能出现「类型已经变成 WebDAV、地址还是空的」
 * 这种状态，同步就会拿着空 URL 去请求。
 *
 * ── 密码 ────────────────────────────────────────────────────
 *
 * 和登录 token 一样用 EncryptedSharedPreferences：WebDAV 密码在很多服务
 * （坚果云、群晖）上就是账号密码，明文躺在 shared_prefs 里等于把整个网盘
 * 交出去。
 */
object SyncBackendStore {
    private const val FILE = "oc_sync_backend"
    private const val K_TYPE = "type"
    private const val K_URL = "dav_url"
    private const val K_USER = "dav_user"
    private const val K_PASS = "dav_pass"

    private val _config = MutableStateFlow(SyncBackendConfig())

    /** 当前配置。UI 直接 collect，改完即时生效（下一次同步就用新后端） */
    val config: StateFlow<SyncBackendConfig> = _config.asStateFlow()

    private fun prefs(ctx: Context) = EncryptedSharedPreferences.create(
        ctx,
        FILE,
        MasterKey.Builder(ctx).setKeyScheme(MasterKey.KeyScheme.AES256_GCM).build(),
        EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
        EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
    )

    /** 启动时读一次 */
    fun attach(ctx: Context) {
        runCatching {
            val p = prefs(ctx)
            _config.value = SyncBackendConfig(
                type = SyncBackendType.entries
                    .firstOrNull { it.name == p.getString(K_TYPE, null) }
                    ?: SyncBackendType.OcService,
                davUrl = p.getString(K_URL, "").orEmpty(),
                davUser = p.getString(K_USER, "").orEmpty(),
                davPassword = p.getString(K_PASS, "").orEmpty(),
            )
        }
    }

    fun save(ctx: Context, cfg: SyncBackendConfig) {
        _config.value = cfg
        runCatching {
            prefs(ctx).edit {
                putString(K_TYPE, cfg.type.name)
                putString(K_URL, cfg.davUrl)
                putString(K_USER, cfg.davUser)
                putString(K_PASS, cfg.davPassword)
            }
        }
    }

    /**
     * 按当前配置造一个 transport。
     *
     * 每次同步都重建：配置随时可能被改，缓存实例会让「改了地址但还是连旧地址」
     * 这种问题延迟一轮才暴露，很难查。
     */
    fun transport(ctx: Context, cfg: SyncBackendConfig, session: Session?, target: String): SyncTransport {
        return when (cfg.type) {
            SyncBackendType.OcService -> HttpSyncTransport(requireNotNull(session).token)
            SyncBackendType.WebDav -> WebDavTransport(
                ctx = ctx,
                target = target,
                client = WebDavClient(cfg.davUrl, cfg.davUser, cfg.davPassword),
            )
        }
    }
}

/** 每轮同步独立协商，缺少能力声明的旧服务沿用 v1。 */
class HttpSyncTransport(private val token: String) : SyncTransport {

    private var protocol = 1
    private var timeTrackFormat = 0
    private var timeBlockFormat = 0

    override suspend fun capabilities(): SyncStatResponse {
        val stat = try {
            OcApi.syncStat(token)
        } catch (e: ApiException) {
            if (e.status != 404 && e.status != 405) throw e
            SyncStatResponse()
        }
        protocol = stat.pushProtocol()
        timeTrackFormat = if (com.whitemoon319.ocvault.BuildConfig.MULTI_TIMELINE &&
            stat.canPush(com.whitemoon319.ocvault.data.model.Kind.TimeTrack.wire)) 1 else 0
        timeBlockFormat = if (timeTrackFormat == 1 && stat.canPush(com.whitemoon319.ocvault.data.model.Kind.TimeBlock.wire)) 1 else 0
        return stat
    }

    override suspend fun push(deviceId: String, ops: List<SyncOp>): SyncPushResponse {
        return OcApi.syncPush(token, SyncPushRequest(deviceId, ops, protocol, timeTrackFormat, timeBlockFormat))
    }

    override suspend fun pull(since: Long, limit: Int): SyncPullResponse {
        return OcApi.syncPull(token, since, limit)
    }
}