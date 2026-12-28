package com.whitemoon319.ocvault.ui.time

import androidx.compose.runtime.*
import androidx.compose.foundation.verticalScroll
import com.whitemoon319.ocvault.ui.design.Scaffold
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import androidx.compose.ui.graphics.asAndroidBitmap
import com.whitemoon319.ocvault.ui.theme.design.Design
import com.whitemoon319.ocvault.ui.theme.design.DesignLanguage
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.lifecycle.viewModelScope
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.whitemoon319.ocvault.OcApp
import com.whitemoon319.ocvault.data.model.*
import com.whitemoon319.ocvault.data.time.*
import com.whitemoon319.ocvault.data.time.Encounter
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
    private val previousDesign = Design.language.value
    private val dark get() = proof == "dark" || InstrumentationRegistry.getArguments().getString("studioTheme") == "dark"
    private val pid = newId()
    private val a = newId()
    private val b = newId()
    private val one = TimelineEvent(stamp=Stamp(year=1),title="渡口")
    private val two = TimelineEvent(stamp=Stamp(year=2),title="会面")
    private val axis = Timeline(pid,events=listOf(one,two))
    private val store get() = ProjectLineStore(app.db,app.repo.uid)
    // Optional captures of the synthetic test window only, on the dedicated local test build.
    private val proof get() = InstrumentationRegistry.getArguments().getString("studioProof")?.takeIf {
        app.packageName.endsWith(".a3check") && it in setOf("paper","dark")
    }
    private fun capture(step: String) {
        val mode = proof ?: return
        compose.waitUntil(20000) { compose.onAllNodesWithTag("studio-body").fetchSemanticsNodes(atLeastOneRootRequired=false).isNotEmpty() }
        compose.waitForIdle()
        val window = if (compose.onAllNodes(isDialog()).fetchSemanticsNodes().size==1) compose.onNode(isDialog())
            else compose.onNodeWithTag("studio-host")
        val bitmap = window.captureToImage().asAndroidBitmap()
        java.io.File(app.cacheDir,"$mode-$step.png").outputStream().use { bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG,100,it) }
    }
    private fun tap(tag: String) {
        compose.waitUntil(15000) { compose.onAllNodesWithTag(tag).fetchSemanticsNodes(atLeastOneRootRequired=false).isNotEmpty() }
        val target=compose.onNodeWithTag(tag)
        if (tag !in setOf("desk-home","cut-now","start-round","review-edit")) target.performScrollTo()
        target.assertIsDisplayed().assertIsEnabled().performClick()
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
        if (proof != null || dark) compose.runOnIdle { Design.setLanguage(app,previousDesign) }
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
        compose.runOnIdle {
            if (proof!=null || dark) Design.setLanguage(app,if (dark) DesignLanguage.Miuix else DesignLanguage.Shujian)
            vm=VaultViewModel(app)
        }
        compose.waitUntil(20000) { vm.projectsReady.value }
        compose.runOnIdle { vm.setCurrentProject(pid) }
        waitForBook { it == initial }
        val visible=mutableStateOf(true)
        compose.setContent {
            val state by vm.projectLines.state.collectAsState()
            OcTheme(systemDark=dark) { CompositionLocalProvider(LocalReduceMotion provides true) {
                Scaffold(Modifier.testTag("studio-host")) { _ ->
                    val book = state.book
                    if (book != null && visible.value) StudioDialog(vm,book,axis) { visible.value=false }
                    else showHistoryIfActive(vm,Shelf.Cast)
                }
            } }
        }
        capture("home")
        tap("desk-Clock")
        tap("node-2")
        capture("clock")
        tap("desk-home")
        tap("desk-Cast")
        compose.onNodeWithTag("node-2").assertIsSelected()
        tap("node-3");tap("node-2");tap("desk-home");tap("desk-Overview")
        compose.onNodeWithTag("node-2").assertIsSelected()
        tap("node-3");tap("desk-home");tap("desk-Reset");tap("keep-$a")
        text("memory-$a","暗号");tap("round-save")
        compose.waitUntil(15000) { compose.onAllNodesWithTag("round-save").fetchSemanticsNodes().isNotEmpty() && !vm.projectLines.state.value.busy }
        tap("desk-home");tap("desk-Reset");tap("round-load")
        compose.onNodeWithTag("memory-$a").assertTextContains("暗号")
        tap("preview-round")
        compose.waitUntil(20000) { compose.onAllNodesWithTag("start-round").fetchSemanticsNodes().isNotEmpty() }
        capture("review")
        tap("review-edit")
        tap("desk-home")
        tap("desk-Chat")
        tap("speaker-$a");text("speech","第一稿");tap("speaker-$b");text("speech","第二稿");tap("speaker-$a")
        compose.onNodeWithTag("speech").assertTextContains("第一稿")
        Assert.assertEquals(initial,runBlocking { store.load(pid) })
        tap("desk-home");tap("desk-Cut");tap("cut-${one.id}")
        compose.waitUntil(20000) { compose.onAllNodes(hasTestTag("cut-now") and isEnabled()).fetchSemanticsNodes().isNotEmpty() }
        capture("cut")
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
    @Test fun threeCrossingsHaveDistinctControlsAndArchivedClockIsOptIn() {
        Assume.assumeTrue(app.packageName.endsWith(".a3check") || InstrumentationRegistry.getArguments().getString("studioJourney")=="1")
        val seed=runBlocking {
            app.repo.saveProject(Project(pid,"并行核对"))
            app.repo.saveOc(Oc(a,pid,"林照夜"))
            app.repo.saveOc(Oc(b,pid,"沈渡"))
            app.repo.saveTimeline(axis)
            val branch=store.fork(store.load(pid),axis,two,false,"镜海")
            val third=store.fork(store.select(branch,branch.main.id),axis,two,false,"灯塔")
            val selected=store.select(third,branch.selected)
            val host=BodyRef(branch.active.history,b)
            val home=BodyRef(branch.main.history,a)
            val guest=BodyRef(third.active.history,a)
            val held=selected.advance(selected.lines.associate { it.id to 1L }).perform(Move.Swap,guest,host)
                .perform(Move.Depart,home).perform(Move.Settle,home,host).archiveLine(third.selected,true)
            store.applyChange(selected,axis,held)
        }
        compose.runOnIdle {
            if (proof!=null || dark) Design.setLanguage(app,if (dark) DesignLanguage.Miuix else DesignLanguage.Shujian)
            vm=VaultViewModel(app)
        }
        compose.waitUntil(20000) { vm.projectsReady.value }
        compose.runOnIdle { vm.setCurrentProject(pid) }
        waitForBook { it==seed }
        compose.setContent {
            val state by vm.projectLines.state.collectAsState()
            OcTheme(systemDark=dark) { CompositionLocalProvider(LocalReduceMotion provides true) {
                Scaffold(Modifier.testTag("studio-host")) { _ ->
                    state.book?.let { StudioDialog(vm,it,axis) {} }
                }
            } }
        }
        val archived=seed.lines.last().id
        tap("desk-Clock")
        compose.onNodeWithTag("delta-$archived").assertDoesNotExist()
        tap("clock-archived")
        compose.onNodeWithTag("delta-$archived").assertExists()
        tap("desk-home");tap("desk-Reset")
        val crossings=seed.crossingsHere()
        Assert.assertEquals(3,crossings.size)
        val tags=crossings.map { x -> "cross-${seed.byHistory(x.host.history).id}-${x.host.id}-${seed.byHistory(x.guest.history).id}-${x.guest.id}-Stay" }
        tags.forEach { tap(it) }
        tags.forEach { compose.onNodeWithTag(it).assertIsSelected() }
        tap("round-save")
        compose.waitUntil(20000) { !vm.projectLines.state.value.busy }
        Assert.assertEquals(3,runBlocking { store.pendingRound(seed) }!!.byCrossing.size)
        tap("desk-home");tap("desk-Reset");tap("round-load")
        tags.forEach { compose.onNodeWithTag(it).assertIsSelected() }
        tap("preview-round")
        compose.waitUntil(20000) { compose.onAllNodesWithTag("start-round").fetchSemanticsNodes().isNotEmpty() }
        capture("crossings")
        tap("review-edit")
        Assert.assertEquals(seed,runBlocking { store.load(pid) })
    }

    @Test fun projectionConsentStartsExcludedAndCanBeWithdrawn() {
        val source=Focus("one",one)
        val dest=Focus("two",two)
        val link=Encounter("image",source,dest,true,"渡口灯火",viewers=setOf(a),image=Projection(learned=mapOf(a to two)))
        val choice=mutableStateOf<Map<String,ImageChoice>>(emptyMap())
        compose.setContent { OcTheme {
            androidx.compose.foundation.layout.Column(androidx.compose.ui.Modifier.verticalScroll(androidx.compose.foundation.rememberScrollState())) {
                ImageChoices(mapOf(link.id to (null to link)),choice.value) { id,value -> choice.value=choice.value+(id to value) }
            }
        } }
        compose.onNodeWithTag("omit-image").assertIsSelected()
        compose.onNodeWithTag("local-image").assertDoesNotExist()
        tap("remote-image");compose.onNodeWithTag("restore-alert-image").assertExists()
        tap("omit-image");compose.onNodeWithTag("restore-alert-image").assertDoesNotExist()
        compose.runOnIdle { Assert.assertEquals(ImageChoice.Omit,choice.value["image"]) }
    }
}
