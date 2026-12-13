package com.whitemoon319.ocvault.data.sync

import com.whitemoon319.ocvault.data.net.SyncStatResponse
import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Test

class KnowledgeSyncTest {
    @Test fun oldServersCanStillAcceptTheRestOfTheBatch() {
        val old = Json.decodeFromString<SyncStatResponse>("""{"protocols":[1,2]}""")
        assertTrue(old.canPush("oc"))
        assertFalse(old.canPush("knowledge"))
        assertTrue(old.copy(kinds = listOf("knowledge")).canPush("knowledge"))
        assertFalse(SyncReport(deferred = 1).ok)
    }
}
