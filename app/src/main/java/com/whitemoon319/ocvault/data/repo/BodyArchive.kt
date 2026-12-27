package com.whitemoon319.ocvault.data.repo

import androidx.room.withTransaction
import com.whitemoon319.ocvault.data.db.AppDb
import com.whitemoon319.ocvault.data.db.BodyVersion
import com.whitemoon319.ocvault.data.model.Article
import com.whitemoon319.ocvault.data.model.Kind
import com.whitemoon319.ocvault.data.model.newId
import com.whitemoon319.ocvault.data.model.nowMs
import java.time.Instant
import java.time.ZoneId

internal fun Article.bodyEntry(uid: String, slot: String, label: String = "", time: Long = updatedAt) =
    BodyVersion(uid, id, projectId, slot, time, label, body)

internal fun Article.daily(uid: String, zone: ZoneId) =
    bodyEntry(uid, "day:${Instant.ofEpochMilli(updatedAt).atZone(zone).toLocalDate()}")

internal fun Article.restoredCopy(body: String, suffix: String) = Article(
    projectId = projectId, title = title + suffix, body = body, category = category,
)

// A single empty, private state row per article survives restarts and follows the same
// owner/project boundaries and physical purge as the archive. Never store deleted text.
internal const val NO_LEGACY_BACKFILL = "state:no-legacy-backfill"

/** All writes share the article transaction. An old preview can never replace a newer body. */
internal class BodyArchive(private val db: AppDb, private val repo: VaultRepo) {
    private val dao get() = db.bodyVersions()
    private val uid get() = repo.uid

    suspend fun record(before: Article?, saved: Article) {
        if (before == null && saved.body.isEmpty()) return
        val zone = ZoneId.systemDefault()
        val today = saved.daily(uid, zone)
        // A title or order change also replaces clientUpdatedAt. Capture the pre-upgrade
        // body before losing its original day, without counting a metadata edit as writing.
        if (before != null && before.updatedAt > 0 && before.body.isNotEmpty() && before.projectId == saved.projectId) {
            val old = before.daily(uid, zone)
            if (old.slot != today.slot && dao.list(uid, saved.id, saved.projectId).none {
                    it.slot.startsWith("day:") || it.slot == NO_LEGACY_BACKFILL
                })
                dao.put(old)
        }
        if (saved.body == before?.body) return
        dao.put(today)
        dao.trimDays(uid, saved.id, saved.projectId, 30)
    }

    private suspend fun current(a: Article): Boolean {
        val p = db.items().get(uid, a.projectId) ?: return false
        return !p.deleted && p.kind == Kind.Project.wire && !db.conflicts().hasOpen(p.id) &&
            !db.conflicts().hasOpen(a.id) && repo.getArticle(a.id) == a
    }

    suspend fun list(a: Article) = db.withTransaction {
        if (current(a)) dao.list(uid, a.id, a.projectId).filterNot { it.slot == NO_LEGACY_BACKFILL } else null
    }

    suspend fun read(a: Article, slot: String) = db.withTransaction {
        if (slot != NO_LEGACY_BACKFILL && current(a)) dao.read(uid, a.id, a.projectId, slot) else null
    }

    suspend fun mark(a: Article, label: String): Boolean = db.withTransaction {
        if (label.isBlank() || !current(a)) return@withTransaction false
        dao.put(a.bodyEntry(uid, "mark:${newId()}", label.trim(), nowMs()))
        true
    }

    suspend fun remove(a: Article, version: BodyVersion): Boolean = db.withTransaction {
        if (read(a, version.slot) != version) return@withTransaction false
        if (version.slot.startsWith("day:")) {
            dao.put(BodyVersion(uid, a.id, a.projectId, NO_LEGACY_BACKFILL, 0L, "", ""))
        }
        dao.remove(uid, a.id, a.projectId, version.slot)
        true
    }

    /** A copy starts outside the book. In-place restore changes only the body and saves a safety copy. */
    suspend fun restore(a: Article, version: BodyVersion, copySuffix: String?): Article? = db.withTransaction {
        if (read(a, version.slot) != version) return@withTransaction null
        if (copySuffix != null) {
            val copy = a.restoredCopy(version.body, copySuffix)
            if (!repo.appendArticleCopy(copy)) return@withTransaction null
            return@withTransaction repo.getArticle(copy.id)
        }
        if (version.body == a.body) return@withTransaction a
        dao.put(a.bodyEntry(uid, "before:${newId()}", time = nowMs()))
        repo.saveArticle(a.copy(body = version.body), countWords = false)
        repo.getArticle(a.id)
    }
}
