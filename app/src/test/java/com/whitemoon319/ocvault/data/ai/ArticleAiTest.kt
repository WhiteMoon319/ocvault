package com.whitemoon319.ocvault.data.ai

import com.whitemoon319.ocvault.data.net.ApiException
import com.whitemoon319.ocvault.data.net.requirePolishText
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.*
import org.junit.Test

class ArticleAiTest {
    @Test fun articleRequestsLetTheProviderChooseTheOutputLimit() {
        val user = Prompts.polishUser("@甲\n" + "文".repeat(3997))
        for (system in listOf(Prompts.PROOF_SYSTEM, Prompts.POLISH_SYSTEM)) {
            val payload = OpenAiClient.chatPayload("model", system, user, maxTokens = null)
            assertFalse("max_tokens" in payload)
            assertFalse("max_completion_tokens" in payload)
            val messages = payload.getValue("messages").jsonArray
            assertEquals(JsonPrimitive(system), messages[0].jsonObject["content"])
            assertEquals(JsonPrimitive(user), messages[1].jsonObject["content"])
        }
        val probe = OpenAiClient.chatPayload("model", "system", "ping", maxTokens = 16)
        assertEquals(JsonPrimitive(16), probe["max_tokens"])
    }

    @Test fun partialArticlesAreRejectedEvenWhenTheJsonIsValid() {
        for (content in listOf("", "{\"text\":", """{"text":"只有开头"}""")) {
            val error = assertThrows(ApiException::class.java) {
                OpenAiClient.requireParsed(content, truncated = true, requireComplete = true)
            }
            assertEquals("ai_truncated", error.code)
            assertFalse(error.message.orEmpty().contains("8000"))
        }
        assertNotNull(OpenAiClient.requireParsed("""{"issues":[]}""", truncated = true))
        val full = OpenAiClient.requireParsed("""{"text":"　　甲。\n乙。\n"}""", truncated = false, requireComplete = true)
        assertEquals("　　甲。\n乙。\n", requirePolishText(full))
    }
}
