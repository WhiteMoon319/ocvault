package com.whitemoon319.ocvault.data.ai

import android.content.Context
import com.whitemoon319.ocvault.data.net.ApiException
import com.whitemoon319.ocvault.data.net.validateArchiveResponse
import com.whitemoon319.ocvault.data.net.FieldSuggestion
import com.whitemoon319.ocvault.data.net.LintIssue
import com.whitemoon319.ocvault.data.net.LintRequest
import com.whitemoon319.ocvault.data.net.LintResponse
import com.whitemoon319.ocvault.data.net.PolishRequest
import com.whitemoon319.ocvault.data.net.PolishResponse
import com.whitemoon319.ocvault.data.net.QuizQuestion
import com.whitemoon319.ocvault.data.net.QuizRequest
import com.whitemoon319.ocvault.data.net.QuizResponse
import com.whitemoon319.ocvault.data.net.StructureResponse
import com.whitemoon319.ocvault.data.net.awaitBody
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.concurrent.TimeUnit

/**
 * 直连 OpenAI 兼容接口（`POST /v1/chat/completions`）。
 *
 * 只用一个端点、一种报文 —— 市面上所有「OpenAI 兼容」的服务（官方、
 * DeepSeek、通义、各类中转）都是这个形状，差别只在 host 和模型名。
 *
 * ── 与后端版的差别 ────────────────────────────────────────────
 *
 * 后端版（`/oc/ai/…`）用的是 Anthropic messages 协议再包一层；这里用
 * OpenAI 的 chat/completions。结果校验的逻辑**完全相同**，因为校验守的是
 * 同一条底线：宁可少给用户几条，也不能把模型编出来的东西当档案事实。
 */
object OpenAiClient {

    private val JSON_MEDIA = "application/json; charset=utf-8".toMediaType()

    /**
     * 读超时给到 180 秒。
     *
     * 出题和校对都是「让模型先想一会儿」的任务，思考型模型在长档案上
     * 花两分钟是常态。默认的 10 秒会让这类请求全部超时，而用户会以为
     * 「填了 key 但根本用不了」。
     */
    private val http = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(180, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .build()

    private val json = Json { ignoreUnknownKeys = true }

    /* ─────────────────────── HTTP ─────────────────────── */

    internal fun chatPayload(
        model: String,
        system: String,
        user: String,
        maxTokens: Int?,
    ): JsonObject = buildJsonObject {
        put("model", model)
        if (maxTokens != null) put("max_tokens", maxTokens)
        put("stream", JsonPrimitive(false))
        putJsonArray("messages") {
            addJsonObject {
                put("role", "system")
                put("content", system)
            }
            addJsonObject {
                put("role", "user")
                put("content", user)
            }
        }
    }

    /** @return (content, truncated) */
    private suspend fun chat(
        ctx: Context,
        system: String,
        user: String,
        maxTokens: Int?,
        expected: AiConfig.State? = null,
    ): Pair<String, Boolean> = withContext(Dispatchers.IO) {
        val (st, key) = synchronized(AiConfig) {
            val current = AiConfig.state.value
            if (expected != null && current != expected)
                throw ApiException(409, "ai_config_changed", "AI 设置已变化，请重新确认")
            current to (AiConfig.apiKey(ctx) ?: throw ApiException(401, "no_key", "还没有填 API Key"))
        }

        val payload = chatPayload(st.model, system, user, maxTokens)

        val req = Request.Builder()
            .url(AiConfig.chatEndpoint(st.baseUrl))
            .header("Authorization", "Bearer $key")
            .header("Content-Type", "application/json")
            .post(payload.toString().toRequestBody(JSON_MEDIA))
            .build()

        val text = try {
            http.newCall(req).awaitBody { resp ->
                val body = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) throw mapError(resp.code, body)
                body
            }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: ApiException) {
            throw e
        } catch (e: Exception) {
            throw ApiException(
                503,
                "upstream_unavailable",
                "连不上 AI 服务（${e.javaClass.simpleName}）。检查地址、网络与代理设置",
            )
        }

        val root = runCatching { json.parseToJsonElement(text).jsonObject }.getOrNull()
            ?: throw ApiException(502, "bad_response", "AI 返回的不是合法 JSON")

        val choice = root["choices"]?.jsonArray?.firstOrNull()?.jsonObject
        val content = choice
            ?.get("message")?.jsonObject
            ?.get("content")?.jsonPrimitive?.content
            .orEmpty()

        val finish = choice?.get("finish_reason")?.jsonPrimitive?.content.orEmpty()
        content to (finish == "length")
    }

