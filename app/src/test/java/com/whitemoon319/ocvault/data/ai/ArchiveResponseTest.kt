package com.whitemoon319.ocvault.data.ai

import com.whitemoon319.ocvault.data.net.ApiException
import com.whitemoon319.ocvault.data.net.validateArchiveResponse
import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Test

class ArchiveResponseTest {
    @Test fun onlyExplicitArraysWithReadableMessagesAreAccepted() {
        for (raw in listOf("{}", """{"issues":null}""", """{"issues":{}}""",
            """{"issues":[null]}""", """{"issues":[{}]}""") +
            listOf("null", "123", "false", "[]", "{}", "\"  \"").map {
                """{"issues":[{"message":"ok"},{"message":$it}]}"""
            }) {
            val error = assertThrows(ApiException::class.java) {
                validateArchiveResponse(Json.parseToJsonElement(raw))
            }
            assertEquals("ai_format", error.code)
        }
    }

    @Test fun explicitEmptyAndValidResultsAreAccepted() {
        validateArchiveResponse(Json.parseToJsonElement("""{"issues":[]}"""))
        validateArchiveResponse(Json.parseToJsonElement("""{"issues":[{"message":"检查日期"}]}"""))
    }
}
