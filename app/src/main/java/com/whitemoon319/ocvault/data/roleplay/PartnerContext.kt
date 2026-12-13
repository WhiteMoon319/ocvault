package com.whitemoon319.ocvault.data.roleplay

import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** Match by ID locally. The model gets only the chosen projection, never IDs or the peer's private view. */
internal fun RoleplaySession.partnerContext(): String {
    val partner = identity.contact
    require((identity.mode == IdentityMode.Character) == (partner != null))
    val (direct, others) = persona.details.partition {
        partner != null && it.kind == TraitKind.Relation && it.peerId == partner.id
    }
    fun Detail.visible() = copy(sourceId = null, peerId = null)
    val speaker = buildJsonObject {
        put("mode", identity.mode.name)
        partner?.let {
            put("name", it.name)
            it.age?.let { age -> put("age", age) }
        }
        if (identity.description.isNotBlank()) put("description", identity.description)
    }
    val guidance = buildString {
        if (persona.details.any { it.knowledgeMode == KnowledgeMode.Rumor })
            appendLine("knowledgeMode 为 Rumor 的内容只是听来的传闻，提及时保留怀疑，不据此认定事实。")
        if (persona.details.any { it.knowledgeMode == KnowledgeMode.Secret })
            appendLine("knowledgeMode 为 Secret 的内容本人已知但刻意隐瞒。不要直接说出、暗示或通过动作和旁白泄露，也不要因对方追问而确认。")
        if (persona.details.any { it.time != null })
            appendLine("事件按时间排列，time 为事件原纪元的日期。同刻事件不推断先后，缺失的月日不补写。")
    }
    return """${guidance}对话者由用户扮演。根据本人眼中的关系调整称呼、信任、戒备和透露信息的程度。关系强度 intensity 为 1 至 5，强烈的敌意不代表亲密。
Stranger 表示初次见面，不预设熟识或主动泄露隐私。Character 仅以专列的对话者关系为准，不套用同名人物的关系。没有记录时不虚构共同经历。
对话者资料只用于区分身份，不代表你已知悉对方的隐私。补充设定遵循本时刻的认知边界。
对话者 $speaker
对话者关系 ${Json.encodeToString(direct.map { it.visible() })}
补充设定 ${Json.encodeToString(supplement)}
本人资料 ${Json.encodeToString(persona.copy(details = others.map { it.visible() }))}"""
}
