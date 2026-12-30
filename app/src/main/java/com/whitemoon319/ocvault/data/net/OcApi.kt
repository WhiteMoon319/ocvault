package com.whitemoon319.ocvault.data.net

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.PrimitiveSerialDescriptor
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonDecoder
import kotlinx.serialization.json.JsonPrimitive
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.concurrent.TimeUnit

/* ═════════════════════════════════════════════════════════════════════════
 * 后端接口
 *
 * 服务在 creat.whitemoon319.top，nginx 把根路径整个反代到 127.0.0.1:18102，
 * 所以接口路径就是 /oc/auth/login 这种，**没有** /api 前缀。
 *
 * 实测（2026-12-06）：
 *   GET  /health        → 200 {ok, service, version, time}
 *   POST /oc/auth/login → 401 {"error":"bad_credentials","message":"用户名或密码不正确"}
 *   GET  /oc/me         → 401 {"error":"unauthorized","message":"请先登录"}
 *
 * 错误体统一是 {error, message}，所以下面只用 ErrorBody 一种解析。
 * ═════════════════════════════════════════════════════════════════════════ */

@Serializable
data class UserDto(
    /**
     * ds-account 的用户 id 是**自增整数**（`"id":1`），不是字符串。
     *
     * 一开始这里写的是 `String`，结果登录直接失败：
     *   Unexpected JSON token at offset 281: Expected quotation mark '"',
     *   but had '1' instead at path: $.user.id
     * kotlinx.serialization 是严格类型，一个字段类型不符整条响应都解不出来。
     *
     * 用 [FlexibleString] 而不是直接改成 `Long`：这个字段我们只当字符串用
     * （存进 Session、做 key），哪天服务端换成 UUID 也不会再炸一次。
     */
    @Serializable(with = FlexibleString::class)
    val id: String = "",
    val username: String = "",
    val displayName: String = "",
    val role: String = "",
    val app: String = "oc",
    val enabled: Boolean = true,
    val dailyTokenQuota: Long? = null,
    val rpmLimit: Int? = null,
)

/**
 * 数字或字符串都能读成 String。
 *
 * 只用于「同一个字段服务端可能给 1 也可能给 "1"」这种历史包袱，
 * 不要拿它当默认写法 —— 类型模糊的 DTO 会让调用方永远不知道拿到的是什么。
 */
object FlexibleString : KSerializer<String> {
    override val descriptor: SerialDescriptor =
        PrimitiveSerialDescriptor("FlexibleString", PrimitiveKind.STRING)

    override fun deserialize(decoder: Decoder): String {
        val input = decoder as? JsonDecoder ?: return decoder.decodeString()
        return when (val element = input.decodeJsonElement()) {
            is JsonPrimitive -> element.content
            else -> element.toString()
        }
    }

    override fun serialize(encoder: Encoder, value: String) {
        encoder.encodeString(value)
    }
}

@Serializable
private data class LoginRequest(val username: String, val password: String)

@Serializable
data class LoginResponse(
    val token: String = "",
    /**
     * 后端从 ds-account 原样透传，**单位不保证**。
     * 老数据可能是秒（约 1.7e9），新数据可能是毫秒。归一在 HttpAuthProvider 里做。
     */
    val expiresAt: Long = 0,
    val user: UserDto = UserDto(),
)

@Serializable
data class BalanceDto(
    val yuan: Double = 0.0,
    val micro: Long = 0,
    val text: String = "",
)

@Serializable
data class MeResponse(
    val user: UserDto = UserDto(),
    /** 余额查不到时后端降级成 null，不能因为这个把整页打不开 */
    val balance: BalanceDto? = null,
    val aiEnabled: Boolean = true,
)

@Serializable
private data class ErrorBody(val error: String = "", val message: String = "")

/* ═══════════════════════════ AI（M2） ═══════════════════════════ */

/**
 * 出题请求。
 *
 * [digest] 必须是**扁平的「字段名 → 字段值」**——服务端直接
 * `Object.entries()` 摊成 `名字: 值` 的行。所以客户端构造就是
 * `oc.fields.associate { it.name to it.value }`，不要嵌套对象。
 *
 * [asked] 服务端只取最后 40 条用来「别问重复的」，多传没用。
 */
@Serializable
data class QuizRequest(
    val count: Int = 7,
    val digest: Map<String, String> = emptyMap(),
    val relations: List<QuizRelation> = emptyList(),
    val rules: List<String> = emptyList(),
    val asked: List<String> = emptyList(),
    val model: String? = null,
)

