package com.whitemoon319.ocvault.data.sync

import com.sun.net.httpserver.HttpServer
import com.whitemoon319.ocvault.data.db.ItemEntity
import com.whitemoon319.ocvault.data.model.*
import com.whitemoon319.ocvault.data.webdav.*
import java.io.ByteArrayOutputStream
import java.net.InetSocketAddress
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Test

class WorldDavTest {
    // Use the real Android HTTP client for MKCOL, GET and conditional PUT. JVM supplies directory
    // entries because Android's XmlPullParser is a stub in local unit tests.
    @Test fun twoClientsTransferAFileAcrossTheByteBoundary() = runBlocking {
        val server = HttpServer.create(InetSocketAddress("127.0.0.1",0),0)
        val objects = ConcurrentHashMap<String,Pair<ByteArray,String>>()
        val dirs = ConcurrentHashMap.newKeySet<String>()
        server.createContext("/") { req ->
            req.use {
                val path = it.requestURI.path.removePrefix("/")
                val old = objects[path]
                when (it.requestMethod) {
                    "GET" -> if (old == null) it.sendResponseHeaders(404,-1) else {
                        it.responseHeaders.add("ETag",old.second)
                        it.sendResponseHeaders(200,old.first.size.toLong())
                        it.responseBody.write(old.first)
                    }
                    "MKCOL" -> { dirs.add(path); it.sendResponseHeaders(201,-1) }
                    "PUT" -> {
                        val content = it.requestBody.readBytes()
                        val precondition = if (old == null) it.requestHeaders.getFirst("If-None-Match") == "*"
                            else it.requestHeaders.getFirst("If-Match") == old.second
                        if (path.substringBefore('/') !in dirs) it.sendResponseHeaders(409,-1)
                        else if (!precondition) it.sendResponseHeaders(412,-1)
                        else {
                            val tag = "\"" + WorldFile.hash(content) + "\""
                            objects[path] = content to tag
                            it.responseHeaders.add("ETag",tag)
                            it.sendResponseHeaders(201,-1)
                        }
                    }
                    else -> it.sendResponseHeaders(405,-1)
                }
            }
        }
        server.start()
        try {
            fun device(): WebDavTransport {
                val client = WebDavClient("http://127.0.0.1:${server.address.port}","","")
                val files = object : DavFiles by client {
                    override suspend fun list(path: String) = objects.filterKeys { it.startsWith("$path/") }
                        .map { (name,p) -> DavEntry(name,p.second.trim('"'),1L,p.first.size.toLong(),false) }
                }
                val tags = mutableMapOf<String,String>()
                return WebDavTransport(files,{ tags[it].orEmpty() },{ k,v -> tags[k]=v })
            }
            val writer = device()
            val reader = device()
            val bytes = ByteArray(WorldFile.BLOCK*17+5) { (it*7).toByte() }
            val file = WorldFile.stage("project_1","world_001","world_002","test.bin",bytes.inputStream(),ByteArrayOutputStream())
            val codec = Json { encodeDefaults=true }
            val parts = mutableListOf<ItemEntity>()
            file.split(bytes.inputStream()) { parts += ItemEntity("local",it.id,"worldPart",payload=codec.encodeToString(it)) }
            val row = ItemEntity("local",file.id,"worldFile",payload=codec.encodeToString(file))
            assertTrue(writer.push("a",(parts+row).map { it.toSyncOp(null) }).results.all { it.status == "ok" })
            val first = reader.pull(0,200)
            assertTrue(first.hasMore)
            reader.confirmPull()
            val second = reader.pull(first.serverSeq,200)
            reader.confirmPull()
            assertFalse(second.hasMore)
            val all = (first.changes+second.changes).associateBy { it.id }
            val manifest = codec.decodeFromString<WorldFile>(all.getValue(file.id).payload.toString())
            val out = ByteArrayOutputStream()
            assertTrue(manifest.verify(out) { id -> codec.decodeFromString<WorldPart>(all.getValue(id).payload.toString()) })
            assertArrayEquals(bytes,out.toByteArray())
            assertTrue(reader.pull(1,200).changes.isEmpty())
            assertEquals("ok",writer.push("a", listOf(row.copy(deleted=true,rev=1).toSyncOp(null))).results.single().status)
            assertTrue(reader.pull(1,200).changes.single().deleted)
        } finally { server.stop(0) }
    }
}
