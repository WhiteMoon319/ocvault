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
    return """对话者由用户扮演。根据本人眼中的关系调整称呼、信任、戒备和透露信息的程度。关系强度 intensity 为 1 至 5，强烈的敌意不代表亲密。
Stranger 表示初次见面，不预设熟识或主动泄露隐私。Character 仅以专列的对话者关系为准，不套用同名人物的关系。没有记录时不虚构共同经历。
对话者资料只用于区分身份，不代表你已知悉对方的隐私。补充设定遵循本时刻的认知边界。
对话者 $speaker
对话者关系 ${Json.encodeToString(direct.map { it.visible() })}
补充设定 ${Json.encodeToString(supplement)}
本人资料 ${Json.encodeToString(persona.copy(details = others.map { it.visible() }))}"""
}