@Serializable
data class QuizRelation(
    val from: String = "",
    val to: String = "",
    val type: String = "",
    val note: String = "",
)

/**
 * 一道题。
 *
 * [anchor] 是服务端唯一硬卡的字段：模型必须给出「档案里真实存在的片段」
 * （格式 `字段名:值`）。anchor 为空的题会被服务端直接丢掉，并计入
 * [QuizResponse.dropped] —— 因为留着只会让作者以为「档案里真有这个设定」。
 */
@Serializable
data class QuizQuestion(
    val text: String = "",
    val scope: String = "OC",
    val targetOcId: String? = null,
    val anchor: String = "",
    val difficulty: Int = 3,
)

@Serializable
data class QuizResponse(
    @Serializable(with = QuizListSerializer::class)
    val questions: List<QuizQuestion> = emptyList(),
    val requested: Int = 0,
    /** 被服务端丢掉的题数（缺 anchor 或空文本）。>0 说明模型在编。 */
    val dropped: Int = 0,
    /** true = 输出被 maxTokens 截断，题目可能不完整 */
    val truncated: Boolean = false,
)

/** 结构化回填：把随手写的一段话拆成档案字段 */
@Serializable
data class StructureRequest(val rawText: String, val model: String? = null)

@Serializable
data class FieldSuggestion(
    val name: String = "",
    val value: String = "",
    /** 0-1，服务端要求模型自评；含糊内容给低分 */
    val confidence: Double = 0.0,
)

@Serializable
data class StructureResponse(
    val fields: List<FieldSuggestion> = emptyList(),
    val truncated: Boolean = false,
)

/**
 * AI 挑刺。
 *
 * [entry] 是「本次要挑的条目」，[digest] 是「全档的其他内容」，
 * **两个都必须是扁平的 `名字 → 值`**。服务端的 buildDigestText 只认这一种
 * 形状，塞嵌套结构进去会被拍平成 "[object Object]" 再喂给模型。
 *
 * [rules] 是不可违背的设定（比如「这个世界没有魔法」），挑刺时会优先用它
 * 判断矛盾。可以留空。
 */
@Serializable
data class LintRequest(
    val entry: Map<String, String> = emptyMap(),
    val digest: Map<String, String> = emptyMap(),
    val rules: List<String> = emptyList(),
    val model: String? = null,
    /**
     * `moment` = 查某一刻是否自洽；`timeline` = 查整条时间线是否说得通。
     *
     * 服务端按这个切 prompt。默认 moment，老客户端不发也能照旧工作。
     */
    val mode: String = "moment",
    /** 时间线文本（客户端用 `TimelineMath.timelineDigest` 生成）。只有 timeline 模式才填 */
    val timeline: String = "",
)

@Serializable
data class LintIssue(
    /** error / warn / info。服务端已白名单过，但客户端仍按「未知→info」处理 */
    val level: String = "info",
    val message: String = "",
    /**
     * 模型引用的原文片段。
     *
     * **空字符串表示它没给出依据** —— 这种提示可信度低，UI 上不该和
     * 带依据的同等对待。
     */
    val evidence: String = "",
)

internal fun validateArchiveResponse(result: JsonElement?) {
    val issues = (result as? JsonObject)?.get("issues") as? JsonArray
    if (issues == null || issues.any { issue ->
            val message = (issue as? JsonObject)?.get("message") as? JsonPrimitive
            message?.isString != true || message.content.isBlank()
        }) throw ApiException(502, "ai_format", "无法读取全资料检查结果")
}

@Serializable
data class LintResponse(
    val issues: List<LintIssue> = emptyList(),
    /** true = 输出被 maxTokens 截断，问题列表可能不完整 */
    val truncated: Boolean = false,
)

/* ─────────────────── 文章校对 / 润色 ─────────────────── */

/**
 * 请 AI 校对或润色一段正文。
 *
 * [mode] 是两件不同的事，不是一个任务的强度档位：
 * - `proof`：只改错别字、病句、标点。模型的改动直接可验证，改多了就是错。
 * - `polish`：让表达更顺。主观成分大，靠 prompt 里那条「不夺走作者的笔」压着。
 */
@Serializable
data class PolishRequest(
    val text: String,
    val mode: String = "proof",
    val model: String? = null,
)

