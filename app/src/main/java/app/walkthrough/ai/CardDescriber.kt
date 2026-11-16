package app.walkthrough.ai

import android.graphics.Bitmap
import android.util.Log
import com.google.firebase.Firebase
import com.google.firebase.ai.OnDeviceConfig
import com.google.firebase.ai.InferenceMode
import com.google.firebase.ai.InferenceSource
import com.google.firebase.ai.type.GenerativeBackend
import com.google.firebase.ai.type.PublicPreviewAPI
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.content
import com.google.firebase.ai.ai
import kotlinx.coroutines.delay
import kotlinx.serialization.json.Json

/** Result of a card describe call. The path label always comes from the response. */
sealed interface DescribeResult {
    data class Success(
        val suggestion: CardSuggestion,
        val path: String,      // "ON_DEVICE" or "IN_CLOUD" — from response.inferenceSource
        val modelName: String,
    ) : DescribeResult

    data class Failure(val errorClass: String, val message: String) : DescribeResult
}

@OptIn(PublicPreviewAPI::class)
class CardDescriber {

    private val log = "Walkthrough/AI"

    private fun preferOnDeviceModel(modelName: String) = Firebase.ai(backend = GenerativeBackend.googleAI())
        .generativeModel(
            modelName = modelName,
            generationConfig = generationConfig { maxOutputTokens = 256 },
            onDeviceConfig = OnDeviceConfig(mode = InferenceMode.PREFER_ON_DEVICE, maxOutputTokens = 256),
        )

    private fun onlyInCloudModel(modelName: String) = Firebase.ai(backend = GenerativeBackend.googleAI())
        .generativeModel(
            modelName = modelName,
            generationConfig = generationConfig { maxOutputTokens = 256 },
            onDeviceConfig = OnDeviceConfig(mode = InferenceMode.ONLY_IN_CLOUD, maxOutputTokens = 256),
        )

    /** Entry point. Never throws; never blocks the camera flow. */
    suspend fun describe(bitmap: Bitmap, note: String?): DescribeResult {
        val modelName = CloudConfig.cloudModelName()
        val prompt = Prompts.cardPrompt(note)
        val content = com.google.firebase.ai.type.content {
            image(bitmap)
            text(prompt)
        }

        // Pass 1: PREFER_ON_DEVICE, up to 3 attempts with backoff on on-device BUSY.
        return runCatching {
            attemptWithBackoff {
                tryGenerateObject(preferOnDeviceModel(modelName), content, modelName)
            }
        }.getOrElse { e ->
            if (e is QuotaExceededException) {
                // Quota on the preferred path → fall through to cloud-only, once.
                runCatching {
                    tryGenerateObject(onlyInCloudModel(modelName), content, modelName)
                }.getOrElse { e2 -> failure(e2) }
            } else {
                failure(e)
            }
        }
    }

    private suspend fun attemptWithBackoff(
        block: suspend () -> DescribeResult,
    ): DescribeResult {
        var last: Exception? = null
        val delays = listOf(500L, 1500L, 3000L)
        repeat(3) { attempt ->
            try {
                return block()
            } catch (e: QuotaExceededException) {
                throw e // handled by caller (fall through to cloud)
            } catch (e: Exception) {
                last = e
                val busy = e.message?.contains("BUSY", ignoreCase = true) == true ||
                    e.javaClass.name.contains("Busy", ignoreCase = true)
                if (!busy || attempt == delays.lastIndex) throw e
                delay(delays[attempt])
            }
        }
        throw last ?: IllegalStateException("describe failed")
    }

    private suspend fun tryGenerateObject(
        model: com.google.firebase.ai.GenerativeModel,
        content: com.google.firebase.ai.type.Content,
        modelName: String,
    ): DescribeResult {
        try {
            val response = model.generateObject(CardSuggestion.firebaseAISchema(), content)
            val raw = runCatching { response.getObject() }.getOrNull()
                ?: throw IllegalStateException("generateObject returned no object")
            val scrubbed = ValueScrub.cleanSuggestion(raw)
            val path = inferenceSourceName(response.response.inferenceSource)
            return DescribeResult.Success(scrubbed, path, modelName)
        } catch (e: QuotaExceededException) {
            throw e
        } catch (e: Exception) {
            Log.w(log, "generateObject failed (${e.javaClass.simpleName}: ${e.message?.take(300)}), falling back to text decode")
            // Fallback: plain generateContent, scrub value keys, decode with unknown keys ignored.
            val textResponse = model.generateContent(content)
            val rawText = textResponse.text
                ?: throw IllegalStateException("empty response body")
            val scrubbedJson = ValueScrub.scrubJsonText(rawText)
            val decoded = Json { ignoreUnknownKeys = true }
                .decodeFromString(CardSuggestion.serializer(), scrubbedJson)
            val path = inferenceSourceName(textResponse.inferenceSource)
            return DescribeResult.Success(ValueScrub.cleanSuggestion(decoded), path, modelName)
        }
    }

    private fun inferenceSourceName(source: InferenceSource?): String = when (source) {
        InferenceSource.ON_DEVICE -> "ON_DEVICE"
        InferenceSource.IN_CLOUD -> "IN_CLOUD"
        else -> "IN_CLOUD"
    }

    private fun failure(e: Throwable): DescribeResult {
        // Log class and message only — never the prompt, image, or card text.
        Log.w(log, "describe failed: ${e.javaClass.simpleName}: ${e.message?.take(300)}")
        return DescribeResult.Failure(e.javaClass.simpleName, e.message?.take(200).orEmpty())
    }
}
