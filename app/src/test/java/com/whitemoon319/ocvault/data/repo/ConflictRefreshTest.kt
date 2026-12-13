package com.whitemoon319.ocvault.data.repo

import com.whitemoon319.ocvault.data.db.ConflictEntity
import com.whitemoon319.ocvault.data.net.SyncRecord
import org.junit.Assert.*
import org.junit.Test

class ConflictRefreshTest {
    @Test fun pendingConflictTracksLatestRemoteEvenWhenDeleted() {
        val old = ConflictEntity("a@2", "a", "knowledge", "local", "remote", 2, 5, 1)
        val deletion = SyncRecord("a", "knowledge", 3, 8, deleted = true)
        val next = old.withRemote(deletion)
        assertEquals(old.copy(serverRev = 3, serverSeq = 8, serverDeleted = true, serverPayload = "{}"), next)
        assertSame(next, next.withRemote(deletion.copy(rev = 2, deleted = false)))
        assertFalse(next.withRemote(deletion.copy(rev = 4, deleted = false)).serverDeleted)
    }
}