/**
 * 校对结果。
 *
 * [text] 是**改好的全文**，不是 diff。客户端必须让用户看着它决定是否采用 ——
 * 直接覆盖正文等于让模型替作者签字。
 *
 * 这里**没有**「改动列表」字段，是刻意的：第一版让模型自报 `notes`，
 * 结果它摘片段时裁字、漏报、每次数目都不一样，用户拿去原文里搜根本对不上。
 * 改动由客户端拿 [text] 和原文自己 diff（见 `ui/text/TextDiff.kt`），
 * 确定性、可验证，还能算出「其余 N 句一字未动」。
 */
internal fun requirePolishText(result: JsonElement?): String {
    val text = (result as? JsonObject)?.get("text") as? JsonPrimitive
    if (text?.isString != true || text.content.isBlank()) {
        throw ApiException(502, "ai_empty", "模型没给正文，稍后重试或缩短一点再试")
    }
    return text.content
}

@Serializable
data class PolishResponse(
    val text: String = "",
    val mode: String = "proof",
    /** 原文长度，用来在 UI 上显示「N 字 → M 字」 */
    val chars: Int = 0,
    val truncated: Boolean = false,
)

/**
 * 接口错误。
 *
 * [status] 是 HTTP 码，[code] 是后端给的机器可读错误码（bad_credentials 等）。
 * 上层靠 [isUnauthorized] 判断「要不要清 token 踢回登录页」——
 * 注意服务不可达时**不能**当成 401，那会把用户莫名其妙踢下线。
 */
class ApiException(
    val status: Int,
    val code: String,
    override val message: String,
) : Exception(message) {
    val isUnauthorized: Boolean get() = status == 401 && code !in setOf("invalid_api_key", "no_key")
}

@Serializable
internal class Renewal(
    val token: String, val userId: String, val expiresAt: Long,
    val refreshToken: String, val refreshExpiresAt: Long,
)

object OcApi {
    internal var auth: com.whitemoon319.ocvault.data.auth.HttpAuthProvider? = null


    /** 换域名只改这一行 */
    const val BASE = "https://creat.whitemoon319.top"

    private val JSON_MEDIA = "application/json; charset=utf-8".toMediaType()

    private val json = Json {
        ignoreUnknownKeys = true
        coerceInputValues = true
        explicitNulls = false
    }

    private val http = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        /*
         * readTimeout 给到 180 秒。
         *
         * 实测：/oc/ai/quiz 出 2 道题 10.65 秒，/oc/ai/structure 拆 250 字 14.4 秒。
         * 但这是**思考型**模型，耗时随输入长度非线性增长 —— 1448 字的人物小传
         * 跑过 60 秒是常事，20 秒更是必撞。
         *
         * 这里必须比服务端的 OC_AI_TIMEOUT_MS（170 秒）更长。如果客户端先断，
         * 用户看到的是 OkHttp 抛出的裸 "timeout"：既不知道是内容太多、模型卡住
         * 还是网络抖动，也不知道这次调用其实已经计过费。让服务端先超时，
         * 它能把 ai_truncated / upstream_unavailable 这类具体原因带回来。
         */
        .readTimeout(180, TimeUnit.SECONDS)
        .writeTimeout(20, TimeUnit.SECONDS)
        .build()

    /**
     * 发一个请求并把响应读成字符串。
     *
     * 非 2xx 一律抛 [ApiException]，**包括 4xx 和 5xx**。上层不需要自己判
     * 状态码，只用接异常 —— 少一次 forgot-to-check。
     */
    private suspend fun exec(req: Request): String = withContext(Dispatchers.IO) {
        val provider = auth
        val original = req.header("Authorization")?.removePrefix("Bearer ")
        fun send(request: Request): String {
            val call = http.newCall(request)
            if (request.url.encodedPath.startsWith("/oc/auth/")) call.timeout().timeout(12, TimeUnit.SECONDS)
            return call.execute().use(::readResponse)
        }
        if (provider == null || original == null || req.url.encodedPath.startsWith("/oc/auth/")) {
            return@withContext send(req)
        }
        fun authorized(token: String) = req.newBuilder().header("Authorization", "Bearer $token").build()
        val actual = provider.access(original).token
        try {
            send(authorized(actual))
        } catch (e: ApiException) {
            if (e.status != 401 || e.code != "unauthorized") throw e
            val fresh = provider.access(actual, rejected = true).token
            // Never replay a write or paid generation automatically.
            if (req.method != "GET") throw e
            send(authorized(fresh))
        }
    }

