package com.whitemoon319.ocvault.data.time

import android.content.Context
import androidx.room.Room
import androidx.room.withTransaction
import com.whitemoon319.ocvault.data.db.AppDb
import com.whitemoon319.ocvault.data.db.ItemEntity
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString

@Serializable
private data class TrialIndex(val tracks: List<String>, val digest: String)

/** The trial owns its entire DB. Neither its records nor its backup enter the normal dirty queue. */
internal class TrialStore(private val db: AppDb) : AutoCloseable {
    companion object {
        private const val manifest = "treaty_index"
        private const val backup = "treaty_backup"
        fun open(context: Context) = TrialStore(Room.databaseBuilder(context.applicationContext,
            AppDb::class.java, "treaty-alpha1.db").addMigrations(AppDb.MIGRATION_5_6).build())

        /** Exercise the same schema and read path in isolation before offering a restore. */
        suspend fun stage(context: Context, book: TrialBook): TrialBook =
            TrialStore(Room.inMemoryDatabaseBuilder(context.applicationContext, AppDb::class.java).build()).use { trial ->
                trial.replace(trial.load(), book)
                trial.load().also { check(it == book) }
            }
    }
    override fun close() = db.close()
    private val dao get() = db.items()
    private fun row(id: String, kind: String, payload: String) =
        ItemEntity(Treaty.owner, id, kind, payload = payload, dirty = false)
    private suspend fun data(id: String, kind: String) = requireNotNull(dao.get(Treaty.owner, id))
        .also { require(it.kind == kind && !it.deleted && !it.dirty) }.payload

    private suspend fun verifySource(): MainlineRead.Ready {
        for (source in Treaty.source) check(dao.get(Treaty.owner, source.id) == source.entity())
        return db.readMainline(Treaty.owner, Treaty.project) as? MainlineRead.Ready ?: error("Invalid source")
    }

    private suspend fun current(): TrialBook {
        val index = trialJson.decodeFromString<TrialIndex>(data(manifest, "timeManifest"))
        val book = TrialBook(index.tracks.map { id ->
            trialJson.decodeFromString<StoryTrack>(data("track_$id", "timeTrack")).also { check(it.id == id) }
        })
        check(index.digest == TrialArchive.digest(book))
        return book
    }

    private suspend fun publish(book: TrialBook, old: TrialBook?): TrialBook {
        TrialArchive.encode(book) // Check the resulting export and recovery size before any writes.
        if (old == book) return book
        for (track in book.tracks) {
            if (old?.find(track.id) != track) dao.upsert(row("track_${track.id}", "timeTrack", trialJson.encodeToString(track)))
        }
        // Old lines no longer referenced after a restore are never returned as active lines.
        val index = TrialIndex(book.tracks.map { it.id }, TrialArchive.digest(book))
        dao.upsert(row(manifest, "timeManifest", trialJson.encodeToString(index)))
        return current().also { check(it == book) }
    }

    suspend fun load(): TrialBook = db.withTransaction {
        if (dao.get(Treaty.owner, manifest) == null) {
            check(dao.exportIds(Treaty.owner).isEmpty())
            dao.upsertAll(Treaty.source.map { it.entity() })
            publish(Treaty.initial(), null)
        }
        val source = verifySource()
        val result = current()
        for (base in result.tracks.map { it.base }.distinct()) check(source.freeze(base.cut, Treaty.cast) == base)
        result
    }

    suspend fun fork(expected: TrialBook, name: String, cut: TimeAnchor) = db.withTransaction {
        val source = verifySource()
        val before = current()
        if (before != expected || source.freeze(cut, Treaty.cast) != Treaty.bases[cut]) throw TrialConflict()
        publish(before.fork(name, cut), before)
    }

    suspend fun write(track: StoryTrack, value: Outcome) = db.withTransaction {
        verifySource()
        val before = current()
        publish(before.write(track, value), before)
    }

    suspend fun saveBackup(expected: TrialBook) = db.withTransaction {
        verifySource()
        if (expected != current()) throw TrialConflict()
        dao.upsert(row(backup, "timeBackup", TrialArchive.encode(expected).decodeToString()))
        check(readBackup() == expected)
    }

    suspend fun readBackup(): TrialBook? = db.withTransaction {
        if (dao.get(Treaty.owner, backup) == null) null
        else TrialArchive.decode(data(backup, "timeBackup").toByteArray())
    }

    /** Explicit restore preserves the displaced version. Sync may only advance the local version. */
    suspend fun replace(expected: TrialBook, next: TrialBook, sync: Boolean = false) = db.withTransaction {
        verifySource()
        if (current() != expected) throw TrialConflict()
        if (sync) check(expected.merge(next) == next)
        else if (next != expected) saveBackup(expected)
        publish(next, expected)
    }
}
