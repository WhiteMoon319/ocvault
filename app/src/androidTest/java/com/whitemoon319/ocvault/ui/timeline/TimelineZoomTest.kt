package com.whitemoon319.ocvault.ui.timeline

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.*
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class TimelineZoomTest {
    @get:Rule val compose = createComposeRule()
    private lateinit var zoom: TimelineZoom
    private var taps = 0
    private val host get() = compose.onNodeWithTag("list")

    @Before fun setup() {
        compose.setContent {
            zoom = rememberTimelineZoom(rememberLazyListState())
            LazyColumn(Modifier.size(300.dp, 400.dp).testTag("list").timelinePinch(zoom), state = zoom.list) {
                items(80, key = { it }) { i ->
                    ScaledEvent(zoom) {
                        Box(Modifier.fillMaxWidth().height(50.dp).testTag("row$i").clickable { taps++ })
                    }
                }
            }
        }
    }
    private fun pinch(from: Float, to: Float) {
        host.performTouchInput {
            val dx = Offset(width * from, 0f)
            down(0, center - dx)
            down(1, center + dx)
            for (i in 1..10) {
                val delta = Offset(width * (from + (to - from) * i / 10f), 0f)
                updatePointerTo(0, center - delta)
                updatePointerTo(1, center + delta)
                move()
            }
            up(1)
            up(0)
        }
        compose.waitForIdle()
    }
    @Test fun pinchKeepsRowUnderFocusAndUsesFullWidth() {
        val row = compose.onNodeWithTag("row3")
        val before = row.fetchSemanticsNode().boundsInRoot
        pinch(.12f, .22f)
        val after = row.fetchSemanticsNode().boundsInRoot
        Assert.assertEquals(175, zoom.percent)
        Assert.assertEquals(before.bottom, after.bottom, 2f)
        Assert.assertEquals(before.width, after.width, 1f)
        Assert.assertEquals(0, taps)
        pinch(.3f, .09f)
        Assert.assertEquals(65, zoom.percent)
        Assert.assertTrue(zoom.list.layoutInfo.visibleItemsInfo.size >= 12)
        host.performScrollToIndex(79)
        compose.onNodeWithTag("row79").assertIsDisplayed().performClick()
        Assert.assertEquals(1, taps)
    }
    @Test fun singleFingerScrollAndResetKeepWorking() {
        host.performTouchInput { swipeUp() }
        compose.waitForIdle()
        Assert.assertTrue(zoom.list.firstVisibleItemIndex > 0)
        Assert.assertEquals(100, zoom.percent)
        host.performScrollToIndex(25)
        pinch(.12f, .18f)
        Assert.assertEquals(150, zoom.percent)
        compose.runOnIdle { zoom.resize(1f, zoom.list.layoutInfo.viewportSize.height / 2f, true) }
        compose.waitForIdle()
        Assert.assertEquals(100, zoom.percent)
        Assert.assertTrue(zoom.list.firstVisibleItemIndex in 24..26)
    }
}
