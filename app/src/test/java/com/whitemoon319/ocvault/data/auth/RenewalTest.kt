package com.whitemoon319.ocvault.data.auth

import com.whitemoon319.ocvault.data.net.ApiException
import com.whitemoon319.ocvault.data.net.Renewal
import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Test

class RenewalTest {
    private val now = System.currentTimeMillis()
    private val original = Session("old", "42", "user", "test", now - 1)
    private class Store(var saved: StoredLogin?) : LoginStore {
        override fun load() = saved
        override fun save(login: StoredLogin) { saved = login }
        override fun clear() { saved = null }
        override fun rebuild() = error("Unexpected credential reset")
    }
    private fun result() = Renewal("new", "42", now / 1000 + 14 * 86400, "ocr_next", now / 1000 + 90 * 86400)

    @Test fun concurrentAndStaleRequestsUseOneExchange() = runBlocking {
        val store = Store(StoredLogin(original, "ocr_old"))
        var count = 0
        val auth = HttpAuthProvider(store, { key, nonce ->
            assertEquals("ocr_old", key)
            assertEquals(64, nonce.length)
            delay(10)
            count++
            result()
        }, { key, _ -> assertEquals("ocr_next", key) })
        List(12) { async { auth.access("old").token } }.awaitAll().forEach { assertEquals("new", it) }
        assertEquals("new", auth.access("old", true).token)
        assertEquals(1, count)
        assertTrue(auth.current()!!.isAlive())
        assertTrue(auth.logoutConfirmed())
        assertNull(store.saved)
        assertTrue(runCatching { auth.access("old") }.isFailure)
    }

    @Test fun lostMigrationReplyReusesDurableNonceAfterRestart() = runBlocking {
        val store = Store(StoredLogin(original.copy(expiresAt = now + 864000000)))
        var sent = ""
        val offline = HttpAuthProvider(store, { _, nonce -> sent = nonce; throw ApiException(503,"busy","") })
        assertEquals("old", offline.access("old").token)
        assertTrue(sent.isNotEmpty())
        val restarted = HttpAuthProvider(store, { key, nonce ->
            assertEquals("old", key)
            assertEquals(sent, nonce)
            result()
        })
        assertEquals("new", restarted.access("old").token)
        assertEquals("", store.saved!!.nonce)
    }

    @Test fun onlyExplicitRevocationClearsCredentials() = runBlocking {
        val store = Store(StoredLogin(original,"ocr_old"))
        for ((status, code) in listOf(429 to "busy", 401 to "bad_client", 401 to "invalid_session")) {
            val auth = HttpAuthProvider(store, { _, _ -> throw ApiException(status,code,"") })
            assertTrue(runCatching { auth.access("old") }.isFailure)
            assertEquals(code == "invalid_session", store.saved == null)
        }
    }

    @Test fun refreshWindowAndConcurrentLogout() = runBlocking {
        val early = Store(StoredLogin(original.copy(expiresAt = now + 4 * 86400000L), "ocr_old"))
        val untouched = HttpAuthProvider(early, { _, _ -> throw AssertionError("too early") })
        assertEquals("old", untouched.access("old").token)
        val store = Store(StoredLogin(original.copy(expiresAt = now + 2 * 86400000L), "ocr_old"))
        val started = CompletableDeferred<Unit>()
        val proceed = CompletableDeferred<Unit>()
        val auth = HttpAuthProvider(store, { _, _ ->
            started.complete(Unit)
            proceed.await()
            result()
        }, { key, _ -> assertEquals("ocr_next", key) })
        val job = async { auth.access("old") }
        started.await()
        val logout = async { auth.logoutConfirmed() }
        proceed.complete(Unit)
        job.await()
        assertTrue(logout.await())
        assertNull(auth.current())
        assertNull(store.saved)
    }

    @Test fun wrongUserResponseAndUnconfirmedLogout() = runBlocking {
        val store = Store(StoredLogin(original, "ocr_old"))
        val auth = HttpAuthProvider(store, { _, _ -> Renewal("bad", "other", now, "ocr_bad", now) },
            { _, _ -> throw ApiException(503, "down", "") })
        assertTrue(runCatching { auth.access("old") }.isFailure)
        assertEquals("old", auth.current()?.token)
        assertFalse(auth.logoutConfirmed())
        assertNull(store.saved)
    }
}
