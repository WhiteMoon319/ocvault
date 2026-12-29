package com.whitemoon319.ocvault.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        ItemEntity::class,
        ConflictEntity::class,
        SyncStateEntity::class,
        ItemVersionEntity::class,
        SyncBaseEntity::class,
        BodyVersion::class,
    ],
    version = 6,
    exportSchema = true,
)
abstract class AppDb : RoomDatabase() {

    abstract fun items(): ItemDao
    abstract fun conflicts(): ConflictDao
    abstract fun syncState(): SyncStateDao
    abstract fun bodyVersions(): BodyVersionDao
    abstract fun versions(): VersionDao

    companion object {
        private const val NAME = "ocvault.db"

        @Volatile
        private var instance: AppDb? = null

        fun get(context: Context): AppDb = instance ?: synchronized(this) {
            instance ?: build(context.applicationContext).also { instance = it }
        }

        /**
         * v1 → v2：加版本历史表。
         *
         * 纯新增，不碰任何老表 —— 这是所有迁移里最安全的一种：老数据一个字节
         * 不动，新表空的也能跑。所以这个 Migration 不需要数据搬运逻辑。
         *
         * SQL 必须和 Room 自己生成的完全一致（列名、类型、NOT NULL、主键顺序）。
         * 对不上时 Room 会在启动校验阶段抛 IllegalStateException，表现是
         * 一进 App 就崩，且错误信息只说什么"预期 schema 不匹配"。
         */
        private val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `oc_item_version` (
                        `ownerUid` TEXT NOT NULL,
                        `itemId` TEXT NOT NULL,
                        `seq` INTEGER NOT NULL,
                        `serverRev` INTEGER NOT NULL,
                        `anchor` INTEGER NOT NULL,
                        `data` TEXT NOT NULL,
                        `template` TEXT NOT NULL,
                        `createdAt` INTEGER NOT NULL,
                        PRIMARY KEY(`ownerUid`, `itemId`, `seq`)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_oc_item_version_ownerUid_itemId_createdAt` " +
                        "ON `oc_item_version` (`ownerUid`, `itemId`, `createdAt`)"
                )
            }
        }

        private val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE oc_sync_state ADD COLUMN target TEXT")
                db.execSQL("ALTER TABLE oc_conflict ADD COLUMN localDeleted INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE oc_conflict ADD COLUMN serverDeleted INTEGER NOT NULL DEFAULT 0")
                db.execSQL("UPDATE oc_conflict SET localDeleted = COALESCE((SELECT deleted FROM oc_item WHERE id = itemId LIMIT 1), 0)")
            }
        }

        private val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS oc_sync_base (" +
                        "ownerUid TEXT NOT NULL, id TEXT NOT NULL, rev INTEGER NOT NULL, " +
                        "payload TEXT NOT NULL, PRIMARY KEY(ownerUid, id))"
                )
            }
        }

        internal val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS oc_body_version (
                        ownerUid TEXT NOT NULL, articleId TEXT NOT NULL, projectId TEXT NOT NULL,
                        slot TEXT NOT NULL, createdAt INTEGER NOT NULL, label TEXT NOT NULL, body TEXT NOT NULL,
                        PRIMARY KEY(ownerUid, articleId, projectId, slot),
                        FOREIGN KEY(ownerUid, articleId) REFERENCES oc_item(ownerUid, id) ON DELETE CASCADE
                    )
                    """.trimIndent()
                )
            }
        }

        internal val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE oc_conflict ADD COLUMN serverDeletedAt INTEGER NOT NULL DEFAULT 0")
            }
        }

        private fun build(context: Context): AppDb =
            Room.databaseBuilder(context, AppDb::class.java, NAME)
                .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6)
                /*
                 * 刻意不写 fallbackToDestructiveMigration。
                 *
                 * 那行代码的语义是「结构一变就把用户的库删了重建」。在 demo
                 * 里很方便，在这里是不可接受 —— 作者的档案是几个月一点点填出来的，
                 * 一次静默清库就是全丢。宁可启动时崩掉、让我被迫写一个 Migration。
                 */
                .build()
    }
}