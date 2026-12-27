package com.whitemoon319.ocvault.data.auth

import com.whitemoon319.ocvault.data.net.*
import java.io.IOException
import javax.crypto.AEADBadTagException
import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Test

class CredentialRecoveryTest {
    private val later = System.currentTimeMillis() + 14L * 86400000
    private val saved = StoredLogin(Session("original", "7", "Ada", "Ada", later), "ocr_old")
    private fun broken() = SecurityException("sensitive", AEADBadTagException("secret"))
    private fun response() = LoginResponse("issued", later, UserDto("7", "Ada"))
    private fun renewal() = Renewal("next", "7", later, "ocr_new", later + 86400000)

    private class Store(var login: StoredLogin?) : LoginStore {
        var loadError: Exception? = null
        var saveError: Exception? = null
        var clearError: Exception? = null
        var resetError: Exception? = null
        var resets = 0
        var writes = 0
        override fun load(): StoredLogin? { loadError?.let { throw it }; return login }
        override fun save(login: StoredLogin) {
            writes++
            saveError?.let { throw it }
            this.login = login
        }
        override fun clear() { clearError?.let { throw it }; login = null }
        override fun rebuild() {
            resets++
            resetError?.let { throw it }
            login = null
            loadError = null
            saveError = null
            clearError = null
        }
    }

    @Test fun missingAndBadPasswordNeverOfferReset() = runBlocking<Unit> {
        val store = Store(null)
        val auth = HttpAuthProvider(store, authenticate = { _, _ -> throw ApiException(401, "bad_credentials", "") })
        assertNull(auth.current())
        assertTrue(auth.login("name", "pw").exceptionOrNull() is ApiException)
        assertNull(auth.credentialIssue.value)
        assertEquals(0, store.resets)
    }

    @Test fun unavailableKeyCanBeRetriedWithoutDestroyingLogin() = runBlocking<Unit> {
        val store = Store(saved).apply { loadError = IOException("locked") }
        val auth = HttpAuthProvider(store)
        assertNull(auth.current())
        repeat(3) {
            val problem = auth.credentialIssue.value!!
            assertFalse(problem.canRebuild)
            assertFalse(auth.recover(problem, true))
            assertFalse(auth.recover(problem))
        }
        store.loadError = null
        assertTrue(auth.recover(auth.credentialIssue.value!!))
        assertEquals(saved.session, auth.current())
        assertNull(auth.credentialIssue.value)
        assertEquals(0, store.resets)
    }

    @Test fun confirmationRechecksAndNeverDeletesRecoveredOrNewerLogin() = runBlocking<Unit> {
        val store = Store(saved).apply { loadError = broken() }
        val auth = HttpAuthProvider(store)
        val first = auth.credentialIssue.value!!
        assertFalse(first.canRebuild)
        assertFalse(auth.recover(first))
        val shown = auth.credentialIssue.value!!
        assertTrue(shown.canRebuild)
        assertFalse(auth.recover(first, true))
        store.loadError = null
        assertTrue(auth.recover(shown, true))
        assertFalse(auth.recover(shown, true))
        assertEquals(saved.session, auth.current())
        assertEquals(0, store.resets)
    }

    @Test fun repeatedTagFailureRequiresConsentAndReloginSurvivesRestart() = runBlocking<Unit> {
        val store = Store(saved).apply { loadError = broken() }
        var calls = 0
        val diagnostics = mutableListOf<String>()
        val auth = HttpAuthProvider(store, exchange = { _, _ -> renewal() }, authenticate = { _, _ -> calls++; response() },
            report = { diagnostics += "${it.step}/${it.errorType}" })
        val error = auth.login("name", "pw").exceptionOrNull()!!
        assertTrue(error is CredentialFailure)
        assertNull(error.cause)
        assertFalse(error.toString().contains("secret"))
        assertEquals(0, calls)
        assertFalse(auth.recover(auth.credentialIssue.value!!))
        assertEquals(0, store.resets)
        assertTrue(auth.recover(auth.credentialIssue.value!!, true))
        assertEquals(1, store.resets)
        assertTrue(diagnostics.all { it == "Read/SecurityException" })
        assertNull(auth.current())
        assertEquals("next", auth.login("name", "pw").getOrThrow().token)
        assertEquals(1, calls)
        val reopened = HttpAuthProvider(store, revoke = { _, _ -> })
        assertEquals(auth.current(), reopened.current())
        assertTrue(reopened.logoutConfirmed())
        assertNull(HttpAuthProvider(store).current())
    }

