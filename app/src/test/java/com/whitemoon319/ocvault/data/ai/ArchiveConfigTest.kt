package com.whitemoon319.ocvault.data.ai

import org.junit.Assert.*
import org.junit.Test

class ArchiveConfigTest {
    @Test fun replacingAnExistingKeyInvalidatesConfirmation() {
        val original = AiConfig.State(hasApiKey = true)
        assertNotEquals(original, original.revised(original, keyWritten = true))
        assertEquals(original, original.revised(original.copy()))
    }

    @Test fun changingModelBackDoesNotReviveConfirmation() {
        val original = AiConfig.State()
        val changed = original.revised(original.copy(model = "other"))
        assertNotEquals(original, changed.revised(changed.copy(model = original.model)))
    }
}
