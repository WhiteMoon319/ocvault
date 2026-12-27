package com.whitemoon319.ocvault.data.update

import android.content.Context
import androidx.core.content.FileProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import java.util.UUID
import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class UpdateBoundaryTest {
    private val ctx get() = InstrumentationRegistry.getInstrumentation().targetContext

    @Test fun startupClaimsSurviveReopenAndConcurrentAttempts() = runBlocking<Unit> {
        val key = "schedule-test-${UUID.randomUUID()}"
        fun schedule() = UpdateSchedule(ctx.getSharedPreferences(key, Context.MODE_PRIVATE))
        try {
            val now = DAY * 3000
            schedule().enabled = true
            val starts = List(8) { async(Dispatchers.IO) { schedule().claim(now) } }.awaitAll()
            assertEquals(1, starts.count { it })
            assertFalse(schedule().claim(now + DAY - 1))
            schedule().dismiss(900, false, now + 100)
            assertFalse(schedule().claim(now + DAY))
            assertTrue(schedule().claim(now + DAY + 100))
            schedule().dismiss(900, true, now + DAY + 101)
            assertEquals(900, schedule().skipped)
            schedule().enabled = false
            assertFalse(schedule().claim(now + 3 * DAY))
            schedule().enabled = true
            assertTrue(schedule().claim(now + 3 * DAY))
        } finally { ctx.deleteSharedPreferences(key) }
    }

    @Test fun providerOnlyExposesReadySubdirectoryAndCannotShareVaultOrPartialApk() {
        val files = AndroidInstaller(ctx).directory
        val authority = "${ctx.packageName}.updates"
        val info = ctx.packageManager.resolveContentProvider(authority, 0)!!
        assertFalse(info.exported)
        assertTrue(info.grantUriPermissions)
        for (path in listOf(File(files, "incoming.apk"), ctx.getDatabasePath("trial.db"),
                File(ctx.cacheDir, "oc-upgrade-private.zip"), File(files, "ready/../other.apk"))) {
            assertTrue(runCatching { FileProvider.getUriForFile(ctx, authority, path) }.exceptionOrNull() is IllegalArgumentException)
        }
        val uri = FileProvider.getUriForFile(ctx, authority, File(files, "ready/probe.apk"))
        assertEquals("content", uri.scheme); assertEquals(authority, uri.authority)
        assertEquals("/apk/probe.apk", uri.path)
    }
}
