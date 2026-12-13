package com.whitemoon319.ocvault.ui.roleplay

import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class DialogueDraftsTest {
    @Test fun reopeningRestoresOnlyUnsentTextAndLateCommitsCannotEraseNewInput() = runBlocking {
        val disk = mutableMapOf<String, String>()
        fun open() = DialogueDrafts(this, disk::get) { id, value ->
            if (value == null) disk.remove(id) else disk[id] = value
        }
        val drafts = open()
        drafts.edit("a", "第一句")
        drafts.edit("a", "第二句")
        drafts.edit("b", " 另一场 ")
        drafts.flush("a")
        drafts.flush("b")
        val reopened = open()
        assertEquals("第二句", reopened["a"])
        assertEquals("", reopened["c"])
        reopened.edit("a", "新草稿")
        reopened.accepted("a", "第二句")
        assertEquals("新草稿", reopened["a"])
        reopened.accepted("b", "另一场")
        assertFalse(disk.containsKey("b"))
        reopened.edit("a", "")
        assertTrue(disk.isEmpty())
    }
}
