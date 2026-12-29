package com.whitemoon319.ocvault.data.time

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.whitemoon319.ocvault.data.db.AppDb
import com.whitemoon319.ocvault.data.model.Project
import com.whitemoon319.ocvault.data.model.newId
import com.whitemoon319.ocvault.data.repo.VaultRepo
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AlphaFourMigrationRoomTest {
    @Test fun existingProjectAndPendingDecisionSurviveVersionFiveUpgrade() = runBlocking<Unit> {
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        val name = "upgrade-${newId()}.db"
        fun open() = Room.databaseBuilder(ctx, AppDb::class.java, name)
            .addMigrations(AppDb.MIGRATION_5_6).build()
        val project = Project(id = "harbor_migration", name = "渡口")
        try {
            val seed = open()
            try {
                VaultRepo(seed).saveProject(project)
                // The other tables are identical in 5 and 6. Recreate just the v5 conflict table
                // in this private test database and force Room to validate the migrated schema.
                val sql = seed.openHelper.writableDatabase
                sql.execSQL("DROP TABLE oc_conflict")
                sql.execSQL("""CREATE TABLE oc_conflict (
                    id TEXT NOT NULL PRIMARY KEY, itemId TEXT NOT NULL, kind TEXT NOT NULL,
                    localPayload TEXT NOT NULL, serverPayload TEXT NOT NULL, serverRev INTEGER NOT NULL,
                    serverSeq INTEGER NOT NULL, createdAt INTEGER NOT NULL, resolved INTEGER NOT NULL,
                    localDeleted INTEGER NOT NULL DEFAULT 0, serverDeleted INTEGER NOT NULL DEFAULT 0)""")
                sql.execSQL("""INSERT INTO oc_conflict SELECT 'old',id,kind,payload,'{}',2,3,4,0,0,1
                    FROM oc_item WHERE id='harbor_migration'""")
                sql.version = 5
            } finally { seed.close() }
            val upgraded = open()
            try {
                val conflict = upgraded.conflicts().openFor(project.id)!!
                assertEquals(0L, conflict.serverDeletedAt)
                assertTrue(conflict.serverDeleted)
                assertEquals(2, conflict.serverRev)
                val row = VaultRepo(upgraded).rawItem(project.id)!!
                assertEquals(row.payload, conflict.localPayload)
                assertTrue(row.payload.contains(project.name))
                assertEquals(6, upgraded.openHelper.readableDatabase.version)
            } finally { upgraded.close() }
        } finally { ctx.deleteDatabase(name) }
    }
}
