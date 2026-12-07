package app.walkthrough.ai

import java.io.IOException
import java.util.Base64
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.Call
import okhttp3.Callback
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response

class CloudHttpException(val status: Int) : IOException("AI provider returned HTTP $status")

class OpenAiBackend(
    private val baseUrl: String,
    override val modelName: String,
    private val apiKey: String,
    private val responseFormat: String = "json_object",
    private val tokenParameter: String = "max_tokens",
    private val client: OkHttpClient = defaultClient,
) : ModelBackend {
    override suspend fun generate(prompt: String, image: ByteArray?, maxTokens: Int, workfile: WorkfileDraft?): String {
        val endpoint = baseUrl.trimEnd('/').plus("/chat/completions").toHttpUrl()
        require(endpoint.isHttps && endpoint.username.isEmpty() && endpoint.password.isEmpty() && endpoint.query == null && endpoint.fragment == null) {
            "AI_BASE_URL must be an HTTPS base URL without credentials, query or fragment"
        }
        require(modelName.isNotBlank()) { "AI_MODEL is required" }
        val request = Request.Builder().url(endpoint)
            .post(requestBody(modelName, prompt, image, maxTokens, responseFormat, tokenParameter)
                .toRequestBody("application/json".toMediaType()))
            .apply { if (apiKey.isNotBlank()) header("Authorization", "Bearer $apiKey") }
            .build()
        val raw = suspendCancellableCoroutine { continuation ->
            val call = client.newCall(request)
            continuation.invokeOnCancellation { call.cancel() }
            call.enqueue(object : Callback {
                override fun onFailure(call: Call, e: IOException) {
                    if (continuation.isActive) continuation.resumeWithException(e)
                }

                override fun onResponse(call: Call, response: Response) {
                    try {
                        val text = response.use {
                            if (!it.isSuccessful) throw CloudHttpException(it.code)
                            val source = it.body?.source() ?: throw IOException("Empty AI response")
                            source.request(MAX_RESPONSE_BYTES + 1)
                            if (source.buffer.size > MAX_RESPONSE_BYTES) throw IOException("AI response is too large")
                            source.readUtf8()
                        }
                        if (continuation.isActive) continuation.resume(text)
                    } catch (e: Exception) {
                        if (continuation.isActive) continuation.resumeWithException(e)
                    }
                }
            })
        }
        return responseText(raw)
    }

    companion object {
        private const val MAX_RESPONSE_BYTES = 1024L * 1024L
        private val defaultClient = OkHttpClient.Builder()
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(120, TimeUnit.SECONDS)
            .callTimeout(150, TimeUnit.SECONDS)
            .followRedirects(false)
            .followSslRedirects(false)
            .build()

        internal fun requestBody(
            model: String, prompt: String, image: ByteArray?, maxTokens: Int,
            responseFormat: String, tokenParameter: String,
        ): String {
            require(responseFormat in setOf("json_object", "none")) { "Unsupported AI_RESPONSE_FORMAT" }
            require(tokenParameter in setOf("max_tokens", "max_completion_tokens")) { "Unsupported AI_TOKEN_PARAMETER" }
            return buildJsonObject {
                put("model", model)
                put("stream", false)
                put(tokenParameter, maxTokens)
                if (responseFormat != "none") put("response_format", buildJsonObject { put("type", responseFormat) })
                put("messages", buildJsonArray {
                    add(buildJsonObject {
                        put("role", "user")
                        put("content", buildJsonArray {
                            add(buildJsonObject { put("type", "text"); put("text", prompt) })
                            if (image != null) add(buildJsonObject {
                                put("type", "image_url")
                                put("image_url", buildJsonObject {
                                    put("url", "data:image/jpeg;base64,${Base64.getEncoder().encodeToString(image)}")
                                })
                            })
                        })
                    })
                })
            }.toString()
        }

        internal fun responseText(raw: String): String {
            val choice = Json.parseToJsonElement(raw).jsonObject["choices"]?.jsonArray?.firstOrNull()?.jsonObject
                ?: throw IOException("No AI completion")
            val finish = choice["finish_reason"]?.jsonPrimitive?.contentOrNull
            if (finish != null && finish != "stop") throw IOException("AI completion was not finished")
            val message = choice["message"]?.jsonObject ?: throw IOException("No AI message")
            if (message["refusal"]?.jsonPrimitive?.contentOrNull?.isNotBlank() == true) throw IOException("AI request declined")
            val content = message["content"]
            val text = when (content) {
                is JsonPrimitive -> content.contentOrNull
                is JsonArray -> content.mapNotNull { part ->
                    val obj = part as? JsonObject
                    if (obj?.get("type")?.jsonPrimitive?.contentOrNull == "text") obj["text"]?.jsonPrimitive?.contentOrNull else null
                }.joinToString("")
                else -> null
            }
            return text?.takeIf { it.isNotBlank() } ?: throw IOException("Empty AI completion")
        }
    }
}
