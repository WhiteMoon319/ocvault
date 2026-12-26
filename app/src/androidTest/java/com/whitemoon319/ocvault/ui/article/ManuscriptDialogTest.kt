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
}
