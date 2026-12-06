package com.whitemoon319.ocvault.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [ItemEntity::class, ConflictEntity::class, SyncStateEntity::class],
    version = 1,
    exportSchema = true,
)
abstract class AppDb : RoomDatabase() {

    abstract fun items(): ItemDao
    abstract fun conflicts(): ConflictDao
    abstract fun syncState(): SyncStateDao

    companion object {
        private const val NAME = "ocvault.db"

        @Volatile
        private var instance: AppDb? = null

        fun get(context: Context): AppDb = instance ?: synchronized(this) {
            instance ?: build(context.applicationContext).also { instance = it }
        }

        private fun build(context: Context): AppDb =
            Room.databaseBuilder(context, AppDb::class.java, NAME)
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