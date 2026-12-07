package app.walkthrough.ai

import app.walkthrough.BuildConfig
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

object CloudConfig {
    val enabled: Boolean get() = BuildConfig.AI_CLOUD_ENABLED
    val consentId: String get() = "${BuildConfig.AI_BASE_URL}|${BuildConfig.AI_MODEL}"
    val destination: String get() = BuildConfig.AI_BASE_URL.toHttpUrlOrNull()?.host ?: "configured AI provider"

    fun backend(): ModelBackend? = if (enabled) OpenAiBackend(
        baseUrl = BuildConfig.AI_BASE_URL,
        modelName = BuildConfig.AI_MODEL,
        apiKey = BuildConfig.AI_API_KEY,
        responseFormat = BuildConfig.AI_RESPONSE_FORMAT,
        tokenParameter = BuildConfig.AI_TOKEN_PARAMETER,
    ) else null

    fun disclosure(photo: Boolean): String =
        "Send ${if (photo) "this photo and note" else "kept text and room names"} to $destination (${BuildConfig.AI_MODEL})?\n\n" +
            "Local AI couldn't finish. Client identity fields stay here.${if (photo) "" else " No photos are sent."}\n\n" +
            "Your provider may retain or review uploads. Unpaid Gemini may use them for training. " +
            "Only send data allowed by your consent and provider terms."
}