    @Test fun successfulServerResponseAndFailedSaveNeverPublishesOrRepeatsPassword() = runBlocking<Unit> {
        val store = Store(null).apply { saveError = AEADBadTagException() }
        var calls = 0
        val auth = HttpAuthProvider(store, authenticate = { _, _ -> calls++; response() })
        assertTrue(auth.login("name", "pw").isFailure)
        assertNull(auth.current())
        assertEquals(CredentialStep.Save, auth.credentialIssue.value?.step)
        assertFalse(auth.recover(auth.credentialIssue.value!!))
        assertTrue(auth.recover(auth.credentialIssue.value!!, true))
        assertNull(auth.current())
        assertEquals(1, calls)
        assertEquals(1, store.resets)
    }

    @Test fun commitFailureRequiresAnotherDurableWrite() = runBlocking<Unit> {
        val store = Store(null).apply { saveError = IllegalStateException("commit") }
        val auth = HttpAuthProvider(store, authenticate = { _, _ -> response() })
        assertTrue(auth.login("name", "pw").isFailure)
        store.login = saved // commit(false) can change memory without persisting anything.
        assertFalse(auth.recover(auth.credentialIssue.value!!))
        assertFalse(auth.credentialIssue.value!!.canRebuild)
        assertNull(auth.current())
        store.saveError = null
        assertTrue(auth.recover(auth.credentialIssue.value!!))
        assertEquals("issued", auth.current()?.token)
        assertEquals(3, store.writes)
    }

    @Test fun interruptedRebuildRemainsOfflineAndNeverLoops() = runBlocking<Unit> {
        val store = Store(saved).apply { loadError = broken(); resetError = IOException() }
        val auth = HttpAuthProvider(store)
        assertFalse(auth.recover(auth.credentialIssue.value!!))
        assertFalse(auth.recover(auth.credentialIssue.value!!, true))
        assertEquals(CredentialStep.Rebuild, auth.credentialIssue.value!!.step)
        assertFalse(auth.credentialIssue.value!!.canRebuild)
        assertNull(auth.current())
        store.loadError = null
        assertTrue(auth.recover(auth.credentialIssue.value!!))
        assertEquals(1, store.resets)
    }

    @Test fun failedRefreshCommitCannotFallBackToAnOldAccessToken() = runBlocking<Unit> {
        val store = Store(saved)
        val auth = HttpAuthProvider(store, exchange = { _, _ -> store.saveError = IOException(); renewal() })
        assertTrue(runCatching { auth.access("original", rejected = true) }.exceptionOrNull() is CredentialFailure)
        assertNull(auth.current())
        store.saveError = null
        assertTrue(auth.recover(auth.credentialIssue.value!!))
        assertEquals("next", auth.current()?.token)
        assertTrue(runCatching { auth.access("original") }.isFailure)
    }

    @Test fun failedLocalLogoutAlsoAttemptsRevocationAndRetriesOnlyClear() = runBlocking<Unit> {
        val store = Store(saved).apply { clearError = IOException() }
        var calls = 0
        val auth = HttpAuthProvider(store, revoke = { _, _ -> calls++ })
        val failure = runCatching { auth.logoutConfirmed() }.exceptionOrNull() as CredentialFailure
        assertEquals(true, failure.revoked)
        assertEquals(CredentialStep.Clear, failure.issue.step)
        assertNull(auth.current())
        store.clearError = null
        assertTrue(auth.recover(failure.issue))
        assertNull(store.login)
        assertEquals(1, calls)
    }

