package app.walkthrough.ai

import android.graphics.Bitmap
import java.io.ByteArrayOutputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

sealed interface DescribeResult {
    data class Success(val suggestion: CardSuggestion, val path: String, val modelName: String) : DescribeResult
    data object NeedsConsent : DescribeResult
    data class Failure(val errorClass: String, val message: String) : DescribeResult
}

class CardDescriber(private val router: ModelRouter) {
    suspend fun describe(
        bitmap: Bitmap,
        note: String?,
        cloudAllowed: Boolean = false,
        cloudOnly: Boolean = false,
    ): DescribeResult {
        val jpeg = withContext(Dispatchers.Default) {
            ByteArrayOutputStream().use { output ->
                check(bitmap.compress(Bitmap.CompressFormat.JPEG, 85, output))
                output.toByteArray()
            }
        }
        return when (val result = router.generate(Prompts.cardPrompt(note), jpeg, 512, cloudAllowed, cloudOnly, decode = DecodeOutput::card)) {
            is ModelResult.Success -> DescribeResult.Success(result.value, result.path, result.modelName)
            is ModelResult.NeedsConsent -> DescribeResult.NeedsConsent
            is ModelResult.Failure -> DescribeResult.Failure(result.errorClass, result.message)
        }
    }
}

internal fun friendlyAiError(errorClass: String, message: String): String = when {
    errorClass == "ModelNotInstalled" -> "Download the on-device model from AI settings, or configure cloud fallback."
    errorClass == "LocalInferenceFailed" -> "The local model could not finish. Retry or fill this in by hand; cloud fallback is not configured."
    errorClass == "CloudHttpException" && message in setOf("401", "403") -> "The AI provider rejected access. Check the configured key and model."
    errorClass == "CloudHttpException" && message == "429" -> "AI provider quota reached. Wait and retry."
    errorClass.contains("Timeout") || errorClass in setOf("UnknownHostException", "ConnectException", "SocketException") ->
        "No connection to the AI provider. Retry when online."
    errorClass == "SerializationException" -> "The model returned an incomplete description. Retry or edit by hand."
    errorClass == "IllegalArgumentException" -> "Check AI_BASE_URL, AI_MODEL and compatibility settings, then rebuild."
    else -> "The model could not complete this request. Retry or edit by hand."
}
