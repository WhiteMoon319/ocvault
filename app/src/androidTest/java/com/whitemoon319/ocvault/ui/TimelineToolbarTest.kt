package com.whitemoon319.ocvault.ui

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.whitemoon319.ocvault.ui.folio.Glyph
import com.whitemoon319.ocvault.ui.folio.Link
import com.whitemoon319.ocvault.ui.theme.OcTheme
import com.whitemoon319.ocvault.ui.theme.design.Design
import com.whitemoon319.ocvault.ui.theme.design.DesignLanguage
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class TimelineToolbarTest {
    @get:Rule val compose = createComposeRule()

    @Test fun writingActionsAndBookTitlesHaveVisibleClickableText() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val original = Design.language.value
        val scale = mutableStateOf(1f)
        val labels = listOf("导出", "文章信息", "删除", "雾港的三天", "Export", "Article details", "Delete")
        var clicked = ""
        try {
            compose.setContent {
                OcTheme {
                    CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density,scale.value)) {
                        Row(Modifier.width(320.dp).horizontalScroll(rememberScrollState())) {
                            for (name in labels) Link(name,if (name == labels[3]) Glyph.Go else null) { clicked = name }
                        }
                    }
                }
            }
            for (theme in DesignLanguage.entries) for (size in listOf(1f,1.5f)) {
                compose.runOnIdle { Design.setLanguage(context,theme); scale.value=size }
                for (label in labels) {
                    compose.onNodeWithText(label).performScrollTo().assertIsDisplayed().assertHasClickAction()
                        .assertWidthIsAtLeast(48.dp).assertHeightIsAtLeast(48.dp).performClick()
                    compose.onNodeWithText(label,useUnmergedTree=true).assertWidthIsAtLeast(1.dp)
                    compose.runOnIdle { assertEquals(label,clicked) }
                }
            }
        } finally { compose.runOnIdle { Design.setLanguage(context,original) } }
    }
}
