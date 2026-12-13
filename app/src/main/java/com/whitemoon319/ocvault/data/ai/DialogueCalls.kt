package com.whitemoon319.ocvault.data.ai

import com.whitemoon319.ocvault.data.roleplay.*
import java.io.IOException
import kotlinx.serialization.json.*

private const val SEARCH = "search_memory"
private const val PROPOSE = "propose_memory"

internal fun DialogueTools.dialogueSchemas(custom: Boolean, history: List<RoleplayTurn>) = buildJsonArray {
    fun tool(name: String, description: String, vararg properties: String) {
        val schema = buildJsonObject {
            put("name", name)
            put("description", description)
            putJsonObject(if (custom) "parameters" else "input_schema") {
                put("type", "object")
                put("additionalProperties", false)
                putJsonArray("required") { properties.forEach { add(it) } }
                putJsonObject("properties") {
                    for (key in properties) putJsonObject(key) {
                        put("type", "string")
                        when (key) {
                            "category" -> putJsonArray("enum") { MemoryField.entries.forEach { add(it.name) } }
                            "query" -> put("maxLength", 64)
                            "text" -> put("maxLength", 400)
                        }
                    }
                }
            }
        }
        if (!custom) add(schema) else addJsonObject {
            put("type", "function")
            put("function", schema)
        }
    }
    if (canSearch(history)) tool(SEARCH, "确需回忆上下文之外的旧事时，提供一个简短的原文关键词，查找本场更早的完整对话。每轮至多一次。", "query")
    if (memory) tool(PROPOSE, "仅在值得长期记住时提议一条短记忆，保留说话者，不臆测，不重复已有内容。recap 为经过，pinned 为约定，attitude 为态度变化。需作者确认，每轮至多一次。", "category", "text")
    for (kind in available) tool(kind.wire, when (kind) {
        SliceTool.Knowledge -> "按一个关键词核对本人此刻所知、主观判断或传闻。保留不确定性。"
        SliceTool.Relations -> "按姓名或关键词查本人此刻对某人的看法，涉及对话者时优先查其姓名。"
        SliceTool.World -> "按地名或关键词查询此刻的世界背景。背景不代表本人知道。"
    }, "query")
}

private fun invalid(): Nothing = throw IOException("invalid_dialogue_call")

/** Collect independent interleaved slots. No tool is executed until the entire stream is validated. */
internal class DialogueCalls {
    private class Slot(var name: String = "", var args: String = "")
    private val slots = mutableMapOf<Int, Slot>()
    val started get() = slots.isNotEmpty()
    private fun JsonObject.index() = (get("index") as? JsonPrimitive)?.intOrNull?.takeIf { it >= 0 } ?: invalid()
    private fun JsonObject.str(key: String) = (get(key) as? JsonPrimitive)?.takeIf { it.isString }?.content ?: invalid()

    private fun add(index: Int, name: String, args: String, initial: Boolean? = null) {
        if (initial != null && initial == (index in slots)) invalid()
        val slot = slots.getOrPut(index) { Slot() }
        if (slots.size > 2 + SliceTool.entries.size || slot.name.length + name.length > 32 || slot.args.length + args.length > 4096) invalid()
        slot.name += name
        slot.args += args
    }

    fun custom(calls: JsonArray) {
        for (item in calls) {
            val call = item.jsonObject
            if ("type" in call && call.str("type") != "function") invalid()
            val fn = call["function"]?.jsonObject ?: invalid()
            add(call.index(), if ("name" in fn) fn.str("name") else "",
                if ("arguments" in fn) fn.str("arguments") else "")
        }
    }

    fun start(event: JsonObject, block: JsonObject) {
        val initial = block["input"]?.jsonObject?.takeUnless { it.isEmpty() }
        add(event.index(), block.str("name"), initial?.toString().orEmpty(), true)
    }

    fun delta(event: JsonObject, delta: JsonObject) =
        add(event.index(), "", delta.str("partial_json"), false)

    fun validated(): ToolRequests {
        if (!started) invalid()
        var query: String? = null
        var proposal: MemoryProposal? = null
        val lookups = mutableMapOf<SliceTool, String>()
        for (slot in slots.values) {
            val obj = Json.parseToJsonElement(slot.args).jsonObject
            fun value(key: String, max: Int) = obj.str(key).takeIf {
                it.isNotBlank() && it.length <= max && it.none { c -> c.isISOControl() && c != '\n' }
            }?.trim() ?: invalid()
            when (slot.name) {
                SEARCH -> {
                    if (query != null || obj.keys != setOf("query")) invalid()
                    query = value("query", 64)
                }
                PROPOSE -> {
                    if (proposal != null || obj.keys != setOf("category", "text")) invalid()
                    proposal = MemoryProposal(MemoryField.valueOf(value("category", 16)), value("text", 400))
                }
                else -> {
                    val tool = SliceTool.entries.singleOrNull { it.wire == slot.name } ?: invalid()
                    if (tool in lookups || obj.keys != setOf("query")) invalid()
                    lookups[tool] = value("query", 64)
                }
            }
        }
        return ToolRequests(query, proposal, lookups)
    }
}
