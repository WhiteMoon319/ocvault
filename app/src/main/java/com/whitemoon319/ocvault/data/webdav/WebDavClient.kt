package com.whitemoon319.ocvault.data.webdav

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Credentials
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory
import java.io.StringReader
import java.util.concurrent.TimeUnit

/**
 * 一个远端条目的元信息（PROPFIND 的一条 response）。
 *
 * [etag] 是我们真正依赖的东西：它是服务端给这份文件的版本标记，
 * 任何一次写入都会变。用它替代自建后端那套 `serverSeq`。
 */
data class DavEntry(
    /** 相对于配置里的根目录的路径，如 `oc/oc/3f2a….json` */
    val path: String,
    val etag: String,
    val lastModified: Long,
    val size: Long,
    val isDirectory: Boolean,
)

/** WebDAV 操作失败。message 直接给人看，不塞 HTTP 细节 */
class DavException(val status: Int, message: String) : Exception(message) {
    val isUnauthorized: Boolean get() = status == 401 || status == 403
    val isNotFound: Boolean get() = status == 404
    /** 412 = If-Match 不匹配，说明文件被别人改过 */
    val isPreconditionFailed: Boolean get() = status == 412
    /** 409 = 父目录不存在 */
    val isConflictPath: Boolean get() = status == 409
}

/**
 * 最小可用的 WebDAV 客户端。
 *
 * ── 为什么不用现成库 ────────────────────────────────────────
 *
 * 只需要五个动作（PROPFIND / PUT / GET / MKCOL / DELETE），而常见的 WebDAV
 * 库会把「挂载成文件系统」那一整套（随机读写、锁、属性）都带进来。
 * 项目已经有 OkHttp，用 200 行换一个完全可控的实现，比引一个没人维护的库稳。
 *
 * ── 认证 ──────────────────────────────────────────────────
 *
 * 只做 Basic。绝大多数 WebDAV（Nextcloud、坚果云、群晖、Alist）都是 Basic
 * 或「用户名 + 应用密码」，Digest 现在基本见不到。真遇到了，报错里会明确
 * 说是 401，用户能看懂。
 */
