package com.whitemoon319.ocvault.data.update

import com.whitemoon319.ocvault.data.net.OcApi
import kotlinx.coroutines.*
import kotlinx.serialization.json.Json
import okhttp3.*
import java.io.*
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

internal interface PublicFiles {
    suspend fun <T> read(url: String, receive: (InputStream, Long) -> T): T
}

/** Separate public client. No account headers, cookies, AI settings, sync retries or user-configured endpoints. */
internal class PublicHttp : PublicFiles {
    private val http = OkHttpClient.Builder().connectTimeout(8, TimeUnit.SECONDS).readTimeout(18, TimeUnit.SECONDS)
        .followSslRedirects(false).retryOnConnectionFailure(false).addNetworkInterceptor { chain ->
            val url = chain.request().url
            val allowed = url.host in setOf("github.com", "api.github.com", "release-assets.githubusercontent.com",
                "objects.githubusercontent.com", "github-releases.githubusercontent.com", OcApi.BASE.substringAfter("://"))
            verify(allowed && url.isHttps && url.port == 443, UpdateError.Network)
            chain.proceed(chain.request())
        }.build()

    override suspend fun <T> read(url: String, receive: (InputStream, Long) -> T): T = suspendCancellableCoroutine { cont ->
        val call = http.newCall(Request.Builder().url(url).header("User-Agent", "OCVault-updates").build())
        call.timeout().timeout(if (url.endsWith(".apk")) 600 else 25, TimeUnit.SECONDS)
        cont.invokeOnCancellation { call.cancel() }
        call.enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) = cont.resumeWith(Result.failure(e))
            override fun onResponse(call: Call, response: Response) {
                val result = runCatching {
                    response.use {
                        verify(it.code == 200, UpdateError.Network)
                        val body = checkNotNull(it.body)
                        receive(body.byteStream(), body.contentLength())
                    }
                }
                cont.resumeWith(result)
            }
        })
    }
}

private val githubJson = Json { ignoreUnknownKeys = true }
private const val MIRROR = "${OcApi.BASE}/oc/updates"
internal class UpdateClient(private val files: PublicFiles) {
    private suspend fun bytes(url: String, limit: Int = 65536) = files.read(url) { input, length ->
        verify(length <= limit, UpdateError.Manifest)
        val data = ByteArrayOutputStream()
        val buffer = ByteArray(8192)
        while (true) {
            val count = input.read(buffer)
            if (count < 0) break
            verify(count > 0 && data.size() + count <= limit, UpdateError.Manifest)
            data.write(buffer, 0, count)
        }
        data.toByteArray()
    }

    suspend fun latest(): Release {
        try { return parseManifest(bytes("$MIRROR/latest")) }
        catch (_: Exception) { currentCoroutineContext().ensureActive() }
        try {
            val data = bytes(GITHUB_FEED, 524288).decodeToString(throwOnInvalidSequence = true)
            val github = githubJson.decodeFromString<GithubRelease>(data)
            github.validateTag()
            return github.read(if (github.assets.any { it.name == "update.json" }) bytes(github.manifest) else byteArrayOf())
        } catch (e: IllegalArgumentException) { throw UpdateFailure(UpdateError.Manifest) }
    }

    /** Both sources must deliver the original offer, even if a newer release appears during the download. */
    suspend fun download(release: Release, dir: File, inspect: (File) -> Unit, progress: (Long, Boolean) -> Unit): File {
        release.checked()
        val job = currentCoroutineContext().job
        val ready = File(dir, "ready")
        verify(ready.isDirectory || ready.mkdirs(), UpdateError.Storage)
        val output = File(ready, "${release.sha256}.apk")
        for (fallback in listOf(false, true)) {
            job.ensureActive()
            val url = if (fallback) release.githubApk else "$MIRROR/${release.sha256}.apk"
            val part = try { File.createTempFile("incoming-", ".apk", dir) }
            catch (_: IOException) { throw UpdateFailure(UpdateError.Storage) }
            try {
                progress(0, fallback)
                val stream = try { part.outputStream() } catch (_: IOException) { throw UpdateFailure(UpdateError.Storage) }
                stream.use { out ->
                    files.read(url) { input, length ->
                        job.ensureActive()
                        verify(length < 0 || length == release.size, UpdateError.Size)
                        release.copyVerified(input, out) { job.ensureActive(); progress(it, fallback) }
                    }
                }
                job.ensureActive()
                inspect(part)
                job.ensureActive()
                verify(part.renameTo(output), UpdateError.Storage)
                return output
            } catch (e: IOException) {
                job.ensureActive()
                if (fallback || (e is UpdateFailure && e.reason != UpdateError.Network)) throw e
            } finally { part.delete() }
        }
        throw UpdateFailure(UpdateError.Network)
    }
}

internal fun Release.copyVerified(input: InputStream, output: OutputStream?, report: (Long) -> Unit) {
    val hash = MessageDigest.getInstance("SHA-256")
    val buffer = ByteArray(65536)
    var total = 0L
    while (true) {
        val count = input.read(buffer)
        if (count == -1) break
        total += count
        verify(count > 0 && total <= size, UpdateError.Size)
        hash.update(buffer, 0, count)
        try { output?.write(buffer, 0, count) } catch (_: IOException) { throw UpdateFailure(UpdateError.Storage) }
        report(total)
    }
    verify(total == size, UpdateError.Size)
    verify(hash.digest().hex() == sha256, UpdateError.Hash)
}
