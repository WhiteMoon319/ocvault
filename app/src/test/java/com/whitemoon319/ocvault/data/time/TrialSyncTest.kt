package com.whitemoon319.ocvault.data.time

import com.sun.net.httpserver.HttpServer
import com.whitemoon319.ocvault.data.webdav.DavException
import com.whitemoon319.ocvault.data.webdav.WebDavClient
import java.net.InetSocketAddress
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class TrialSyncTest {
    private val initial = Treaty.initial()
    private val first = initial.fork("南行", Treaty.defaultCut)
    private val east = Outcome("向东。", false, false, false)
    private val west = Outcome("向西。", false, true, true)

    internal class FileServer(path: String = TrialSync.path) : AutoCloseable {
        private val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        @Volatile var content: ByteArray? = null
        @Volatile var weak = false
        @Volatile var loseWrite = false
        val writes = AtomicInteger()
        init {
            server.createContext("/$path") { request ->
                request.use {
                    val old = content
                    val tag = "\"v${writes.get()}\""
                    if (it.requestMethod == "PUT") {
                        val bytes = it.requestBody.readBytes()
                        val matches = if (old == null) it.requestHeaders.getFirst("If-None-Match") == "*"
                            else it.requestHeaders.getFirst("If-Match") == tag
                        if (!matches) it.sendResponseHeaders(412, -1) else {
                            if (!loseWrite) content = bytes
                            writes.incrementAndGet()
                            it.sendResponseHeaders(201, -1)
                        }
                    } else if (old == null) it.sendResponseHeaders(404, -1) else {
                        it.responseHeaders.add("ETag", if (weak) "W/$tag" else tag)
                        it.sendResponseHeaders(200, old.size.toLong())
                        it.responseBody.write(old)
                    }
                }
            }
            server.start()
        }
        fun client() = TrialSync(WebDavClient("http://127.0.0.1:${server.address.port}", "", "", TrialArchive.limit))
        fun exchange() = TimeExchange(WebDavClient("http://127.0.0.1:${server.address.port}", "", "", TimeArchive.limit))
        override fun close() = server.stop(0)
    }

    @Test fun twoClientsCreateDownloadEditSeparateLinesAndReadBack() = runBlocking<Unit> {
        FileServer().use { file ->
            val a = file.client()
            val b = file.client()
            val plan = a.preview(first)
            assertEquals(0, file.writes.get())
            assertEquals(first, plan.confirm())
            val other = b.preview(initial).confirm()
            assertEquals(first, other)
            val left = first.write(first.main, east)
            val right = other.write(other.tracks.last(), west)
            a.preview(left).confirm()
            val merged = b.preview(right).confirm()
            assertEquals(east, merged.main.ending)
            assertEquals(west, merged.tracks.last().ending)
            assertEquals(merged, a.preview(left).confirm())
            assertEquals(merged, file.client().preview(initial).confirm())
            assertEquals(3, file.writes.get())
        }
    }

    @Test fun staleEtagAndDivergencePreserveBothCandidates() = runBlocking<Unit> {
        FileServer().use { file ->
            val client = file.client()
            client.preview(first).confirm()
            val left = first.write(first.main, east)
            val right = first.write(first.main, west)
            val stale = client.preview(right)
            client.preview(left).confirm()
            val failure = runCatching { stale.confirm() }.exceptionOrNull()
            assertEquals(412, (failure as DavException).status)
            assertTrue(runCatching { client.preview(right) }.exceptionOrNull() is TrialConflict)
            assertEquals(left, TrialArchive.decode(file.content!!))
            assertEquals(west, right.main.ending)
        }
    }

    @Test fun brokenServerOrIncompleteArchiveNeverReportsSuccess() = runBlocking<Unit> {
        FileServer().use { file ->
            val client = file.client()
            file.loseWrite = true
            assertTrue(runCatching { client.preview(first).confirm() }.exceptionOrNull() is TrialConflict)
            file.content = TrialArchive.encode(first)
            file.weak = true
            assertTrue(runCatching { client.preview(first) }.isFailure)
            file.weak = false
            file.content = file.content!!.copyOf(64)
            assertTrue(runCatching { client.preview(initial) }.isFailure)
            file.content = ByteArray(TrialArchive.limit + 1)
            assertEquals(413, (runCatching { client.preview(initial) }.exceptionOrNull() as DavException).status)
            assertEquals(1, file.writes.get())
        }
    }

    @Test fun addressMustBeAnHttpsFolderWithoutEmbeddedSecrets() {
        for (url in listOf("", "http://example.org", "https://user:pass@example.org", "https://example.org/?key=abcd"))
            assertThrows(IllegalArgumentException::class.java) { TrialSync.connect(url, "", "") }
    }
}