class WebDavClient(
    /** 形如 `https://dav.example.com/dav/oc`，末尾斜杠可有可无 */
    baseUrl: String,
    private val username: String,
    private val password: String,
    private val maxResponseBytes: Int? = null,
) : DavFiles {
    private val root: String = baseUrl.trimEnd('/')

    private val client: OkHttpClient = OkHttpClient.Builder()
        /* WebDAV 服务器普遍慢：PROPFIND 一个大目录可能几秒 */
        .followRedirects(maxResponseBytes == null)
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .writeTimeout(60, TimeUnit.SECONDS)
        .build()

    private fun url(path: String): String =
        if (path.isEmpty()) root else "$root/${path.trimStart('/')}"

    private fun Request.Builder.auth(): Request.Builder = apply {
        if (username.isNotEmpty() || password.isNotEmpty()) {
            header("Authorization", Credentials.basic(username, password))
        }
    }

    /**
     * 列目录。Depth: 1 —— 只列一层，不递归。
     *
     * [path] 为空表示根本身。
     */
    override suspend fun list(path: String): List<DavEntry> = withContext(Dispatchers.IO) {
        val body = """<?xml version="1.0" encoding="utf-8"?>
            <d:propfind xmlns:d="DAV:">
              <d:prop>
                <d:getetag/>
                <d:getlastmodified/>
                <d:getcontentlength/>
                <d:resourcetype/>
              </d:prop>
            </d:propfind>""".trimIndent().toRequestBody(XML)

        val req = Request.Builder()
            .url(url(path))
            .method("PROPFIND", body)
            .header("Depth", "1")
            .auth()
            .build()

        client.newCall(req).execute().use { resp ->
            /*
             * 207 是 Multistatus，正常。有些服务器（如某些 Alist 版本）
             * 对空目录返回 200 + 空体，所以 200 也当成功处理。
             */
            if (resp.code != 207 && !resp.isSuccessful) throw toException(resp)
            parsePropfind(resp.body?.string().orEmpty(), path)
        }
    }

    /** 读文件；不存在返回 null */
    override suspend fun get(path: String): ByteArray? = getVersioned(path)?.first

    override suspend fun getVersioned(path: String): Pair<ByteArray, String?>? = withContext(Dispatchers.IO) {
        val req = Request.Builder().url(url(path)).get().auth().build()
        client.newCall(req).execute().use { resp ->
            when {
                resp.code == 404 -> null
                !resp.isSuccessful -> throw toException(resp)
                else -> resp.body?.let { body ->
                    if (maxResponseBytes != null && body.source().request(maxResponseBytes.toLong() + 1))
                        throw DavException(413, "The remote file exceeds the size limit")
                    body.bytes() to resp.header("ETag")
                }
            }
        }
    }

    /**
     * 写文件。
     *
     * [ifMatch] 非空时带 `If-Match`，服务端会在版本对不上时返回 412。
     * 这是我们对冲突的唯一防线：没有它就变成「后写覆盖先写」，
     * 两台设备同时改一个角色，先写的那份无声消失。
     *
     * [createOnly] 为 true 时用 `If-None-Match: *`，表示「只在文件不存在时创建」。
     * 新建记录走这条路，避免两台设备同时新建同 id 时互相覆盖。
     *
     * 返回服务端给的新 ETag（有些服务器不回 ETag，那就返回空串，
     * 调用方下次靠 PROPFIND 补）。
     */
    override suspend fun put(
        path: String,
        bytes: ByteArray,
        ifMatch: String?,
        createOnly: Boolean,
    ): String = withContext(Dispatchers.IO) {
        val req = Request.Builder()
            .url(url(path))
            .put(bytes.toRequestBody(JSON))
            .auth()
            .apply {
                when {
                    ifMatch != null -> header("If-Match", ifMatch)
                    createOnly -> header("If-None-Match", "*")
                }
            }
            .build()

        client.newCall(req).execute().use { resp ->
            if (resp.code == 412) {
                throw DavException(412, "云端这一份已被其他设备修改")
            }
            if (resp.code == 409) {
                /*
                 * 父目录不存在。WebDAV 的 PUT 不会自动建目录，
                 * 要显式 MKCOL。这里补一次再重试。
                 */
                mkcol(parentOf(path))
                val retry = req.newBuilder().build()
                client.newCall(retry).execute().use { r2 ->
                    if (!r2.isSuccessful) throw toException(r2)
                    return@withContext r2.header("ETag").orEmpty().trim('"')
                }
            }
            if (!resp.isSuccessful) throw toException(resp)
            resp.header("ETag").orEmpty().trim('"')
        }
    }

    /** 建目录（已存在不算错误 —— 多设备同时建目录是常态） */
    suspend fun mkcol(path: String): Unit = withContext(Dispatchers.IO) {
        if (path.isEmpty()) return@withContext
        /* 逐级创建：a/b/c 里 a 不存在时，直接 MKCOL a/b/c 会 409 */
        val parts = path.trim('/').split('/')
        for (i in parts.indices) {
            val p = parts.subList(0, i + 1).joinToString("/")
            val req = Request.Builder()
                .url(url(p))
                .method("MKCOL", ByteArray(0).toRequestBody(null))
                .auth()
                .build()
            client.newCall(req).execute().use { resp ->
                /* 405 = 已存在，正常；409 = 上一级还没建好，理论上不会走到 */
                if (!resp.isSuccessful && resp.code != 405) {
                    if (resp.code != 409) throw toException(resp)
                }
            }
        }
    }

    suspend fun delete(path: String): Unit = withContext(Dispatchers.IO) {
        val req = Request.Builder().url(url(path)).delete().auth().build()
        client.newCall(req).execute().use { resp ->
            /* 404 当成功：目标就是「它不存在」 */
            if (!resp.isSuccessful && resp.code != 404) throw toException(resp)
        }
    }

    private fun toException(resp: Response): DavException {
        val status = resp.code
        val msg = when {
            status == 401 || status == 403 -> "WebDAV 认证失败，检查用户名与应用密码"
            status == 404 -> "WebDAV 路径不存在：${root}"
            status == 405 -> "WebDAV 服务器不允许该操作"
            status == 507 -> "WebDAV 空间不足"
            status >= 500 -> "WebDAV 服务器错误（$status）"
            else -> "WebDAV 请求失败（$status）"
        }
        return DavException(status, msg)
    }

    private fun parentOf(path: String): String {
        val trimmed = path.trim('/')
        val idx = trimmed.lastIndexOf('/')
        return if (idx < 0) "" else trimmed.substring(0, idx)
    }

    /**
     * 解析 PROPFIND 的 207 响应。
     *
     * 用 XmlPullParser 而不是正则：命名空间前缀不固定（d:、D:、lp1:、无前缀
     * 都出现过），正则很容易在多级 href 上切错。
     *
     * 只取我们关心的四个属性，其余忽略 —— 未知属性不该让整次同步失败。
     */
    private fun parsePropfind(xml: String, listedPath: String): List<DavEntry> {
        if (xml.isBlank()) return emptyList()
        val out = ArrayList<DavEntry>()
        val parser = XmlPullParserFactory.newInstance().newPullParser().apply {
            setInput(StringReader(xml))
        }
        var href = ""
        var etag = ""
        var lastModified = ""
        var size = 0L
        var isDir = false
        var insideResponse = false

        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            val name = parser.name?.substringAfter(':')?.lowercase()
            when (event) {
                XmlPullParser.START_TAG -> when (name) {
                    "response" -> {
                        insideResponse = true
                        href = ""; etag = ""; lastModified = ""; size = 0L; isDir = false
                    }
                    "href" -> if (insideResponse) href = parser.nextText().orEmpty()
                    "getetag" -> if (insideResponse) etag = parser.nextText().orEmpty().trim('"')
                    "getlastmodified" -> if (insideResponse) lastModified = parser.nextText().orEmpty()
                    "getcontentlength" -> if (insideResponse) {
                        size = parser.nextText().orEmpty().toLongOrNull() ?: 0L
                    }
                    "collection" -> if (insideResponse) isDir = true
                }
                XmlPullParser.END_TAG -> if (name == "response") {
                    insideResponse = false
                    val rel = relPathOf(href)
                    /* 根目录自己也会出现在列表里，跳过 */
                    if (rel.isNotEmpty()) {
                        out.add(DavEntry(rel, etag, parseHttpDate(lastModified), size, isDir))
                    }
                }
            }
            event = parser.next()
        }
        return out
    }

    /**
     * 把服务器返回的 `href` 换算成相对根目录的路径。
     *
     * href 可能是绝对 URL（`https://host/dav/oc/a.json`）、也可能已经是
     * 相对路径（`/dav/oc/a.json`），还可能带 URL 编码（中文文件名）。
     */
    internal fun relPathOf(href: String): String {
        // Percent-decode each path segment once. A literal plus in a DAV path is not a space.
        fun segments(raw: String): List<String> = raw.trim('/').split('/').filter { it.isNotEmpty() }.map {
            java.net.URLDecoder.decode(it.replace("+", "%2B"), "UTF-8").also { part ->
                require(part != "." && part != ".." && '/' !in part && '\\' !in part)
            }
        }
        return try {
            val base = java.net.URI(root.replace(" ", "%20"))
            val link = java.net.URI(href.replace(" ", "%20"))
            if (link.isOpaque || link.rawAuthority != null && !base.rawAuthority.equals(link.rawAuthority, true)) return ""
            val prefix = segments(base.rawPath)
            val parts = segments(link.rawPath)
            when {
                parts.take(prefix.size) == prefix -> parts.drop(prefix.size).joinToString("/")
                link.isAbsolute || link.rawPath.startsWith('/') -> ""
                else -> parts.joinToString("/")
            }
        } catch (_: java.net.URISyntaxException) {
            ""
        } catch (_: IllegalArgumentException) {
            ""
        }
    }

    private fun parseHttpDate(s: String): Long {
        if (s.isBlank()) return 0L
        return runCatching {
            val fmt = java.text.SimpleDateFormat("EEE, dd MMM yyyy HH:mm:ss zzz", java.util.Locale.US)
            fmt.parse(s)?.time ?: 0L
        }.getOrDefault(0L)
    }

    private companion object {
        val JSON = "application/json; charset=utf-8".toMediaType()
        val XML = "application/xml; charset=utf-8".toMediaType()
    }
}