    private fun readResponse(resp: okhttp3.Response): String {
        val text = try {
            resp.body?.string().orEmpty()
        } catch (e: Exception) {
            ""
        }
        if (!resp.isSuccessful) {
            val err = runCatching { json.decodeFromString(ErrorBody.serializer(), text) }.getOrNull()
            throw ApiException(
                status = resp.code,
                code = err?.error?.ifBlank { null } ?: "http_${resp.code}",
                message = err?.message?.ifBlank { null } ?: "请求失败（HTTP ${resp.code}）",
            )
        }
        return text
    }

    private fun authBuilder(path: String, token: String?) =
        Request.Builder()
            .url(BASE + path)
            .apply { if (!token.isNullOrBlank()) header("Authorization", "Bearer $token") }

    /* ───────────────────────── 登录 ───────────────────────── */

    suspend fun login(username: String, password: String): LoginResponse {
        val body = json.encodeToString(
            LoginRequest.serializer(),
            LoginRequest(username.trim(), password),
        )
        val text = exec(
            Request.Builder()
                .url(BASE + "/oc/auth/login")
                .post(body.toRequestBody(JSON_MEDIA))
                .build()
        )
        return json.decodeFromString(LoginResponse.serializer(), text)
    }

    internal suspend fun refresh(credential: String, nonce: String): Renewal {
        val body = JsonObject(mapOf("nonce" to JsonPrimitive(nonce))).toString()
        val text = exec(authBuilder("/oc/auth/refresh", credential)
            .post(body.toRequestBody(JSON_MEDIA)).build())
        return json.decodeFromString(Renewal.serializer(), text)
    }

    internal suspend fun logout(credential: String, nonce: String) {
        val text = exec(authBuilder("/oc/auth/logout", credential)
            .apply { if (nonce.isNotBlank()) header("X-OC-Nonce", nonce) }
            .post("{}".toRequestBody(JSON_MEDIA)).build())
        check((json.parseToJsonElement(text) as? JsonObject)?.get("ok") == JsonPrimitive(true))
    }

    /* ───────────────────────── 我 ───────────────────────── */

    suspend fun me(token: String): MeResponse {
        val text = exec(authBuilder("/oc/me", token).get().build())
        return json.decodeFromString(MeResponse.serializer(), text)
    }

    /* ───────────────────────── AI ───────────────────────── */

    /**
     * AI 出题。
     *
     * 注意 [QuizResponse.dropped]：>0 说明模型给出了没有 anchor 依据的题、
     * 被服务端丢掉了。UI 应该把这件事**说出来**，而不是悄悄少几道题 ——
     * 作者有权知道这次的题里有多少是编的。
     */
    suspend fun quiz(token: String, req: QuizRequest): QuizResponse {
        val body = json.encodeToString(QuizRequest.serializer(), req)
        val text = exec(
            authBuilder("/oc/ai/quiz", token)
                .post(body.toRequestBody(JSON_MEDIA))
                .build()
        )
        return json.decodeFromString(QuizResponse.serializer(), text)
    }

    /**
     * 结构化回填：一段随手写的文本 → 若干档案字段。
     *
     * 服务端限制单次 8000 字，超了回 413 `text_too_long`。
     * 不让它截断静默通过 —— 截断会丢掉后半段，作者会以为都记进去了。
     */
    suspend fun structure(token: String, rawText: String): StructureResponse {
        val body = json.encodeToString(
            StructureRequest.serializer(),
            StructureRequest(rawText = rawText),
        )
        val text = exec(
            authBuilder("/oc/ai/structure", token)
                .post(body.toRequestBody(JSON_MEDIA))
                .build()
        )
        return json.decodeFromString(StructureResponse.serializer(), text)
    }

    /**
     * AI 挑刺：拿当前条目 + 全档摘要找自相矛盾的地方。
     *
     * 这个接口比 quiz 慢（模型要通读两遍），且**不一定有问题**——
     * 返回空列表是正常结果，不代表失败。
     */
    suspend fun lint(token: String, req: LintRequest): LintResponse {
        val body = json.encodeToString(LintRequest.serializer(), req)
        val text = exec(
            authBuilder("/oc/ai/lint", token)
                .post(body.toRequestBody(JSON_MEDIA))
                .build()
        )
        if (req.mode == "archive") {
            val result = json.parseToJsonElement(text)
            validateArchiveResponse(result)
            return json.decodeFromJsonElement(LintResponse.serializer(), result)
        }
        return json.decodeFromString(LintResponse.serializer(), text)
    }

