package com.whitemoon319.ocvault.data.time

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.whitemoon319.ocvault.data.db.*
import com.whitemoon319.ocvault.data.model.*
import com.whitemoon319.ocvault.data.net.SyncRecord
import com.whitemoon319.ocvault.data.repo.VaultRepo
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.*
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class TrackPartsRoomTest {
    @Test fun missingPartKeepsPreviousHeadAndCursorRetryPublishesExactlyOnce() = runBlocking<Unit> {
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        fun fresh() = Room.inMemoryDatabaseBuilder(ctx,AppDb::class.java).build()
        val db=fresh(); val peer=fresh()
        try {
            val writer=VaultRepo(db); val reader=VaultRepo(peer)
            val pid="parts_001"; val uid=writer.uid; val head=TimeTrack.key(pid)
            val project=Project(id=pid,name="海港")
            writer.saveProject(project); reader.saveProject(project)
            val a=ProjectLineStore(db,uid); val b=ProjectLineStore(peer,uid)
            val start=a.load(pid);val random=java.util.Random(500)
            val book=(1..85).fold(start){ current,i ->
                val txt=buildString { append(i);repeat(10000){ append(('一'.code+random.nextInt(16000)).toChar()) } }
                current.write(Outcome(txt,false,false,false))
            }
            val saved=a.applyChange(start,Timeline(pid),book)
            val expected=a.enroll(saved)
            assertEquals(expected,a.load(pid))
            val local=writer.rawItem(head)!!
            val manifest=trialJson.decodeFromString<TimeTrack>(local.payload)
            assertEquals(2,manifest.format)
            val parts=manifest.parts(head).map { writer.rawItem(it)!! }
            assertTrue(parts.size > 1)
            assertFalse(writer.syncStore.partsReady(local))
            assertEquals(head,writer.dirtyIds().last())
            fun ItemEntity.remote(seq:Long) = SyncRecord(id,kind,1,seq,false,Json.parseToJsonElement(payload).jsonObject)
            val prefix = parts.dropLast(1).mapIndexed { i,p -> p.remote(i+1L) }
            reader.syncStore.applyPage(prefix,10)
            val record=local.remote(12)
            assertTrue(runCatching { reader.syncStore.applyPage(listOf(record),12) }.isFailure)
            assertEquals(10L,reader.syncStore.syncCursor());assertEquals(start,b.load(pid))
            val last=parts.last().remote(11)
            val page=listOf(last,record)
            assertEquals(2,reader.syncStore.applyPage(page,12).applied)
            assertEquals(expected,b.load(pid))
            assertEquals(0,reader.syncStore.applyPage(page,12).applied)
            assertEquals(expected,b.load(pid))
            val bad=last.copy(payload=JsonObject(last.payload+("data" to JsonPrimitive("AA=="))))
            assertTrue(runCatching { reader.syncStore.applyPage(listOf(bad),15) }.isFailure)
            assertEquals(12L,reader.syncStore.syncCursor())
        } finally { peer.close();db.close() }
    }
}
