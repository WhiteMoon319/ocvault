package com.whitemoon319.ocvault.ui.time

import android.app.Application
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.whitemoon319.ocvault.data.db.AppDb
import com.whitemoon319.ocvault.data.model.newId
import com.whitemoon319.ocvault.data.time.*
import com.whitemoon319.ocvault.ui.theme.OcTheme
import org.junit.After
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class TrialUiTest {
    @get:Rule val compose = createComposeRule()
    private val app = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as Application
    private val file = "trial-${newId()}"
    private val store = TrialStore(Room.inMemoryDatabaseBuilder(app, AppDb::class.java).build())
    private lateinit var model: TrialController
    private fun launch() {
        compose.runOnIdle { model = TrialController(app, store, file) }
        compose.setContent { OcTheme { TreatyTrial(model) } }
        await()
    }
    private fun await() {
        // Give the activity looper a chance to process IO completions between checks.
        compose.waitUntil(timeoutMillis = 20000) { compose.runOnIdle { !model.busy } }
        compose.waitForIdle()
        assertNotNull(model.book)
    }
    private fun tap(tag: String, scroll: Boolean = true) {
        val node = compose.onNodeWithTag(tag)
        if (scroll) node.performScrollTo()
        node.assertIsEnabled().assertIsDisplayed().performClick()
        if (tag == "save") {
            compose.waitUntil(timeoutMillis = 20000) {
                compose.runOnIdle { model.page == Page.Story && !model.busy }
            }
            compose.onNodeWithTag("tab-Story").assertIsDisplayed()
        }
        await()
    }
    private fun input(tag: String, value: String) {
        compose.onNodeWithTag(tag).performScrollTo().performTextReplacement(value)
        // Let the IME finish resizing the viewport before scrolling to a button below the editor.
        androidx.test.espresso.Espresso.closeSoftKeyboard()
        compose.waitForIdle()
        compose.onNodeWithTag(tag).assertTextContains(value)
    }
    private fun fork() {
        tap("fork")
        compose.onNodeWithTag("cut-2").assertIsSelected()
        compose.onNodeWithTag("fork-confirm").assertIsNotEnabled()
        input("name", "云外")
        tap("fork-confirm")
        assertEquals("云外", model.book!!.tracks.last().name)
    }
    @After fun clean() {
        store.close()
        app.deleteSharedPreferences(file)
    }

    @Test fun writeTwoEndingsAndCompare() {
        launch()
        fork()
        val id = model.selected!!
        tap("edit")
        input("ending-input", "渡口重开")
        tap("save")
        tap("line-mainline")
        tap("edit")
        input("ending-input", "兵临城下")
        for (tag in listOf("death", "break", "fall")) tap(tag)
        tap("save")
        tap("tab-Compare", false)
        compose.onNodeWithTag("text-mainline").assertTextEquals("兵临城下")
        compose.onNodeWithTag("text-$id").assertTextEquals("渡口重开")
        val book = model.book!!
        assertTrue(book.main.knowsLetter && !book.main.alive && !book.main.allied && !book.main.countryExists)
        val other = book.find(id)!!
        assertTrue(!other.knowsLetter && other.alive && other.allied && other.countryExists)
        tap("tab-Story", false)
        tap("line-$id")
        compose.onNodeWithTag("text-$id").assertTextEquals("渡口重开")
    }

    @Test fun previewCancelRestoreAndReverse() {
        launch()
        tap("tab-Copies", false)
        tap("backup")
        tap("tab-Story", false)
        fork()
        val before = model.book
        tap("tab-Copies", false)
        tap("restore")
        assertEquals(1, model.preview!!.tracks.size)
        assertEquals(before, model.book)
        tap("back")
        assertEquals(before, model.book)
        tap("restore")
        tap("apply")
        assertEquals(Treaty.initial(), model.book)
        tap("tab-Copies", false)
        tap("restore")
        tap("apply")
        assertEquals(before, model.book)
    }

    @Test fun restoreOnlyTheChosenBranch() {
        launch()
        fork()
        val id = model.selected!!
        tap("edit")
        input("ending-input", "渡口重开")
        tap("save")
        tap("tab-Copies", false)
        tap("backup")
        tap("tab-Story", false)
        tap("edit")
        input("ending-input", "使节归来")
        tap("save")
        tap("line-mainline")
        tap("edit")
        input("ending-input", "兵临城下")
        tap("save")
        tap("tab-Copies", false)
        tap("restore")
        tap("only-$id")
        tap("apply")
        assertEquals("兵临城下", model.book!!.main.ending?.text)
        assertEquals("渡口重开", model.book!!.find(id)!!.ending?.text)
        assertEquals(id, model.selected)
    }

    @Test fun fileExportReadBackAndDamagedImportUseTheApplicationResolver() {
        val output = java.io.File.createTempFile("treaty-", ".json", app.cacheDir)
        val uri = android.net.Uri.fromFile(output)
        try {
            launch()
            fork()
            val id = model.selected!!
            tap("edit")
            input("ending-input", "渡口重开")
            tap("save")
            val saved = model.book!!
            tap("tab-Copies", false)
            compose.runOnIdle { model.export(uri) }
            await()
            assertEquals(com.whitemoon319.ocvault.R.string.trial_exported, model.notice)
            assertEquals(saved, TrialArchive.decode(output.readBytes()))
            tap("tab-Story", false)
            tap("edit")
            input("ending-input", "盟使归来")
            tap("save")
            val edited = model.book!!
            tap("tab-Copies", false)
            compose.runOnIdle { model.review(uri) }
            await()
            assertEquals(saved, model.preview)
            assertEquals(edited, model.book)
            tap("only-$id")
            tap("apply")
            val restored = model.book!!
            assertEquals(listOf("渡口重开", "盟使归来", "渡口重开"), restored.find(id)!!.versions.map { it.value.text })
            output.writeText("{")
            tap("tab-Copies", false)
            compose.runOnIdle { model.review(uri) }
            await()
            assertNull(model.preview)
            assertEquals(com.whitemoon319.ocvault.R.string.trial_invalid, model.notice)
            assertEquals(restored, model.book)
            tap("restore")
            assertEquals(edited, model.preview)
        } finally { output.delete() }
    }

    @Test fun changingCutBeforeConfirmDoesNotMutateDraftOrPact() {
        launch()
        tap("fork")
        input("name", "Main line")
        compose.onNodeWithTag("fork-confirm").assertIsNotEnabled()
        input("name", "主线")
        compose.onNodeWithTag("fork-confirm").assertIsNotEnabled()
        input("name", "西行")
        tap("cut-3")
        tap("cut-0")
        compose.onNodeWithTag("cut-0").assertIsSelected()
        tap("fork-confirm")
        assertFalse(model.book!!.tracks.last().allied)
        assertTrue(model.book!!.main.allied)
        tap("edit")
        compose.onNodeWithTag("break").assertDoesNotExist()
        input("ending-input", "西行纪")
        tap("save")
        tap("edit")
        input("ending-input", "西行续")
        tap("save")
        assertEquals(listOf("西行纪", "西行续"), model.book!!.tracks.last().versions.map { it.value.text })
    }
}
