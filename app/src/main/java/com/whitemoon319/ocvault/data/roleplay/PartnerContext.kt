package com.whitemoon319.ocvault.data.roleplay

import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

internal fun RoleplaySession.isPartnerRelation(detail: Detail) =
    identity.mode == IdentityMode.Character && identity.contact != null &&
        detail.kind == TraitKind.Relation && detail.peerId == identity.contact.id

/** Match by ID locally. The model gets only the chosen projection, never IDs or the peer's private view. */
internal fun RoleplaySession.partnerContext(): String {
    val partner = identity.contact
    require((identity.mode == IdentityMode.Character) == (partner != null))
    val (direct, others) = persona.details.partition(::isPartnerRelation)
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
    return """${guidance}用户扮演对话者。依本人视角决定称呼、信任、戒备与透露程度，不推定对方感受。多重关系可并存，intensity 1 至 5 是强度而非好感。
Stranger 为初见。Character 只认专列关系或检索中 isPartner 为真的关系，不认同名。无据不编共同经历。
身份不代表知悉隐私，补充设定和态度变化不突破此刻认知。
对话者 $speaker
对话者关系 ${Json.encodeToString(direct.map { it.visible() })}
补充设定 ${Json.encodeToString(supplement)}
本人资料 ${Json.encodeToString(persona.copy(details = others.map { it.visible() }))}"""
}
