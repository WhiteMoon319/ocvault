package com.whitemoon319.ocvault.data.repo
import com.whitemoon319.ocvault.data.db.AppDb
import com.whitemoon319.ocvault.data.model.nowMs
import com.whitemoon319.ocvault.data.model.Kind
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import com.whitemoon319.ocvault.data.db.ItemEntity
import com.whitemoon319.ocvault.data.db.ItemVersionEntity
import com.whitemoon319.ocvault.data.sync.PayloadDelta
import kotlinx.coroutines.flow.map
import androidx.room.withTransaction

class VersionHistory internal constructor(
    private val db: AppDb,
    private val uid: String,
    private val syncStore: SyncStore,
) {
    private val versions = db.versions()
    private val items = db.items()

    /* ------------------------- 版本历史（M3） ------------------------- */

    /** 给 UI 显示的一行历史 */
    data class VersionInfo(
        val seq: Int,
        val serverRev: Int,
        val createdAt: Long,
        /** 这一版动了几处（set + del 的路径数）。锚点是完整 map 的大小 */
        val changed: Int,
        val anchor: Boolean,
    )

    /** 版本列表，新的在前 */
    suspend fun versionHistory(itemId: String): List<VersionInfo> =
        versions.list(uid, itemId).map { v ->
            val changed = if (v.anchor) {
                PayloadDelta.decodeAnchor(v.data).size
            } else {
                val p = PayloadDelta.decodePatch(v.data)
                p.set.size + p.del.size
            }
            VersionInfo(
                seq = v.seq,
                serverRev = v.serverRev,
                createdAt = v.createdAt,
                changed = changed,
                anchor = v.anchor,
            )
        }.reversed()

    /** 某一版还原出来的完整 payload。null = 历史缺失 */
    suspend fun payloadAt(itemId: String, seq: Int): String? =
        replay(versions.list(uid, itemId), seq)?.second

    /**
     * 回滚到某一版。
     *
     * 回滚**本身也是一次编辑**：记一条新历史、把条目标成 dirty。
     * 不做「擦掉中间历史」式的回滚 —— 历史应当只增不减，否则
     * 「我刚才到底滚到哪一版了」就永远说不清。
     */
    suspend fun restoreVersion(itemId: String, seq: Int, expectedPayload: String): Boolean = db.withTransaction {
        val chain = versions.list(uid, itemId)
        val historical = replay(chain, seq)?.second ?: return@withTransaction false
        val prev = items.get(uid, itemId) ?: return@withTransaction false
        // 预览期间可能已经发生同步、自动保存或删除。
        if (!prev.canRestoreFromPreview(expectedPayload)) return@withTransaction false
        val target = if (prev.kind == Kind.Oc.wire) {
            val current = Json.parseToJsonElement(prev.payload).jsonObject
            val past = Json.parseToJsonElement(historical).jsonObject
            val pid = (current["projectId"] as? JsonPrimitive)?.content ?: return@withTransaction false
            val owner = items.get(uid, pid) ?: return@withTransaction false
            if (owner.deleted || owner.kind != Kind.Project.wire || db.conflicts().hasOpen(pid) ||
                db.conflicts().hasOpen(itemId) || current["id"] != JsonPrimitive(itemId) || past["id"] != current["id"])
                return@withTransaction false
            // Replaying content is not a move or a change of current visibility permissions.
            val protected = setOf("projectId", "playVisibility")
            JsonObject((past - protected) + current.filterKeys { it in protected }).toString()
        } else historical
        if (prev.payload == target) return@withTransaction true

        syncStore.rememberBeforeEdit(prev)
        recordVersion(itemId, prev.rev, prev.payload, target)
        items.upsert(
            prev.copy(
                payload = target,
                clientUpdatedAt = nowMs(),
                dirty = true,
                updatedAt = nowMs(),
            )
        )
        return@withTransaction true
    }

    /** 记一版。只在 [write] 检测到内容真的变了时调用 */
    internal suspend fun recordVersion(
        itemId: String,
        serverRev: Int,
        prevPayload: String?,
        newPayload: String,
    ) {
        val last = versions.last(uid, itemId)
        val seq = (last?.seq ?: 0) + 1
        val newMap = PayloadDelta.flat(newPayload)

        /*
         * 锚点只有两种情况：这是第一条历史，或者上一篇根本不存在（首次保存）。
         * 其余一律存增量 —— 一条增量通常几百字节，完整 payload 有 1-3KB，
         * 差一个数量级。
         */
        // Remote replacements may bypass the local patch chain.
        val anchor = last == null || prevPayload == null ||
            replayFields(versions.list(uid, itemId), last.seq)?.first != PayloadDelta.flat(prevPayload)
        val data = if (anchor) {
            PayloadDelta.encodeAnchor(newMap)
        } else {
            PayloadDelta.encodePatch(
                PayloadDelta.diff(PayloadDelta.flat(prevPayload), newMap)
            )
        }

        versions.upsert(
            ItemVersionEntity(
                ownerUid = uid,
                itemId = itemId,
                seq = seq,
                serverRev = serverRev,
                anchor = anchor,
                data = data,
                template = if (anchor) newPayload else "",
                createdAt = nowMs(),
            )
        )
        trimHistory(itemId)
    }

    /**
     * 修剪历史。
     *
     * 坑在锚点：删掉第一版之后剩下的全是「相对上一版」的增量，
     * 但它们的上一版已经没了 —— 整条链断掉，之后所有版本都还原不出来。
     *
     * 所以删之前先把新首条的内容算出来，删完立刻把它重写成锚点。
     * 顺序反了就是永久性数据损坏。
     */
    private suspend fun trimHistory(itemId: String) {
        val all = versions.list(uid, itemId)
        val keep = ItemVersionEntity.MAX_VERSIONS_PER_ITEM
        if (all.size <= keep) return

        val dropCount = all.size - keep
        val dropped = all.take(dropCount)
        val remaining = all.drop(dropCount)
        if (remaining.isEmpty()) return

        val promoted = if (remaining.first().anchor) {
            null
        } else {
            replay(all, remaining.first().seq)?.let { (map, payload) ->
                remaining.first().copy(
                    anchor = true,
                    data = PayloadDelta.encodeAnchor(map),
                    template = payload,
                )
            }
        }

        if (!remaining.first().anchor && promoted == null) return
        versions.dropThrough(uid, itemId, dropped.last().seq)
        promoted?.let { versions.upsert(it) }
    }
}

