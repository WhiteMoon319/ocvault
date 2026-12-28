package com.whitemoon319.ocvault.ui.time

import androidx.compose.runtime.*
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.lifecycle.viewModelScope
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.whitemoon319.ocvault.OcApp
import com.whitemoon319.ocvault.data.model.*
import com.whitemoon319.ocvault.data.time.*
import com.whitemoon319.ocvault.ui.VaultViewModel
import com.whitemoon319.ocvault.ui.theme.OcTheme
import com.whitemoon319.ocvault.ui.theme.LocalReduceMotion
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.junit.*
import org.junit.runner.RunWith

/** Only run in the disposable emulator or the independently installed test variant. */
@RunWith(AndroidJUnit4::class)
class StudioJourneyTest {
    @get:Rule val compose = createComposeRule()
    private val app get() = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as OcApp
    private lateinit var vm: VaultViewModel
    private val pid = newId()
    private val a = newId()
    private val b = newId()
    private val one = TimelineEvent(stamp=Stamp(year=1),title="渡口")
    private val two = TimelineEvent(stamp=Stamp(year=2),title="会面")
    private val axis = Timeline(pid,events=listOf(one,two))
    private val store get() = ProjectLineStore(app.db,app.repo.uid)
    private fun tap(tag: String) {
        compose.waitUntil(15000) { compose.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithTag(tag).performScrollTo().assertIsEnabled().performClick()
        compose.waitForIdle()
    }
    private fun text(tag: String, value: String) {
        compose.onNodeWithTag(tag).performScrollTo().performTextReplacement(value)
        compose.waitForIdle()
    }
    private fun waitForBook(ready: (ProjectLines) -> Boolean) {
        compose.waitUntil(20000) {
            val state=vm.projectLines.state.value
            !state.busy && state.book?.let { it.projectId == pid && ready(it) } == true
        }
    }
    @After fun end() {
        if (::vm.isInitialized) {
            compose.runOnIdle { vm.viewModelScope.cancel() }
            runBlocking { app.repo.deleteProject(pid) }
        }
    }
    @Test fun nativeReviewDraftCutAndSpeakerJourney() {
        Assume.assumeTrue(app.packageName.endsWith(".a3check") || InstrumentationRegistry.getArguments().getString("studioJourney")=="1")
        val initial=runBlocking {
            app.repo.saveProject(Project(pid,"验收企划"))
            app.repo.saveOc(Oc(a,pid,"林照夜"));app.repo.saveOc(Oc(b,pid,"沈渡"))
            app.repo.saveTimeline(axis)
            val branch=store.fork(store.load(pid),axis,two,false,"镜海")
            val ticks=branch.lines.associate { it.id to 1L }
            val placed=branch.advance(ticks).advance(ticks).advance(ticks)
            val room=placed.openChat(axis,Focus(placed.selected,two),linkedMapOf(a to "林照夜",b to "沈渡"),"甲板")
            store.applyChange(branch,axis,room)
        }
        compose.runOnIdle { vm=VaultViewModel(app) }
        compose.waitUntil(20000) { vm.projectsReady.value }
        compose.runOnIdle { vm.setCurrentProject(pid) }
        waitForBook { it == initial }
        val visible=mutableStateOf(true)
        compose.setContent {
            val state by vm.projectLines.state.collectAsState()
            OcTheme { CompositionLocalProvider(LocalReduceMotion provides true) {
                val book = state.book
                if (book != null && visible.value) StudioDialog(vm,book,axis) { visible.value=false }
                else showHistoryIfActive(vm,Shelf.Cast)
            } }
        }
        tap("desk-Clock");tap("node-2");tap("desk-home");tap("desk-Cast")
        compose.onNodeWithTag("node-2").assertIsSelected()
        tap("node-3");tap("node-2");tap("desk-home");tap("desk-Overview")
        compose.onNodeWithTag("node-2").assertIsSelected()
        tap("node-3");tap("desk-home");tap("desk-Reset");tap("keep-$a")
        text("memory-$a","暗号");tap("round-save")
        compose.waitUntil(15000) { compose.onAllNodesWithTag("round-save").fetchSemanticsNodes().isNotEmpty() && !vm.projectLines.state.value.busy }
        tap("desk-home");tap("desk-Reset");tap("round-load")
        compose.onNodeWithTag("memory-$a").assertTextContains("暗号")
        tap("preview-round");tap("desk-home");tap("desk-Chat")
        tap("speaker-$a");text("speech","第一稿");tap("speaker-$b");text("speech","第二稿");tap("speaker-$a")
        compose.onNodeWithTag("speech").assertTextContains("第一稿")
        Assert.assertEquals(initial,runBlocking { store.load(pid) })
        tap("desk-home");tap("desk-Cut");tap("cut-${one.id}")
        compose.waitUntil(20000) { compose.onAllNodes(hasTestTag("cut-now") and isEnabled()).fetchSemanticsNodes().isNotEmpty() }
        tap("cut-now");waitForBook { it.active.clips.size==1 }
        val id=vm.projectLines.state.value.book!!.active.clips.single().id
        tap("review-restore-$id");tap("restore-$id");waitForBook { it.active.clips.isEmpty() }
        Assert.assertEquals(initial.active.axis(axis),runBlocking { store.load(pid) }.active.axis(axis))
        compose.onNodeWithTag("lines-close").assertIsDisplayed().assertIsEnabled().performClick()
        compose.waitUntil(20000) { compose.onAllNodesWithTag("moment-search").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithTag("moment-search").assertExists()
        Assert.assertEquals(initial.selected,runBlocking { store.load(pid) }.selected)
    }
    @Test fun largePickerStaysCollapsedAndCanFindTheLastEvent() {
        var picked=""
        val rows=(1..10000).map { it.toString() to "选择事件 $it" }
        compose.setContent { OcTheme { ChoiceList("large",rows,emptySet()) { picked=it } } }
        compose.onNodeWithTag("large-10000").assertDoesNotExist()
        compose.onNodeWithTag("large-picker").performClick()
        compose.onNodeWithTag("large-query").performTextReplacement("10000")
        compose.onNodeWithTag("large-10000").assertIsDisplayed().performClick()
        compose.runOnIdle { Assert.assertEquals("10000",picked) }
        compose.onNodeWithTag("large-list").assertDoesNotExist()
    }
}
