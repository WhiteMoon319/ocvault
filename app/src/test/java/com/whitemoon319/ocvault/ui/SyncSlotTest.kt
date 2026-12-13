package com.whitemoon319.ocvault.ui

import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.*
import org.junit.Test

class SyncSlotTest {
    @Test fun busyAndThrottledWritesWaitForAFreeSlot() = runBlocking {
        val busy = MutableStateFlow(true)
        var attempts = 0
        val throttled = CompletableDeferred<Unit>()
        val waiting = async(start = CoroutineStart.UNDISPATCHED) {
            awaitSyncSlot(busy) {
                if (++attempts == 1) {
                    busy.value = true
                    throttled.complete(Unit)
                    1L
                } else 0L
            }
        }
        assertEquals(0, attempts)
        busy.value = false
        withTimeout(5000) { throttled.await() }
        delay(15)
        assertFalse(waiting.isCompleted)
        busy.value = false
        withTimeout(5000) { waiting.await() }
        assertEquals(2, attempts)
    }
}
