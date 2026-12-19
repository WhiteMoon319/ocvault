package com.whitemoon319.ocvault.data.sync

import org.junit.Assert.assertEquals
import org.junit.Test

class RelationGraphViewSyncTest {
    @Test
    fun namedViewSetKeyIsShownInConflictDiff() {
        val rows = PayloadDiff.diff(
            """{"relationGraphViewSets":{"project-a":{"activeViewId":"default"}}}""",
            """{"relationGraphViewSets":{"project-a":{"activeViewId":"named"}}}""",
        )

        val row = rows.first { it.label == "命名关系图视图" }
        assertEquals(DiffKind.Removed, row.kind)
    }

    @Test
    fun missingNamedViewSetRemainsAnAdditivePayloadChange() {
        val rows = PayloadDiff.diff(
            "{}",
            """{"relationGraphViewSets":{"project-a":{"activeViewId":"default","views":[]}}}""",
        )

        val row = rows.single { it.label == "命名关系图视图" }
        assertEquals(DiffKind.Added, row.kind)
    }
}

