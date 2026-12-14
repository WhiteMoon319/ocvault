package com.whitemoon319.ocvault.data.ai

import com.whitemoon319.ocvault.data.net.ApiException
import com.whitemoon319.ocvault.data.net.awaitBody
import com.whitemoon319.ocvault.data.roleplay.TurnState
import kotlinx.coroutines.*
import okhttp3.*
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.*
import org.junit.Test
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

class RoleplayClientTest {
    private val post = Request.Builder().url("https://example.invalid/oc/ai/messages")
        .header("Idempotency-Key", "turn_001").header("Authorization", "Bearer test")
        .post("message".toRequestBody()).build()

    private fun response(request: Request, body: String, code: Int = 200) = Response.Builder()
        .request(request).protocol(Protocol.HTTP_1_1).code(code).message("test")
        .body(body.toResponseBody()).build()

    @Test fun stopWhileWaitingOnlyCancelsBuiltInJob() = runBlocking {
        for (custom in listOf(true, false)) {
            val started = CompletableDeferred<Unit>()
            val cancelled = CompletableDeferred<Request>()
            val release = CountDownLatch(1)
            val idle = CompletableDeferred<Unit>()
            val calls = ConcurrentLinkedQueue<String>()
            val client = OkHttpClient.Builder().addInterceptor { chain ->
                val request = chain.request()
                calls.add(request.method)
                if (request.method == "POST") {
                    started.complete(Unit)
                    release.await(5, TimeUnit.SECONDS)
                } else cancelled.complete(request)
                response(request, "")
            }.build()
            client.dispatcher.idleCallback = Runnable { idle.complete(Unit) }
            try {
                withTimeout(5000) {
                    val job = launch { RoleplayClient.stream(client, post, custom) { fail() } }
                    started.await()
                    job.cancelAndJoin()
                    release.countDown()
                    if (!custom) {
                        val request = cancelled.await()
                        assertEquals(post.url, request.url)
                        assertEquals("turn_001", request.header("Idempotency-Key"))
                        assertEquals(post.header("Authorization"), request.header("Authorization"))
                        assertEquals(0L, request.body?.contentLength())
                    }
                    idle.await()
                    assertEquals(if (custom) listOf("POST") else listOf("POST", "DELETE"), calls.toList())
                }
            } finally {
                release.countDown()
                client.dispatcher.executorService.shutdown()
            }
        }
    }

    @Test fun streamAndHttpFailureNeverRetryOrExposeErrorBodies() = runBlocking {
        var count = 0
        val client = OkHttpClient.Builder().addInterceptor { chain ->
            if (++count == 1) response(chain.request(),
                "data: {\"choices\":[{\"delta\":{\"content\":\"hi\"}}]}\n\ndata: [DONE]\n\n")
            else response(chain.request(), "private error", 402)
        }.build()
        try {
            val parts = mutableListOf<String>()
            val result = RoleplayClient.stream(client, post, true) { parts.add(it) }
            assertEquals(TurnState.Complete, result)
            val error = runCatching { RoleplayClient.stream(client, post, true) { parts.add(it) } }.exceptionOrNull()
            assertEquals(402, (error as ApiException).status)
            assertEquals(listOf("hi"), parts)
            assertEquals(2, count)
        } finally {
            client.dispatcher.executorService.shutdown()
        }
    }

    @Test fun stopPolishCancelsOnlyTheActiveHttpCall() = runBlocking {
        val entered = CompletableDeferred<Unit>()
        val release = CountDownLatch(1)
        val client = OkHttpClient.Builder().addInterceptor { chain ->
            entered.complete(Unit)
            release.await(5, TimeUnit.SECONDS)
            response(chain.request(), "body")
        }.build()
        val call = client.newCall(post)
        try {
            val work = launch { call.awaitBody { it.body!!.string() } }
            withTimeout(5000) { entered.await() }
            work.cancelAndJoin()
            assertTrue(call.isCanceled())
            release.countDown()
            assertEquals("body", client.newCall(post).awaitBody { it.body!!.string() })
        } finally {
            release.countDown()
            client.dispatcher.executorService.shutdown()
        }
    }

    @Test fun polishCannotReplaceAnArticleWithMalformedText() {
        fun parse(raw: String) = com.whitemoon319.ocvault.data.net.requirePolishText(
            kotlinx.serialization.json.Json.parseToJsonElement(raw))
        for (bad in listOf("null", "{}", "[]", "true", "123", "\"  \"")) {
            assertThrows(ApiException::class.java) { parse("""{"text":$bad}""") }
        }
        assertEquals(" complete ", parse("""{"text":" complete "}"""))
    }
}
