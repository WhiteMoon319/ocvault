package com.whitemoon319.ocvault.data.time

import com.whitemoon319.ocvault.data.model.*
import com.whitemoon319.ocvault.data.webdav.DavException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class TimeArchiveTest {
    private val root = ProjectLines.initial(Treaty.project)
    private val path = "chisu-lines-${root.projectId}.json"
    private val book = root.branch(Treaty.bases.getValue(Treaty.defaultCut), "收信前", "未寄").recordEdit(root)
    private val packet = TimePacket(Treaty.source.sortedBy { it.id }, book)
    private val east = Outcome("信由东去", false, false, false)
    private val west = east.copy(text = "信往西去")
    private val left = packet.copy(book = book.write(east).recordEdit(book))
    private val right = packet.copy(book = book.at(root.selected).write(west).recordEdit(book))

    @Test fun roundTripDetectsTruncationModificationAndExcessiveSize() {
        val bytes = TimeArchive.encode(left)
        assertEquals(left, TimeArchive.read(bytes.inputStream()))
        assertTrue(runCatching { TimeArchive.decode(bytes.copyOf(bytes.size - 1)) }.isFailure)
        assertTrue(runCatching { TimeArchive.decode(bytes.decodeToString().replace("信由东去","新结局").toByteArray()) }.isFailure)
        assertTrue(runCatching { TimeArchive.read(ByteArray(TimeArchive.limit+1).inputStream()) }.isFailure)
        assertTrue(runCatching { packet.copy(source = packet.source.filter { it.id != Treaty.project }).validate() }.isFailure)
        assertTrue(runCatching { packet.copy(source = packet.source + packet.source.first()).validate() }.isFailure)
    }

    @Test fun twoClientsReadBackBothEditsWithoutTransferringActiveSelection() = runBlocking<Unit> {
        TrialSyncTest.FileServer(path).use { dav ->
            val x = dav.exchange()
            val y = dav.exchange()
            assertEquals(packet,x.prepare(packet).commit(packet))
            x.prepare(left).commit(left)
            val joined = y.prepare(right).commit(right)
            assertEquals(west, joined.book.main.ending)
            assertEquals(east, joined.book.line(book.selected).ending)
            assertEquals(root.selected,joined.book.selected)
            val back = x.prepare(left)
            assertFalse(back.uploads)
            assertEquals(book.selected,back.commit(left).book.selected)
            assertEquals(3,dav.writes.get())
        }
    }

    @Test fun competingChangesFailWithoutReplacingServerOrOtherCandidate() = runBlocking<Unit> {
        TrialSyncTest.FileServer(path).use { dav ->
            val x = dav.exchange()
            x.prepare(packet).commit(packet)
            val stale = x.prepare(right)
            x.prepare(left).commit(left)
            assertTrue(runCatching { stale.commit(right) }.exceptionOrNull() is DavException)
            val competing = packet.copy(book = book.write(west).recordEdit(book))
            assertTrue(runCatching { x.prepare(competing) }.exceptionOrNull() is TrialConflict)
            assertEquals(west,competing.book.active.ending)
            assertEquals(left,TimeArchive.decode(dav.content!!))
            assertTrue(runCatching { x.prepare(right).commit(packet) }.exceptionOrNull() is TrialConflict)
        }
    }

    @Test fun simultaneousBodyClaimsCannotMergeOrCreateHalfASwap() {
        val base = book.advance(book.lines.associate { it.id to 1L }).recordEdit(book)
        val a = BodyRef(base.main.history,"a")
        val b = BodyRef(base.active.history,"b")
        val first = base.perform(Move.Swap,a,b).recordEdit(base)
        val other = base.perform(Move.Share,a,b).recordEdit(base)
        assertTrue(runCatching { first.mergeFrom(other) }.exceptionOrNull() is TrialConflict)
        assertTrue(runCatching { other.mergeFrom(first) }.exceptionOrNull() is TrialConflict)
        val saved = TimeArchive.decode(TimeArchive.encode(packet.copy(book = first))).book
        assertEquals(b.nativeMind,saved.studio.replay(saved)[a].controller)
        assertEquals(a.nativeMind,saved.studio.replay(saved)[b].controller)
    }

    @Test fun weakTagsLostWritesAndBrokenFilesNeverReportSuccess() = runBlocking<Unit> {
        TrialSyncTest.FileServer(path).use { dav ->
            val remote = dav.exchange()
            remote.prepare(packet).commit(packet)
            dav.weak = true
            assertTrue(runCatching { remote.prepare(left) }.isFailure)
            dav.weak = false
            dav.loseWrite = true
            assertTrue(runCatching { remote.prepare(left).commit(left) }.isFailure)
            dav.content = dav.content!!.copyOf(256)
            assertTrue(runCatching { remote.prepare(right) }.isFailure)
        }
    }

    @Test fun onlyExplicitHttpsDirectoriesAreAllowed() {
        for (url in listOf("http://example.com", "https://a:b@example.com", "https://example.com/?q", "https://example.com/#s"))
            assertTrue(runCatching { TimeExchange.connect(url,"","") }.isFailure)
    }
}
