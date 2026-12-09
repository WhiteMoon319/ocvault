package com.whitemoon319.ocvault.data.sync

import android.content.Context
import com.whitemoon319.ocvault.data.auth.HttpAuthProvider
import com.whitemoon319.ocvault.data.db.ItemEntity
import com.whitemoon319.ocvault.data.model.nowMs
import com.whitemoon319.ocvault.data.net.ApiException
import com.whitemoon319.ocvault.data.net.OcApi
import com.whitemoon319.ocvault.data.net.SyncOp
import com.whitemoon319.ocvault.data.net.SyncPushRequest
import com.whitemoon319.ocvault.data.net.friendlyMessage
import com.whitemoon319.ocvault.data.repo.VaultRepo
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import java.util.UUID

/**
 * 一次同步的结果，给 UI 显示用。
 *
 * 刻意不做成异常：离线是常态，不是错误。「同步失败」这四个字对用户没有
 * 任何行动价值，他要知道的是「几条没推上去」和「是不是要重新登录」。
 */
data class SyncReport(
    val pushed: Int = 0,
    val pulled: Int = 0,
    val conflicts: Int = 0,
    val error: String? = null,
) {
    val ok: Boolean get() = error == null

    /** 一句话摘要，给设置页那行 InfoRow 用 */
    val summary: String
        get() = if (!ok) {
            error.orEmpty()
        } else {
            buildList {
                if (pushed > 0) add("推 $pushed")
                if (pulled > 0) add("拉 $pulled")
                if (conflicts > 0) add("冲突 $conflicts")
            }.joinToString(" · ").ifEmpty { "已是最新" }
        }
}

/**
 * 同步引擎。
 *
 * ── 顺序：先推后拉 ───────────────────────────────────────────
 *
 * 反过来（先拉后推）会让本地未推的改动静默消失：pull 拿回服务端版本，
 * 覆盖掉本地还没上去的那份，而用户以为自己的改动已经存了。
 *
 * 先推的好处是：服务端在推送阶段就把冲突判出来，冲突条目从此不再参与
 * 拉取覆盖（dirty 已被置 false，但 payload 留在 ConflictEntity 里）。
 *
 * ── 为什么不用「时间戳谁新留谁」──────────────────────────────
 *
 * 手机时钟不可信：时区、手动改时间、NTP 漂移。用时间戳判新旧，迟早出现
 * 「改得晚但时间早」的版本被覆盖，而且丢得无声无息。服务端的 rev 是它
 * 自己递增的，客户端伪造不了，是唯一可信的判据。
 */