    @Test fun lateLoginResponseCannotReplaceAnotherAccount() = runBlocking<Unit> {
        val store = Store(null)
        val old = CompletableDeferred<LoginResponse>()
        val auth = HttpAuthProvider(store, exchange = { _, _ -> renewal() },
            authenticate = { name, _ -> if (name == "old") old.await() else response() })
        val pending = async(start = CoroutineStart.UNDISPATCHED) { auth.login("old", "pw") }
        auth.login("new", "pw").getOrThrow()
        old.complete(LoginResponse("late", later, UserDto("88", "old")))
        assertTrue(pending.await().isFailure)
        assertEquals("7", store.login!!.session.userId)
        assertTrue(runCatching { auth.access("late") }.isFailure)
    }

    @Test fun interruptedResetAfterLogoutMustNotRestoreTheRevokedAccount() = runBlocking<Unit> {
        val store = Store(saved).apply { clearError = broken(); resetError = IOException() }
        var revoked = 0
        val auth = HttpAuthProvider(store, revoke = { _, _ -> revoked++ })
        val failure = runCatching { auth.logoutConfirmed() }.exceptionOrNull() as CredentialFailure
        assertEquals(true, failure.revoked)
        assertFalse(auth.recover(failure.issue))
        assertFalse(auth.recover(auth.credentialIssue.value!!, true))
        assertEquals(CredentialStep.Rebuild, auth.credentialIssue.value!!.step)
        assertSame(saved, store.login)
        store.clearError = null
        assertTrue(auth.recover(auth.credentialIssue.value!!))
        assertNull(auth.current())
        assertNull(HttpAuthProvider(store).current())
        assertEquals(1, store.resets)
        assertEquals(1, revoked)
    }

    @Test fun interruptedResetAfterSaveNeverPublishesCachedUncommittedCredentials() = runBlocking<Unit> {
        val store = Store(null).apply { saveError = broken(); resetError = IOException() }
        val auth = HttpAuthProvider(store, authenticate = { _, _ -> response() })
        assertTrue(auth.login("name", "pw").isFailure)
        assertFalse(auth.recover(auth.credentialIssue.value!!))
        assertFalse(auth.recover(auth.credentialIssue.value!!, true))
        store.login = saved
        assertTrue(auth.recover(auth.credentialIssue.value!!))
        assertNull(auth.current())
        assertNull(store.login)
        assertEquals(1, store.resets)
    }

    @Test fun failedRebuildDoesNotCountAsAReadFailureForTheNextConfirmation() = runBlocking<Unit> {
        val store = Store(saved).apply { loadError = broken(); resetError = broken() }
        val auth = HttpAuthProvider(store)
        assertFalse(auth.recover(auth.credentialIssue.value!!))
        assertFalse(auth.recover(auth.credentialIssue.value!!, true))
        val reset = auth.credentialIssue.value!!
        assertEquals(CredentialStep.Rebuild, reset.step)
        assertFalse(reset.canRebuild)
        assertFalse(auth.recover(reset))
        val firstRead = auth.credentialIssue.value!!
        assertEquals(CredentialStep.Read, firstRead.step)
        assertFalse(firstRead.canRebuild)
        assertFalse(auth.recover(firstRead, true))
        assertFalse(auth.recover(firstRead))
        assertTrue(auth.credentialIssue.value!!.canRebuild)
        assertFalse(auth.recover(reset, true))
        assertEquals(1, store.resets)
        store.loadError = null
        assertTrue(auth.recover(auth.credentialIssue.value!!, true))
        assertEquals(saved.session, auth.current())
        assertEquals(1, store.resets)
    }

    @Test fun temporaryFailureDuringConfirmationCancelsRebuild() = runBlocking<Unit> {
        val store = Store(saved).apply { loadError = broken() }
        val auth = HttpAuthProvider(store)
        assertFalse(auth.recover(auth.credentialIssue.value!!))
        store.loadError = IOException("locked")
        assertFalse(auth.recover(auth.credentialIssue.value!!, true))
        assertFalse(auth.credentialIssue.value!!.canRebuild)
        store.loadError = null
        assertTrue(auth.recover(auth.credentialIssue.value!!))
        assertEquals(saved.session, auth.current())
        assertEquals(0, store.resets)
    }
}
