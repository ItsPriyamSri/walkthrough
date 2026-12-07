package app.walkthrough

import app.walkthrough.ai.OpenAiBackend
import java.io.IOException
import kotlinx.serialization.json.*
import org.junit.Assert.*
import org.junit.Test

class OpenAiBackendTest {
    @Test fun visionRequestUsesPortableImageContent() {
        val request = Json.parseToJsonElement(OpenAiBackend.requestBody("vision-model", "describe", byteArrayOf(1, 2, 3), 512, "json_object", "max_tokens")).jsonObject
        assertEquals("vision-model", request["model"]!!.jsonPrimitive.content)
        val content = request["messages"]!!.jsonArray.single().jsonObject["content"]!!.jsonArray
        assertEquals("describe", content[0].jsonObject["text"]!!.jsonPrimitive.content)
        assertEquals("data:image/jpeg;base64,AQID", content[1].jsonObject["image_url"]!!.jsonObject["url"]!!.jsonPrimitive.content)
        assertEquals(512, request["max_tokens"]!!.jsonPrimitive.int)
        assertFalse(request["stream"]!!.jsonPrimitive.boolean)
    }

    @Test fun textOnlyRequestHasNoImageAndSupportsAlternateTokenField() {
        val request = Json.parseToJsonElement(OpenAiBackend.requestBody("text-model", "kept text", null, 2048, "none", "max_completion_tokens")).jsonObject
        assertFalse(request.containsKey("response_format"))
        assertFalse(request.containsKey("max_tokens"))
        assertEquals(2048, request["max_completion_tokens"]!!.jsonPrimitive.int)
        assertEquals(1, request["messages"]!!.jsonArray.single().jsonObject["content"]!!.jsonArray.size)
    }

    @Test fun decodesStringAndMultipartCompletions() {
        assertEquals("{}", OpenAiBackend.responseText("""{"choices":[{"finish_reason":"stop","message":{"content":"{}"}}]}"""))
        assertEquals("{}", OpenAiBackend.responseText("""{"choices":[{"message":{"content":[{"type":"text","text":"{}"}]}}]}"""))
    }

    @Test fun rejectsTruncatedBlockedEmptyAndRefusedResponses() {
        listOf(
            """{"choices":[{"finish_reason":"length","message":{"content":"{}"}}]}""",
            """{"choices":[{"finish_reason":"content_filter","message":{"content":"{}"}}]}""",
            """{"choices":[]}""",
            """{"choices":[{"message":{"refusal":"No","content":"{}"}}]}""",
            """{"choices":[{"message":{"content":null}}]}""",
        ).forEach { raw -> assertThrows(IOException::class.java) { OpenAiBackend.responseText(raw) } }
    }

    @Test fun rejectsUnknownCompatibilitySettings() {
        assertThrows(IllegalArgumentException::class.java) {
            OpenAiBackend.requestBody("model", "p", null, 32, "invalid", "max_tokens")
        }
        assertThrows(IllegalArgumentException::class.java) {
            OpenAiBackend.requestBody("model", "p", null, 32, "none", "invalid")
        }
    }
}
