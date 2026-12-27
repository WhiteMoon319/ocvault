package com.whitemoon319.ocvault.data.auth

import android.content.Context
import android.content.ContextWrapper
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.util.UUID
import javax.crypto.AEADBadTagException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class IsolatedSessionTest {
    @Test fun confirmedRebuildLeavesSiblingEncryptedPreferencesReadable() = runBlocking<Unit> {
        val base = InstrumentationRegistry.getInstrumentation().targetContext
        val prefix = "credential-test-${UUID.randomUUID()}-"
        val ctx = object : ContextWrapper(base) {
            override fun getApplicationContext(): Context = this
            override fun getSharedPreferences(name: String, mode: Int) = base.getSharedPreferences(prefix + name, mode)
            override fun deleteSharedPreferences(name: String): Boolean {
                check(name == "oc_secure_session")
                return base.deleteSharedPreferences(prefix + name)
            }
        }
        val siblings = listOf("model", "dav")
        fun prefs(name: String) = EncryptedSharedPreferences.create(ctx, name,
            MasterKey.Builder(ctx).setKeyScheme(MasterKey.KeyScheme.AES256_GCM).build(),
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM)
        try {
            siblings.forEach { check(prefs(it).edit().putString("probe", it).commit()) }
            val store = TokenStore(ctx)
            val session = Session("test-only", "7", "user", "Ada", 123456789L)
            store.save(StoredLogin(session))
            assertEquals(session, TokenStore(ctx).load()?.session)
            var fail = true
            val auth = HttpAuthProvider(object : LoginStore by store {
                override fun load(): StoredLogin? = if (fail) throw AEADBadTagException() else store.load()
                override fun rebuild() { store.rebuild(); fail = false }
            })
            assertFalse(auth.recover(auth.credentialIssue.value!!))
            assertEquals(session, TokenStore(ctx).load()?.session)
            assertTrue(auth.recover(auth.credentialIssue.value!!, true))
            assertNull(TokenStore(ctx).load())
            store.save(StoredLogin(session.copy(token = "second")))
            assertEquals("second", TokenStore(ctx).load()?.session?.token)
            siblings.forEach { assertEquals(it, prefs(it).getString("probe", null)) }
        } finally {
            (siblings + "oc_secure_session").forEach { base.deleteSharedPreferences(prefix + it) }
        }
    }
}
