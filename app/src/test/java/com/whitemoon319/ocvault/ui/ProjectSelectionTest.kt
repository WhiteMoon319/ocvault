package com.whitemoon319.ocvault.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class ProjectSelectionTest {
    @Test fun emptyInstallAndLastDeletionStayEmpty() {
        assertEquals("", selectProject(emptyList(), "", ""))
        assertEquals("", selectProject(emptyList(), "removed", "removed"))
    }

    @Test fun existingOrSyncedProjectsTakePrecedenceOverFallback() {
        val ids = listOf("first", "saved", "current")
        assertEquals("saved", selectProject(ids, "", "saved"))
        assertEquals("current", selectProject(ids, "current", "saved"))
        assertEquals("first", selectProject(ids, "gone", "gone"))
    }
}