    /**
     * 把上游的错误翻译成 App 能显示的话。
     *
     * 这一步不能省：直接抛 401 原文，用户只看到一串英文；而这里能告诉他
     * 「key 无效」「余额不足」「太频繁」—— 三种情况的处理方式完全不同。
     */
    private fun mapError(status: Int, body: String): ApiException {
        val msg = runCatching {
            json.parseToJsonElement(body).jsonObject["error"]
                ?.jsonObject?.get("message")?.jsonPrimitive?.content
        }.getOrNull().orEmpty()

        return when {
            status == 401 -> ApiException(401, "invalid_api_key", "API Key 无效或已过期")
            status == 403 -> ApiException(403, "forbidden", "这个 Key 没有访问该模型的权限")
            status == 404 -> ApiException(404, "not_found", "接口地址不对（404）。检查 Base URL 是否该带 /v1")
            status == 429 -> ApiException(429, "rate_limited", "请求过于频繁或额度用完，稍后再试")
            status == 402 || msg.contains("insufficient", true) || msg.contains("余额") ->
                ApiException(402, "insufficient_balance", "账户余额不足")
            status >= 500 -> ApiException(503, "upstream_unavailable", "AI 服务暂时不可用")
            else -> ApiException(status, "upstream_error", msg.ifBlank { "AI 调用失败（$status）" })
        }
    }

    /**
     * 从模型输出里抠 JSON。
     *
     * 模型有三种常见走法：纯 JSON、```json 包裹、前后带一句废话。三种都要
     * 能处理 —— prompt 里写了「只输出 JSON」也不保证有效，与其报错让用户
     * 重试，不如尽力解析。
     */
    private fun extractJson(text: String): JsonObject? {
        val s = text.trim()
        if (s.isEmpty()) return null

        val fence = Regex("```(?:json)?\\s*([\\s\\S]*?)```", RegexOption.IGNORE_CASE)
            .find(s)?.groupValues?.getOrNull(1)?.trim()

        for (candidate in listOfNotNull(s, fence)) {
            runCatching { json.parseToJsonElement(candidate).jsonObject }.getOrNull()
                ?.let { return it }
            val start = candidate.indexOfFirst { it == '{' || it == '[' }
            if (start < 0) continue
            val open = candidate[start]
            val close = if (open == '{') '}' else ']'
            val end = candidate.lastIndexOf(close)
            if (end > start) {
                runCatching { json.parseToJsonElement(candidate.substring(start, end + 1)).jsonObject }
                    .getOrNull()?.let { return it }
            }
        }
        return null
    }

    private fun objects(parsed: JsonObject?, key: String): List<JsonObject> =
        runCatching { requireNotNull(parsed?.get(key)).jsonArray.map { it.jsonObject } }
            .getOrElse { throw ApiException(502, "ai_format", "AI 返回格式错误，无法读取 $key") }

    // 列表可以带截断提示展示。可用于替换原稿的全文必须完整。
    internal fun requireParsed(content: String, truncated: Boolean, requireComplete: Boolean = false): JsonObject? {
        val parsed = extractJson(content)
        if (truncated && (requireComplete || parsed == null)) {
            throw ApiException(
                502,
                "ai_truncated",
                "AI 输出被截断，请缩短内容或换一个模型。",
            )
        }
        return parsed
    }

    private fun str(obj: JsonObject?, key: String): String =
        runCatching { obj?.get(key)?.jsonPrimitive?.content }.getOrNull().orEmpty()

    private fun int(obj: JsonObject?, key: String): Int =
        runCatching { obj?.get(key)?.jsonPrimitive?.content?.toDoubleOrNull()?.toInt() }.getOrNull() ?: 0

    private fun dbl(obj: JsonObject?, key: String): Double =
        runCatching { obj?.get(key)?.jsonPrimitive?.content?.toDoubleOrNull() }.getOrNull() ?: 0.0

    /* ─────────────────────── 连通性测试 ─────────────────────── */

    /**
     * 探针：发一次最小的真实请求，确认地址、key、模型三者都对。
     *
     * 为什么不用 /models 之类的列表接口：很多中转站不实现它，或者实现了
     * 但不校验模型权限 —— 那样会出现「测试通过，实际调用 404」的情况。
     * 直接打 chat/completions 是唯一能同时验证三者的方式，代价也很小
     * （一句话、几个 token）。
     *
     * @return 模型的原样回复，用于让用户确认「对面真的是个模型」
     */
    suspend fun ping(ctx: Context): String {
        val (content, _) = chat(
            ctx = ctx,
            system = "You are a connectivity probe. Answer in one short word.",
            user = "Reply with exactly: ok",
            maxTokens = 16,
        )
        return content.trim()
    }

    /* ─────────────────────── 出题 ─────────────────────── */

