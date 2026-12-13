package com.whitemoon319.ocvault.data.ai

import com.whitemoon319.ocvault.OcApp
import com.whitemoon319.ocvault.data.net.ApiException
import com.whitemoon319.ocvault.data.net.OcApi
import com.whitemoon319.ocvault.data.roleplay.Dialogue
import com.whitemoon319.ocvault.data.roleplay.TurnState
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.*
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody

internal object RoleplayClient {
    private val http = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS).readTimeout(180, TimeUnit.SECONDS)
        .callTimeout(240, TimeUnit.SECONDS).retryOnConnectionFailure(false)
        .followRedirects(false).build()

    suspend fun send(
        app: OcApp, expected: AiConfig.State, account: String?, turnId: String,
        dialogue: Dialogue, append: (String) -> Unit,
    ): TurnState {
        val custom = expected.useOwnKey
        val url = if (custom) AiConfig.chatEndpoint(expected.baseUrl) else OcApi.BASE + "/oc/ai/messages"
        val body = dialogue.payload(expected.model.takeIf { custom }).toString()
        val request = Request.Builder().url(url)
        val session = app.auth.current()
        val token = synchronized(AiConfig) {
            if (AiConfig.state.value != expected) null
            else if (custom) AiConfig.apiKey(app)?.takeIf { expected.hasApiKey && it.isNotBlank() }
            else session?.takeIf { it.userId == account && it.isAlive() && !it.mock }?.token
        } ?: throw ApiException(409, "provider_changed", "")
        if (!custom) request.header("Idempotency-Key", turnId)
        val call = http.newCall(request.header("Authorization", "Bearer $token")
            .header("Accept", "text/event-stream")
            .post(body.toRequestBody("application/json; charset=utf-8".toMediaType())).build())
        return suspendCancellableCoroutine { cont ->
            cont.invokeOnCancellation { call.cancel() }
            call.enqueue(object : Callback {
                override fun onFailure(call: Call, e: IOException) = cont.resumeWithException(e)

                override fun onResponse(call: Call, response: Response) {
                    val result = try {
                        response.use {
                            if (!it.isSuccessful) throw ApiException(it.code, "chat_http", "")
                            val stream = it.body?.source() ?: throw IOException("empty")
                            readDialogue(stream, custom) { part -> if (cont.isActive) append(part) }
                        }
                    } catch (e: Exception) {
                        cont.resumeWithException(e)
                        return
                    }
                    cont.resume(result)
                }
            })
        }
    }
}
