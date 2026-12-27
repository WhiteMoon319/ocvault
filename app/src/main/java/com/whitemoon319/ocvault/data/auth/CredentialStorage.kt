package com.whitemoon319.ocvault.data.auth

import java.security.GeneralSecurityException
import javax.crypto.AEADBadTagException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

internal enum class CredentialStep { Read, Save, Clear, Rebuild }

/** Each failure has its own identity, so an old confirmation cannot erase a later login. */
internal class CredentialIssue(
    val step: CredentialStep,
    val unreadable: Boolean,
    val canRebuild: Boolean,
    val errorType: String,
)

// A provider exception may contain a preference key or a response. Do not propagate its text.
internal class CredentialFailure(val issue: CredentialIssue, val revoked: Boolean? = null) :
    Exception("${issue.step} (${issue.errorType})")

private fun Exception.isDecryptionFailure(): Boolean =
    generateSequence<Throwable>(this) { it.cause }.take(10).any {
        it is AEADBadTagException || (it is GeneralSecurityException && it.message == "decryption failed")
    }

/** Serialized by HttpAuthProvider. Never adopt the in-memory result of a failed commit(). */
internal class CredentialStorage(
    private val store: LoginStore,
    private val report: (CredentialIssue) -> Unit,
) {
    private val problem = MutableStateFlow<CredentialIssue?>(null)
    val issue = problem.asStateFlow()
    private var pendingSave: StoredLogin? = null
    private var retryAfterReset = CredentialStep.Read

    private inline fun <T> attempt(step: CredentialStep, block: () -> T): T {
        try {
            return block().also {
                pendingSave = null
                problem.value = null
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val invalid = e.isDecryptionFailure()
            // A failed rebuild starts a fresh sequence of attempts at the original operation.
            val previous = problem.value
            val repeated = invalid && step != CredentialStep.Rebuild && previous?.step == step && previous.unreadable
            val failure = CredentialIssue(step, invalid, repeated, e.javaClass.simpleName)
            problem.value = failure
            report(failure)
            throw CredentialFailure(failure)
        }
    }

    fun initial(): StoredLogin? = try {
        attempt(CredentialStep.Read) { store.load() }
    } catch (_: CredentialFailure) {
        null // Startup remains offline. The error is observable even if login is never attempted.
    }

    fun write(login: StoredLogin?) {
        pendingSave = login
        if (login == null) attempt(CredentialStep.Clear) { store.clear() }
        else attempt(CredentialStep.Save) { store.save(login) }
    }

    /** Retry exactly the failed operation, never the HTTP request. Recheck even after consent. */
    fun retry(shown: CredentialIssue, confirmed: Boolean): StoredLogin? {
        check(shown === issue.value)
        val operation = if (shown.step == CredentialStep.Rebuild) retryAfterReset else shown.step
        try {
            return when (operation) {
                CredentialStep.Read -> attempt(CredentialStep.Read) { store.load() }
                CredentialStep.Rebuild -> error("Cannot automatically repeat a reset")
                CredentialStep.Save -> checkNotNull(pendingSave).also { write(it) }
                CredentialStep.Clear -> { write(null); null }
            }
        } catch (failure: CredentialFailure) {
            if (!confirmed || !shown.canRebuild || !failure.issue.canRebuild) throw failure
        }
        // A failed delete can leave a revoked token or an uncommitted replacement in the
        // preferences cache. A retry after a failed write must never publish either value.
        retryAfterReset = if (operation == CredentialStep.Read) CredentialStep.Read else CredentialStep.Clear
        pendingSave = null
        return attempt(CredentialStep.Rebuild) {
            store.rebuild()
            check(store.load() == null)
            null
        }
    }
}