    suspend fun quiz(ctx: Context, req: QuizRequest): QuizResponse {
        val count = req.count.coerceIn(1, 12)
        val relationLines = req.relations.map { r ->
            buildString {
                append("- ${r.from} → ${r.to}：${r.type}")
                if (r.note.isNotBlank()) append("（${r.note}）")
            }
        }
        val user = Prompts.quizUser(
            digest = req.digest,
            relationLines = relationLines,
            rules = req.rules,
            asked = req.asked.takeLast(40),
            count = count,
        )
        val budget = Prompts.budgetForQuestions(count)
        val (content, truncated) = chat(ctx, Prompts.QUIZ_SYSTEM, user, budget)
        val parsed = requireParsed(content, truncated)

        val list = objects(parsed, "questions")

        /*
         * anchor 校验：整个 AI 环节唯一必须硬卡的地方。
         * anchor 为空 = 模型在编，留着只会让作者以为「档案里有这个设定」。
         */
        val kept = mutableListOf<QuizQuestion>()
        for (q in list) {
            val text = str(q, "text").trim()
            val anchor = str(q, "anchor").trim()
            if (text.isEmpty() || anchor.isEmpty()) continue
            kept += QuizQuestion(
                text = text.take(300),
                scope = str(q, "scope").ifBlank { "OC" }.uppercase().take(16),
                targetOcId = str(q, "targetOcId").take(64).ifBlank { null },
                anchor = anchor.take(200),
                difficulty = int(q, "difficulty").coerceIn(1, 5),
            )
        }

        return QuizResponse(
            questions = kept.take(count),
            requested = count,
            dropped = (list.size - kept.size).coerceAtLeast(0),
            truncated = truncated,
        )
    }

    /* ─────────────────────── 拆字段 ─────────────────────── */

    suspend fun structure(ctx: Context, rawText: String): StructureResponse {
        val raw = rawText.trim()
        if (raw.isEmpty()) throw ApiException(400, "empty_text", "没有可整理的内容")
        if (raw.length > 8000) throw ApiException(413, "text_too_long", "一次最多 8000 字")

        val (content, truncated) =
            chat(ctx, Prompts.STRUCTURE_SYSTEM, Prompts.structureUser(raw), Prompts.OUT_TEXT)
        val parsed = requireParsed(content, truncated)

        val fields = objects(parsed, "fields")
            .map {
                FieldSuggestion(
                    name = str(it, "name").trim().take(40),
                    value = str(it, "value").trim().take(2000),
                    confidence = dbl(it, "confidence").coerceIn(0.0, 1.0),
                )
            }
            .filter { it.name.isNotEmpty() && it.value.isNotEmpty() }

        return StructureResponse(fields = fields, truncated = truncated)
    }

    /* ─────────────────────── 一致性挑刺 ─────────────────────── */

    suspend fun lint(ctx: Context, req: LintRequest, expected: AiConfig.State? = null): LintResponse {
        /*
         * 时间线模式：客户端把「这个人一生的变化」压好文本发上来。
         * 为什么不由这里拼：纪元是作者自定义的（公元 / 开元 / 第三纪元），
         * 年号换算只有上层知道。
         */
        val timeline = req.timeline.take(6000).takeIf { it.isNotBlank() }
        val byTimeline = req.mode == "timeline" && timeline != null

        val user = Prompts.lintUser(
            entry = req.entry,
            digest = req.digest,
            rules = req.rules,
            timeline = timeline,
        )
        val system = when {
            req.mode == "archive" -> Prompts.LINT_SYSTEM + "\n" + Prompts.ARCHIVE_GUIDE
            byTimeline -> Prompts.LINT_TIMELINE_SYSTEM
            else -> Prompts.LINT_SYSTEM
        }
        val (content, truncated) = chat(ctx, system, user, Prompts.OUT_TEXT, expected)
        val parsed = requireParsed(content, truncated)

        if (req.mode == "archive") validateArchiveResponse(parsed)
        val issues = objects(parsed, "issues")
            .map {
                val lvl = str(it, "level")
                LintIssue(
                    level = if (lvl in setOf("error", "warn", "info")) lvl else "info",
                    message = str(it, "message").trim().take(500),
                    evidence = str(it, "evidence").trim().take(300),
                )
            }
            .filter { it.message.isNotEmpty() }

        return LintResponse(issues = issues, truncated = truncated)
    }

    /* ─────────────────────── 校对 / 润色 ─────────────────────── */

    suspend fun polish(ctx: Context, req: PolishRequest): PolishResponse {
        val raw = req.text
        val mode = if (req.mode == "polish") "polish" else "proof"

        if (raw.trim().isEmpty()) throw ApiException(400, "empty_text", "正文是空的，没什么可看的")
        if (raw.length > Prompts.MAX_POLISH_CHARS) {
            /*
             * 不静默截断。截一半送去校对，回来比原文短一截，用户点「采用」
             * 就把后半篇删了 —— 这是最难事后发现的一类数据损坏。
             */
            throw ApiException(
                413,
                "text_too_long",
                "一次最多 ${Prompts.MAX_POLISH_CHARS} 字（这篇 ${raw.length} 字），请分段处理",
            )
        }

        val system = if (mode == "polish") Prompts.POLISH_SYSTEM else Prompts.PROOF_SYSTEM
        // 由用户选择的兼容服务决定输出上限，不发送 max_tokens 或 null 占位。
        val (content, truncated) = chat(ctx, system, Prompts.polishUser(raw), maxTokens = null)
        val parsed = requireParsed(content, truncated, requireComplete = true)

        val out = com.whitemoon319.ocvault.data.net.requirePolishText(parsed)
        return PolishResponse(
            text = out,
            mode = mode,
            chars = raw.length,
            truncated = truncated,
        )
    }
}