class SyncEngine(
    private val ctx: Context,
    private val repo: VaultRepo,
    private val auth: HttpAuthProvider,
) {

    private val json = Json {
        ignoreUnknownKeys = true
        explicitNulls = false
    }

    /**
     * 设备 ID。
     *
     * 只用于服务端日志/审计，不参与冲突判据 —— 判据只有 rev。
     * 存 SharedPreferences 而不是 Room：这是设备属性，不是用户数据，
     * 不该跟着账号走、也不该被同步。
     */
    private val deviceId: String by lazy {
        val p = ctx.getSharedPreferences("oc_device", Context.MODE_PRIVATE)
        p.getString("device_id", null) ?: UUID.randomUUID().toString().also {
            p.edit().putString("device_id", it).apply()
        }
    }

    suspend fun syncNow(): SyncReport {
        val session = auth.current()
            ?: return SyncReport(error = "未登录云端账号")

        var pushed = 0
        var pulled = 0
        var conflictCount = 0

        try {
            /*
             * 先清掉「内容其实一样」的历史冲突。
             *
             * 那是修复之前的产物：服务端只看 rev、客户端不复查内容，
             * 于是一次「响应丢在回程」的重试就留下一条假冲突。放着不管的话，
             * 用户升级后还得手动逐条点「保留哪份」—— 等于没修好。
             */
            repo.purgeIdenticalConflicts()

            /*
             * 顺手清一次过期墓碑：30 天前删的、而且已经推送成功的那些。
             *
             * 服务端每小时也在做同一件事（OCService 的 purgeTombstones）。
             * 两边都清，回收站才不会永远堆着十年前删掉的人。
             *
             * 失败不影响同步本身 —— 这次清不动，下次再来。
             */
            runCatching { repo.purgeOldTombstones() }

            /* ─────────── ① 推：本地 dirty → 服务端 ─────────── */
            val dirty = repo.dirtyItems()
            batches(dirty).forEach { batch ->
                val ops = batch.mapNotNull { toOp(it) }
                if (ops.isEmpty()) return@forEach

                val resp = OcApi.syncPush(session.token, SyncPushRequest(deviceId, ops))
                resp.results.forEach { r ->
                    when (r.status) {
                        "ok" -> {
                            repo.markPushed(r.id, r.rev, r.serverSeq)
                            pushed++
                        }

                        "conflict" -> {
                            val srv = r.server
                            val local = repo.rawItem(r.id)
                            if (srv != null && local != null) {
                                /*
                                 * 先看内容：一样就只是「服务端已经收下了、响应丢了」，
                                 * 对齐 rev 收工，不要拿去打扰用户。
                                 */
                                if (repo.adoptIfSameContent(local, srv)) {
                                    pushed++
                                } else {
                                    repo.recordConflict(local, srv)
                                    conflictCount++
                                }
                            }
                        }

                        /*
                         * 未知状态不动本地。
                         * 服务端将来加了新状态（比如 rejected），这条会保持
                         * dirty，下次同步继续尝试 —— 总比按「成功」处理、
                         * 把没推上去的记录标成已同步要好。
                         */
                        else -> Unit
                    }
                }
            }
            if (dirty.isNotEmpty()) repo.savePushed(nowMs())

            /* ─────────── ② 拉：服务端变更 → 本地 ─────────── */
            var since = repo.syncCursor()
            var rounds = 0
            while (rounds++ < MAX_PULL_ROUNDS) {
                val resp = OcApi.syncPull(session.token, since, PULL_PAGE)
                resp.changes.forEach { rec ->
                    if (repo.applyRemote(rec)) pulled++
                }
                since = resp.serverSeq
                repo.savePulled(since, nowMs())
                // hasMore 为 false 或者本轮空转，就停。后者防服务端游标异常导致的死循环
                if (!resp.hasMore || resp.changes.isEmpty()) break
            }

            return SyncReport(pushed = pushed, pulled = pulled, conflicts = conflictCount)
        /*
         * 取消不算同步失败。
         *
         * CancellationException 是 Exception 的子类，会被下面那个 catch 接住，
         * 于是「用户退出了页面 / ViewModel 被清掉」会被记成一条同步错误，
         * 下次打开还显示「上次同步失败」。取消就是取消，不该写库、不该上报。
         */
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            /* 存人话，不存 e.message —— 这一列会被设置页原样显示 */
            val msg = friendlyMessage(e)
            repo.saveSyncError(msg)
            /*
             * 401 才清会话。服务不可达不是未登录 —— 把它当 401 处理会把用户
             * 在飞行模式下踢下线，然后他回来看不到自己的档案。
             */
            if (e is ApiException && e.isUnauthorized) auth.forget()
            return SyncReport(pushed = pushed, pulled = pulled, conflicts = conflictCount, error = msg)
        }
    }

    /**
     * 按「条数」和「字节」双上限切批。
     *
     * ── 为什么不能只按条数 ──────────────────────────────────────
     *
     * 原来只有 `chunked(MAX_OPS_PER_PUSH)` = 每次 200 条，完全不看大小。
     * 而一条角色的 payload 是可能接近 1MB 的（图集 6 张 base64，单张
     * 约 160KB —— 见 GalleryStore）。200 条满载就是上百 MB，服务端
     * `MAX_PUSH_BODY` 8MB 直接返回 413。
     *
     * 更难受的是**整批失败**：一条大记录会拖着同批 199 条小记录一起推不上去，
     * 而且每次重试都一模一样，永远过不去。
     *
     * 单条超过预算时仍然让它单独成批：宁可那一条自己去撞 413（错误能落到
     * 具体是哪条），也不要它把别人的记录一起拖住。
     */
    private fun batches(items: List<ItemEntity>): List<List<ItemEntity>> {
        val out = ArrayList<List<ItemEntity>>()
        var cur = ArrayList<ItemEntity>()
        var bytes = 0L
        for (e in items) {
            val size = e.payload.length.toLong()
            val full = cur.size >= MAX_OPS_PER_PUSH || bytes + size > MAX_PUSH_BYTES
            if (cur.isNotEmpty() && full) {
                out += cur
                cur = ArrayList()
                bytes = 0L
            }
            cur += e
            bytes += size
        }
        if (cur.isNotEmpty()) out += cur
        return out
    }

    /**
     * 本地行 → 推送操作。
     *
     * payload 解析失败就返回 null 跳过：推一个空对象上去会覆盖服务端那份
     * 好的数据，比不推伤害大得多。这条会保持 dirty，等下次同步再试。
     */
    private fun toOp(e: ItemEntity): SyncOp? {
        val payload = runCatching {
            json.parseToJsonElement(e.payload) as? JsonObject
        }.getOrNull() ?: return null

        return SyncOp(
            id = e.id,
            kind = e.kind,
            baseRev = e.rev,
            deleted = e.deleted,
            payload = payload,
            clientUpdatedAt = e.clientUpdatedAt,
        )
    }

    private companion object {
        /** 服务端单次上限（超了 413 too_many_ops） */
        const val MAX_OPS_PER_PUSH = 200
        /**
         * 单批 payload 的字节预算。
         *
         * 服务端 `MAX_PUSH_BODY` 是 8MB，这里取一半：JSON 结构、base64 转义、
         * 以及 SyncOp 外层的包装都会再多占一些，留出余量比卡着上限安全。
         */
        const val MAX_PUSH_BYTES = 4L * 1024 * 1024
        const val PULL_PAGE = 200

        /**
         * 拉取最多翻多少轮。
         *
         * 正常情况 1-2 轮就结束（几百条数据）。50 轮是 1 万条，够任何真实
         * 用量；到这里还没完，说明服务端的 hasMore 有问题，继续转只会
         * 把用户流量烧光。
         */
        const val MAX_PULL_ROUNDS = 50
    }
}