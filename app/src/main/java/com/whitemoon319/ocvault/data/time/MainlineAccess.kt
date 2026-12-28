package com.whitemoon319.ocvault.data.time

import androidx.room.withTransaction
import com.whitemoon319.ocvault.data.db.AppDb
import kotlinx.coroutines.CancellationException

/** Original 2.x records have no history or controller key. Re-read the local cursor and the
 * authoritative book inside the same transaction that will consume the original records. */
internal enum class MainAccess { Original, Tracked, ReadOnly }

internal fun ProjectLines.usesOriginalCast(people: Collection<String>): Boolean {
    if (active != main || main.clips.isNotEmpty() || people.any { it.isBlank() }) return false
    if (people.isEmpty() || studio.acts.isEmpty()) return true
    val frame = studio.replay(this)
    return people.all { id ->
        val body = BodyRef(main.history, id)
        frame.location(body) == main.history && frame[body].controller == body.nativeMind
    }
}

internal suspend fun AppDb.mainAccess(uid: String, pid: String, people: Collection<String> = emptyList()): MainAccess =
    withTransaction {
        val key = TimeTrack.key(pid)
        if (conflicts().hasOpen(key)) return@withTransaction MainAccess.ReadOnly
        if (!items().hasRows("$uid/project-lines/$pid") && items().get(uid, key) == null)
            return@withTransaction MainAccess.Original
        try {
            val store = ProjectLineStore(this, uid)
            if (store.storage(pid) in setOf(LineStorage.Conflict, LineStorage.Separate)) return@withTransaction MainAccess.ReadOnly
            val book = store.load(pid)
            if (!book.usesOriginalCast(people)) return@withTransaction MainAccess.ReadOnly
            if (people.isNotEmpty() && book.studio.acts.isNotEmpty()) {
                val main = readMainline(uid, pid) as? MainlineRead.Ready ?: return@withTransaction MainAccess.ReadOnly
                if (book.studio.acts.any { it.at != null && !book.suspended(it.at) && !it.at.current(book, main.axis) })
                    return@withTransaction MainAccess.ReadOnly
            }
            MainAccess.Tracked
        } catch (e: CancellationException) { throw e }
        catch (_: Exception) { MainAccess.ReadOnly }
    }