    /**
     * 文章校对 / 润色。
     *
     * 返回的是**改好的全文**。调用方拿到之后不要直接覆盖正文 ——
     * 这是一次「建议」，采用与否必须由作者点。
     *
     * 服务端单次上限 4000 字，超了回 413 `text_too_long`。不让它静默截断：
     * 半个段落送进去、回来比原文短，用户点「采用」就把后半篇删了。
     */
    suspend fun polish(token: String, req: PolishRequest): PolishResponse {
        val body = json.encodeToString(PolishRequest.serializer(), req)
        val text = http.newCall(
            authBuilder("/oc/ai/polish", token)
                .post(body.toRequestBody(JSON_MEDIA))
                .build()
        ).awaitBody(::readResponse)
        val result = json.parseToJsonElement(text)
        requirePolishText(result)
        return json.decodeFromJsonElement(PolishResponse.serializer(), result)
    }

    /* ───────────────────────── 同步（M3） ───────────────────────── */

    suspend fun syncStat(token: String): SyncStatResponse {
        val text = exec(authBuilder("/oc/sync/stat", token).get().build())
        return json.decodeFromString(SyncStatResponse.serializer(), text)
    }

    /**
     * 拉取增量。
     *
     * [since] 是上次拿到的最大的 serverSeq。服务端按 seq 升序返回，
     * 保证游标单调 —— 按 updated_at 排会在同一秒内乱序，游标推进会漏记录。
     */
    suspend fun syncPull(token: String, since: Long, limit: Int = 200): SyncPullResponse {
        val text = exec(
            authBuilder("/oc/sync/pull?since=$since&limit=$limit", token).get().build()
        )
        return json.decodeFromString(SyncPullResponse.serializer(), text)
    }

    /**
     * 推送一批操作。
     *
     * 服务端在一个事务里处理整批：不能逐条提交，否则重试时会出现
     * 「前 3 条成功、第 4 条失败」，客户端拿到的 results 只覆盖一半，
     * 状态就乱了。
     *
     * 单次上限 200 条（超了 413 too_many_ops），调用方负责分批。
     */
    suspend fun syncPush(token: String, req: SyncPushRequest): SyncPushResponse {
        val body = json.encodeToString(SyncPushRequest.serializer(), req)
        val text = exec(
            authBuilder("/oc/sync/push", token)
                .post(body.toRequestBody(JSON_MEDIA))
                .build()
        )
        return json.decodeFromString(SyncPushResponse.serializer(), text)
    }

    /* ───────────────────────── 崩溃上报 ───────────────────────── */

    /**
     * 上报一条崩溃。
     *
     * 这个函数**不抛异常**，返回是否送达。
     *
     * 理由：它是在「上次启动崩了，这次启动试着补交」的路径上被调用的。那条路径
     * 本身已经很脆弱（进程刚起来、可能没有网络、可能 token 已过期），如果这里
     * 再抛异常，调用方要么得再包一层 runCatching，要么就变成「补交失败顺手把
     * 启动流程弄崩」—— 那就成笑话了。失败就留着文件，下次启动再试。
     */
    suspend fun reportCrash(token: String, report: CrashReportDto): Boolean = runCatching {
        val body = json.encodeToString(CrashReportDto.serializer(), report)
        exec(
            authBuilder("/oc/log/crash", token)
                .post(body.toRequestBody(JSON_MEDIA))
                .build()
        )
        true
    }.getOrDefault(false)
}

/**
 * 崩溃上报体。
 *
 * [stack] 是整段堆栈（已被调用方截断到 16k）。不用 `Throwable` 直接序列化——
 * 那个对象带着异常链、suppressed、cause 的引用图，在线程已死的情况下碰它很危险，
 * 而且体积不可控。
 *
 * [android] / [device] 只收系统版本与机型，**不收** IMEI、序列号、账号。
 * 判断一条崩溃时真正有用的是「Android 14 上的三星机」，其余都是多余的隐私。
 */
@Serializable
data class CrashReportDto(
    val app: String = "",
    val version: String = "",
    val android: String = "",
    val device: String = "",
    val thread: String = "",
    val message: String = "",
    val stack: String = "",
    val at: Long = 0,
)