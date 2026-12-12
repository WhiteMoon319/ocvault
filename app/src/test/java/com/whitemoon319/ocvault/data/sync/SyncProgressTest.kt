package com.whitemoon319.ocvault.data.sync

import com.whitemoon319.ocvault.data.webdav.canSkipDavFile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SyncProgressTest {
    @Test fun resetCursorIgnoresOldTargetCache() {
        assertFalse(canSkipDavFile(0, "tag", "tag"))
        assertFalse(canSkipDavFile(2, "", ""))
        assertFalse(canSkipDavFile(2, "old", "new"))
        assertTrue(canSkipDavFile(2, "tag", "tag"))
    }

    @Test fun finalPageCanBeEmptyAndCannotMoveBackwards() {
        assertEquals(9L, nextPullCursor(9, 3, 0, false))
        assertEquals(12L, nextPullCursor(9, 12, 3, true))
    }

    @Test(expected = IllegalStateException::class)
    fun noProgressCannotReportSuccess() {
        nextPullCursor(9, 9, 2, true)
    }

    @Test(expected = IllegalStateException::class)
    fun emptyIntermediatePageCannotSkipRecords() {
        nextPullCursor(9, 12, 0, true)
    }
}
