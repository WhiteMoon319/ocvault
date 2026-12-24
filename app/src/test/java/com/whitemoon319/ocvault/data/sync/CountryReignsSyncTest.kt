package com.whitemoon319.ocvault.data.sync

import com.whitemoon319.ocvault.data.db.ItemEntity
import com.whitemoon319.ocvault.data.model.*
import com.whitemoon319.ocvault.data.net.SyncStatResponse
import com.whitemoon319.ocvault.data.webdav.*
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Test

internal fun memoryDav(files: MutableMap<String, Pair<ByteArray, String>>): WebDavTransport {
    val client = object : DavFiles {
        override suspend fun list(path: String) = files.filterKeys { it.startsWith("$path/") }
            .map { (name, file) -> DavEntry(name, file.second, 1L, file.first.size.toLong(), false) }
        override suspend fun get(path: String) = files[path]?.first
        override suspend fun getVersioned(path: String) = files[path]
        override suspend fun put(path: String, bytes: ByteArray, ifMatch: String?, createOnly: Boolean): String {
            assertEquals(createOnly, path !in files)
            assertEquals(files[path]?.second, ifMatch)
            // Every successful PUT creates a new version, including delete and restore.
            val tag = ((files[path]?.second?.toInt() ?: 0) + 1).toString()
            files[path] = bytes to tag
            return tag
        }
    }
    val tags = mutableMapOf<String, String>()
    return WebDavTransport(client, { tags[it].orEmpty() }, { k, v -> tags[k] = v })
}

class CountryReignsSyncTest {
    @Test fun wholeTableOnlyAndOldServersDefer() {
        val kind = Kind.CountryReigns.wire
        assertFalse(SyncStatResponse().canPush(kind))
        assertTrue(SyncStatResponse(kinds = listOf(kind)).canPush(kind))
        assertFalse(ConflictMerge.allowsFieldMerge(kind))
        assertFalse(ConflictMerge.allowsCopy(kind))
        assertFalse(ItemEntity("local", "test", kind, rev = 1).toSyncOp("{}").merge)
    }

    @Test fun twoOfflineTablesConflictThenDeleteAndRestore() = runBlocking {
        val files = mutableMapOf<String, Pair<ByteArray, String>>()
        val a = memoryDav(files)
        val b = memoryDav(files)
        val table = CountryReigns("p", "world").replace(ReignPeriod("景和", Stamp(year = 618)))
        val codec = Json { encodeDefaults = true }
        fun op(data: CountryReigns, rev: Int, deleted: Boolean = false) = ItemEntity("local", data.id,
            Kind.CountryReigns.wire, rev = rev, deleted = deleted, payload = codec.encodeToString(data)).toSyncOp(null)
        assertTrue(a.capabilities().canPush("countryReigns"))
        assertEquals("ok", a.push("a", listOf(op(table, 0))).results.single().status)
        val first = b.pull(0, 100).changes.single()
        b.confirmPull()
        assertEquals(table, codec.decodeFromString<CountryReigns>(first.payload.toString()))
        val new = ReignPeriod("承明", Stamp("", 630, 7, 1))
        val change = table.replace(new, table.periods.single().id)
        assertEquals("ok", a.push("a", listOf(op(change, 1))).results.single().status)
        val race = table.replace(new.copy(name = "永安"), table.periods.single().id)
        assertEquals("conflict", b.push("b", listOf(op(race, 1))).results.single().status)
        assertEquals("ok", a.push("a", listOf(op(change, 2, true))).results.single().status)
        assertTrue(b.pull(1, 100).changes.single().deleted)
        b.confirmPull()
        assertEquals("ok", a.push("a", listOf(op(change, 3))).results.single().status)
        val restored = b.pull(2, 100).changes.single()
        assertFalse(restored.deleted)
        assertEquals(change, codec.decodeFromString<CountryReigns>(restored.payload.toString()))
    }
}
