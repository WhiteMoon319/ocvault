package com.whitemoon319.ocvault.data.auth

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.whitemoon319.ocvault.data.db.*
import com.whitemoon319.ocvault.data.model.*
import com.whitemoon319.ocvault.data.repo.VaultRepo
import java.util.UUID
import javax.crypto.AEADBadTagException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class CredentialArchiveTest {
    @Test fun offlineWritingAndSyncStateSurviveCloseReopenAndRecovery() = runBlocking<Unit> {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val name = "credential-archive-${UUID.randomUUID()}.db"
        val uid = "offline-author"
        val draft = Article("chapter", "p", "会盟", "初稿")
        val store = object : LoginStore {
            var deleted = false
            override fun load(): StoredLogin? = if (deleted) null else throw AEADBadTagException()
            override fun save(login: StoredLogin) = error("Unexpected login")
            override fun clear() = error("Unexpected logout")
            override fun rebuild() { deleted = true }
        }
        suspend fun <T> withArchive(block: suspend (AppDb) -> T): T {
            val db = Room.databaseBuilder(context, AppDb::class.java, name).build()
            return try { block(db) } finally { db.close() }
        }
        suspend fun snapshot(db: AppDb): List<Any?> {
            val versions = db.bodyVersions()
            return listOf(db.items().getByIds(uid, listOf("p", draft.id)).sortedBy { it.id },
                db.items().dirtyIds(uid).sorted(), db.syncState().get(uid), db.conflicts().listOpen(),
                versions.list(uid, draft.id, "p").map { versions.read(uid, draft.id, "p", it.slot) })
        }
        try {
            val first = HttpAuthProvider(store)
            assertFalse(first.recover(first.credentialIssue.value!!))
            assertTrue(first.credentialIssue.value!!.canRebuild)
            val before = withArchive { db ->
                val repo = VaultRepo(db, uid)
                repo.saveProject(Project(id = "p", name = "大昭"))
                repo.saveArticle(draft, countWords = false)
                db.bodyVersions().put(BodyVersion(uid, draft.id, "p", "mark:1", 1L, "里程碑", draft.body))
                repo.saveArticle(draft.copy(body = "离线续写"), countWords = false)
                db.syncState().upsert(SyncStateEntity(uid, "test-target", since = 81L))
                db.conflicts().insert(ConflictEntity("conflict", draft.id, Kind.Article.wire,
                    repo.rawItem(draft.id)!!.payload, "{}", 2, 82L, 1L))
                assertTrue(db.bodyVersions().list(uid, draft.id, "p").any { it.slot.startsWith("day:") })
                // A conflict keeps the dirty chapter local and out of the upload queue.
                assertTrue(repo.rawItem(draft.id)!!.dirty)
                assertFalse(draft.id in repo.dirtyIds())
                assertTrue("p" in repo.dirtyIds())
                snapshot(db)
            }
            assertFalse(store.deleted)
            val reopened = HttpAuthProvider(store)
            withArchive { db ->
                assertEquals(before, snapshot(db))
                assertFalse(reopened.recover(reopened.credentialIssue.value!!))
                assertTrue(reopened.recover(reopened.credentialIssue.value!!, true))
                assertTrue(store.deleted)
                assertNull(reopened.current())
                assertEquals(before, snapshot(db))
            }
        } finally { context.deleteDatabase(name) }
    }
}
