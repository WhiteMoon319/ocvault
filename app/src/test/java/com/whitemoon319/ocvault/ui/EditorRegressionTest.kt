package com.whitemoon319.ocvault.ui

import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import com.whitemoon319.ocvault.data.initialOf
import com.whitemoon319.ocvault.ui.article.BodyHistory
import com.whitemoon319.ocvault.ui.text.outlineOf
import org.junit.Assert.*
import org.junit.Test

class EditorRegressionTest {
    @Test fun aLateResultCannotSwitchSameDayEventDrafts() {
        val day = com.whitemoon319.ocvault.data.model.Stamp(year = 630, month = 8, day = 10)
        val meet = AiController.EditorKey("a", day, "meet")
        val letter = meet.copy(eventId = "letter")
        val tasks = EditorTasks<AiController.EditorKey, AiController.StructureState>()
        val pending = AiController.StructureState(meet, raw = "会盟", busy = true)
        val other = AiController.StructureState(letter, raw = "收信")
        tasks.put(meet, pending)
        tasks.put(letter, other)
        assertTrue(tasks.replace(meet, pending, pending.copy(busy = false, done = true)))
        assertSame(other, tasks.states.value[letter])
        assertEquals("会盟", tasks.states.value[meet]?.raw)
        assertNull(tasks.states.value[meet.copy(at = null, eventId = null)])
    }

    @Test fun outlinePointsToOriginalMixedLineEndings() {
        val source = "序言\r\n# 第一节\r正文\n第二章 归途\r\n### 结语"
        assertEquals(listOf("# 第一节", "第二章", "### 结语").map { source.indexOf(it) },
            outlineOf(source).map { it.offset })
    }

    @Test fun undoGroupsTypingAndKeepsReplacementSeparate() {
        val h = BodyHistory()
        val start = TextFieldValue("")
        val a = TextFieldValue("早")
        val b = TextFieldValue("早安", TextRange(2))
        val ai = TextFieldValue("早上好")
        h.record(start, a, 100)
        h.record(a, b, 300)
        h.record(b, ai)
        assertEquals(b, h.undo(ai))
        assertEquals(start, h.undo(b))
        assertEquals(b, h.redo(start))
        h.record(b, a, 320)
        assertFalse(h.canRedo)
        assertEquals(b, h.undo(a))
    }

    @Test fun compositionIsNotRestoredAfterUndo() {
        val h = BodyHistory()
        val input = TextFieldValue("ni", TextRange(2), TextRange(0, 2))
        val done = TextFieldValue("你")
        h.record(input, done)
        val previous = h.undo(done)
        assertEquals("ni", previous.text)
        assertNull(previous.composition)
    }

    @Test fun avatarDoesNotSplitSupplementaryCharacters() {
        assertEquals("🌙", initialOf("🌙小月"))
        assertEquals("A", initialOf("alice"))
    }
}
