package com.whitemoon319.ocvault.ui.article

import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.whitemoon319.ocvault.R
import com.whitemoon319.ocvault.data.model.Timeline
import com.whitemoon319.ocvault.data.model.TimelineEvent
import com.whitemoon319.ocvault.data.model.Stamp
import com.whitemoon319.ocvault.ui.text.tr
import com.whitemoon319.ocvault.ui.timeline.TimelineEditDialog
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.whitemoon319.ocvault.data.model.Article
import com.whitemoon319.ocvault.data.model.EventOrder
import com.whitemoon319.ocvault.ui.theme.OcTheme
import com.whitemoon319.ocvault.ui.timeline.OrderFields
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ManuscriptDialogTest {
    @get:Rule val compose = createComposeRule()

    @Test fun selectingAChapterOnlyChangesTheExportSnapshot() {
        val a = Article(title = "灯下密信", body = "信纸")
        val b = Article(title = "雪夜会盟", body = "盟书")
        var snapshot by mutableStateOf(ExportSelection(null, listOf(a, b)))
        compose.setContent { OcTheme { ExportPreview(snapshot, { snapshot = it }, {}) { error("unexpected export") } } }
        compose.onNodeWithText(a.title, substring = true).assertIsOn().performClick().assertIsOff()
        compose.runOnIdle { assertEquals(listOf(b), snapshot.selected); assertEquals(listOf(a, b), snapshot.directory) }
        compose.onNodeWithText(a.title, substring = true).performClick().assertIsOn()
        compose.runOnIdle { assertEquals(listOf(a, b), snapshot.selected) }
    }

    @Test fun editingTheEarlierBoundKeepsTheLaterChoice() {
        val choices = listOf("oath" to "盟书", "letter" to "灯下展信", "end" to "决裂")
        var order by mutableStateOf(EventOrder("oath", "end"))
        compose.setContent { OcTheme { Column { OrderFields(order, choices, true) { order = it } } } }
        compose.onNodeWithText("盟书", substring = true).performClick()
        compose.onNodeWithText("灯下展信").performClick()
        compose.runOnIdle { assertEquals(EventOrder("letter", "end"), order) }
    }

    @Test fun rejectedExportKeepsTheCurrentSelectionUntilAccepted() {
        val chapter = Article(title = "密信", body = "展信")
        val excluded = Article(title = "会盟", body = "盟约")
        val snapshot = ExportSelection(null, listOf(chapter, excluded), excluded = setOf(excluded.id), format = true)
        var accepted = false
        var dismissed = false
        var format = ""
        var attempts = 0
        compose.setContent { OcTheme {
            format = tr(R.string.exp_txt)
            ExportPreview(snapshot, { error("unexpected selection change") }, { dismissed = true }) {
                attempts++
                accepted
            }
        } }
        compose.waitForIdle()
        compose.onNodeWithText(format).performClick()
        compose.runOnIdle { assertFalse(dismissed); assertEquals(1, attempts); accepted = true }
        compose.onNodeWithText(format).performClick()
        compose.runOnIdle { assertTrue(dismissed); assertEquals(2, attempts) }
    }

    @Test fun eventWithoutBoundsCanPickAnEarlierEventInTheFullEditor() {
        val earlier = TimelineEvent("oath", Stamp(Timeline.DEFAULT_ERA_ID, 630, 8, 10), "盟誓")
        val letter = TimelineEvent("mail", earlier.stamp.copy(day = 11), "密信")
        var after = ""
        var save = ""
        var result: TimelineEvent? = null
        compose.setContent { OcTheme {
            after = tr(R.string.plan_after)
            save = tr(R.string.tl_save)
            TimelineEditDialog(letter, Timeline("p").eras, emptyList(), listOf(earlier, letter), emptyList(),
                onDismiss = {}, onSave = { result = it }, onDelete = null)
        } }
        compose.waitForIdle()
        compose.onNodeWithText(after, substring = true).performScrollTo().performClick()
        compose.onNodeWithText(" · ${earlier.title}", substring = true).performClick()
        compose.onNodeWithText(save).performClick()
        compose.runOnIdle { assertEquals(EventOrder(afterId = earlier.id), result?.orderBounds) }
    }
}
