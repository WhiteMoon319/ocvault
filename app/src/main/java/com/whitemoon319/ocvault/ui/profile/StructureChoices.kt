package com.whitemoon319.ocvault.ui.profile

import com.whitemoon319.ocvault.data.model.OcField
import com.whitemoon319.ocvault.data.net.FieldSuggestion
import java.security.MessageDigest
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

internal data class StructureChoice(
    val suggestion: FieldSuggestion, val target: OcField?, val ordinal: Int = 0,
) {
    // Restore only the exact target, original value and suggestion that the user saw.
    val key = MessageDigest.getInstance("SHA-256")
        .digest(Json.encodeToString(listOf(target?.id, target?.name, target?.value,
            suggestion.name, suggestion.value)).toByteArray()).contentToString()
    val selectedByDefault get() = ordinal == 0 && target?.value.isNullOrBlank()
}

internal fun structureChoices(fields: List<OcField>, suggestions: List<FieldSuggestion>): List<StructureChoice> {
    val byName = fields.groupBy { it.name }
    return suggestions.distinctBy { it.name }.flatMap { suggestion ->
        val matches = byName[suggestion.name].orEmpty()
        if (matches.isEmpty()) listOf(StructureChoice(suggestion, null))
        else matches.mapIndexed { index, field ->
            StructureChoice(suggestion, field, if (matches.size > 1) index + 1 else 0)
        }
    }
}

internal fun applyStructure(fields: List<OcField>, choices: List<StructureChoice>): List<OcField> {
    val updates = choices.filter { it.target != null }.associateBy { it.target!!.id }
    val filled = fields.map { field ->
        val choice = updates[field.id]?.takeIf { it.target == field }
        if (choice == null) field else field.copy(value = choice.suggestion.value)
    }
    val known = fields.mapTo(hashSetOf()) { it.name }
    return filled + choices.filter { it.target == null && known.add(it.suggestion.name) }
        .map { OcField(name = it.suggestion.name, value = it.suggestion.value) }
}
