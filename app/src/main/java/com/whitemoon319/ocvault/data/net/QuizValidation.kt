package com.whitemoon319.ocvault.data.net

import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.*
import kotlin.math.roundToInt

/** Some older endpoints and custom models return decimal or non-numeric difficulties. */
internal fun quizQuestions(rows: JsonArray): List<QuizQuestion> = rows.mapNotNull { entry ->
    val row = entry as? JsonObject ?: return@mapNotNull null
    fun field(name: String) = (row[name] as? JsonPrimitive)?.takeIf { it.isString }?.content?.trim().orEmpty()
    val text = field("text")
    val anchor = field("anchor")
    if (text.isBlank() || anchor.isBlank() || anchor.length > 200) return@mapNotNull null
    val level = (row["difficulty"] as? JsonPrimitive)?.doubleOrNull?.takeIf { it.isFinite() }
    QuizQuestion(text.take(300), field("scope").ifBlank { "OC" }.uppercase().take(16),
        field("targetOcId").take(64).ifBlank { null }, anchor, level?.coerceIn(1.0, 5.0)?.roundToInt() ?: 3)
}

internal object QuizListSerializer : JsonTransformingSerializer<List<QuizQuestion>>(ListSerializer(QuizQuestion.serializer())) {
    override fun transformDeserialize(element: JsonElement): JsonElement =
        JsonArray(quizQuestions(element.jsonArray).map { Json.encodeToJsonElement(QuizQuestion.serializer(), it) })
}

/** Verify the exact field label, including the disambiguating name, and a contiguous value fragment. */
internal fun QuizResponse.verifiedAgainst(request: QuizRequest): QuizResponse {
    fun String.clean() = replace('：', ':').filterNot(Char::isWhitespace)
    val rules = request.rules.map { it.clean() }
    val sources = buildList {
        request.digest.forEach { (key, value) -> add(key.clean() to value.clean()) }
        request.relations.forEach { r ->
            val note = if (r.note.isBlank()) "" else "（${r.note}）"
            add("${r.from}→${r.to}".clean() to (r.type + note).clean())
        }
        rules.filter { ':' in it }.forEach { add(it.substringBefore(':') to it.substringAfter(':')) }
    }
    val verified = questions.filter { question ->
        val quote = question.anchor.clean()
        quote.isNotEmpty() && (quote in rules || sources.any { (key, value) ->
            key.isNotEmpty() && quote.startsWith("$key:") && quote.length > key.length + 1 &&
                quote.substring(key.length + 1) in value
        })
    }
    return copy(questions = verified, dropped = dropped + questions.size - verified.size)
}
