package com.whitemoon319.ocvault.data.ai

import com.whitemoon319.ocvault.data.roleplay.Dialogue
import com.whitemoon319.ocvault.data.roleplay.RoleplayPrompt
import com.whitemoon319.ocvault.data.roleplay.TurnState
import java.io.IOException
import kotlinx.serialization.json.*
import okio.BufferedSource

internal fun Dialogue.payload(customModel: String?) = buildJsonObject {
    put("model", customModel ?: "auto")
    put("stream", true)
    put("max_tokens", 2048)
    val instructions = if (tools == null) system else {
        put("tools", tools.dialogueSchemas(customModel != null, history))
        system + "\n通常直接以角色身份回应。缺少依据时可查阅已授权的本场资料，工具每种最多一次，须在同一轮提出。调用时不要输出前言。记忆提议未经作者确认，不视为已保存。"
    }
    if (customModel == null) put("system", instructions)
    putJsonArray("messages") {
        fun line(role: String, text: String) = addJsonObject {
            put("role", role)
            put("content", text)
        }
        if (customModel != null) line("system", instructions)
        history.forEach {
            line("user", it.input)
            line("assistant", it.reply)
        }
        line("user", input)
    }
}

private fun JsonObject.string(key: String) = (get(key) as? JsonPrimitive)?.takeIf { it.isString }?.content

internal class DialogueUsage {
    var input: Int? = null
        private set
    var output: Int? = null
        private set
    fun read(event: JsonObject) {
        val data = (event["usage"] ?: (event["message"] as? JsonObject)?.get("usage")) as? JsonObject ?: return
        fun count(name: String) = (data[name] as? JsonPrimitive)?.intOrNull?.takeIf { it >= 0 }
        input = count("prompt_tokens") ?: count("input_tokens") ?: input
        output = count("completion_tokens") ?: count("output_tokens") ?: output
    }
}

/** Consume SSE events, not TCP packets. Never expose thinking, tools or error bodies as dialogue. */
internal fun readDialogue(
    source: BufferedSource, custom: Boolean, calls: DialogueCalls? = null, usage: DialogueUsage? = null, append: (String) -> Unit,
): TurnState {
    var count = 0
    var visible = false
    var truncated = false
    var finished = false
    var toolStop = false
    var stopped = false
    fun tools(): DialogueCalls = calls?.takeUnless { stopped } ?: throw IOException("unexpected_tool")
    fun stop(reason: String?) {
        if (reason == null) return
        if (stopped) throw IOException("duplicate_finish")
        when (reason) {
            if (custom) "tool_calls" else "tool_use" -> toolStop = true
            if (custom) "length" else "max_tokens", "model_context_window_exceeded" -> truncated = true
            if (custom) "stop" else "end_turn", "stop_sequence" -> Unit
            else -> throw IOException("unexpected_finish")
        }
        stopped = true
    }
    fun text(delta: String?) {
        if (delta.isNullOrEmpty()) return
        count += delta.length
        if (count > RoleplayPrompt.MAX_REPLY) throw IOException("reply_limit")
        if (delta.isNotBlank()) visible = true
        append(delta)
    }
    fun event(data: String) {
        if (custom && data == "[DONE]") {
            finished = true
            return
        }
        val obj = Json.parseToJsonElement(data).jsonObject
        usage?.read(obj)
        if ("error" in obj) throw IOException("stream_error")
        if (custom) {
            val choices = obj.getValue("choices").jsonArray
            val choice = choices.firstOrNull()?.jsonObject ?: return
            val delta = choice["delta"] as? JsonObject
            val list = delta?.get("tool_calls")
            if (list != null && list != JsonNull && list.jsonArray.isNotEmpty()) tools().custom(list.jsonArray)
            text(delta?.string("content"))
            stop(choice.string("finish_reason"))
        } else when (obj.string("type")) {
            "content_block_start" -> {
                val block = obj.getValue("content_block").jsonObject
                if (block.string("type") == "tool_use") tools().start(obj, block)
                if (block.string("type") == "text") text(block.string("text"))
            }
            "content_block_delta" -> {
                val delta = obj.getValue("delta").jsonObject
                if (delta.string("type") == "input_json_delta") tools().delta(obj, delta)
                if (delta.string("type") == "text_delta") text(delta.string("text"))
            }
            "message_delta" -> stop(obj.getValue("delta").jsonObject.string("stop_reason"))
            "message_stop" -> finished = true
            "error" -> throw IOException("stream_error")
        }
    }

    val data = StringBuilder()
    while (!finished && !source.exhausted()) {
        val line = source.readUtf8LineStrict(256L * 1024)
        if (line.isEmpty() && data.isNotEmpty()) {
            event(data.toString().trim())
            data.clear()
        } else if (line.startsWith("data:")) {
            if (data.isNotEmpty()) data.append('\n')
            data.append(line.substring(5).removePrefix(" "))
            if (data.length > 256 * 1024) throw IOException("event_limit")
        }
    }
    if (!finished && data.isNotEmpty()) event(data.toString().trim())
    if (!finished || toolStop != (calls?.started == true) || (!toolStop && !visible))
        throw IOException("incomplete_stream")
    return if (truncated) TurnState.Truncated else TurnState.Complete
}
