package com.whitemoon319.ocvault.data.repo

import com.whitemoon319.ocvault.data.db.ItemEntity
import com.whitemoon319.ocvault.data.model.*
import com.whitemoon319.ocvault.data.roleplay.*
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Test

class RoleplayStoreTest {
    @Test fun mixedSyncPagesDoNotMixSessionsAndConcurrentTurnsHaveStableOrder() {
        val session = RoleplaySession("s", "p", "a", SliceAnchor(Stamp(year = 4)), Era(),
            Persona("甲", null, emptyList(), ""), 0)
        val a = RoleplayTurn("a", "p", "s", 1, 30, "a")
        val b = a.copy(id = "b")
        val c = a.copy(id = "c", sequence = 2, createdAt = 1)
        fun row(turn: RoleplayTurn) = ItemEntity("local", turn.id, "roleplayTurn", payload = Json.encodeToString(turn))
        val rows = listOf(row(b), row(c), row(a), row(a.copy(projectId = "other")), row(a.copy(sessionId = "other")),
            row(a).copy(deleted = true), row(a).copy(id = "wrong"), row(a).copy(payload = "{"))
        assertEquals(listOf(a, b, c), transcript(session, rows, emptySet()).turns)
        assertTrue(transcript(session, rows, setOf("b")).blocked)
        assertFalse(transcript(session, rows, setOf("other")).blocked)
    }
}