// 只回放目标所在的锚点区间。中间缺版或内容损坏时拒绝恢复。
internal fun replay(
    chain: List<ItemVersionEntity>,
    targetSeq: Int,
): Pair<Map<String, String>, String>? {
    val (fields, base) = replayFields(chain, targetSeq) ?: return null
    val payload = if (base.seq == targetSeq) base.template else PayloadDelta.rebuild(base.template, fields)
    return if (PayloadDelta.flat(payload) == fields) fields to payload else null
}

private fun replayFields(
    chain: List<ItemVersionEntity>,
    targetSeq: Int,
): Pair<Map<String, String>, ItemVersionEntity>? {
    val end = chain.indexOfLast { it.seq == targetSeq }
    if (end < 0) return null
    val start = (end downTo 0).firstOrNull { chain[it].anchor } ?: return null
    val base = chain[start]
    val json = kotlinx.serialization.json.Json
    fun matches(raw: String, encoded: String) =
        raw == encoded || json.parseToJsonElement(raw) == json.parseToJsonElement(encoded)
    return try {
        if (json.parseToJsonElement(base.template) !is kotlinx.serialization.json.JsonObject) return null
        var map = PayloadDelta.decodeAnchor(base.data)
        if (map != PayloadDelta.flat(base.template) ||
            !matches(base.data, PayloadDelta.encodeAnchor(map))
        ) return null
        for (i in start + 1..end) {
            val row = chain[i]
            if (row.seq != chain[i - 1].seq + 1) return null
            val patch = PayloadDelta.decodePatch(row.data)
            if (!matches(row.data, PayloadDelta.encodePatch(patch))) return null
            map = PayloadDelta.apply(map, patch)
        }
        map to base
    } catch (_: IllegalArgumentException) {
        null
    }
}

internal fun ItemEntity.canRestoreFromPreview(expectedPayload: String): Boolean =
    !deleted && payload == expectedPayload
