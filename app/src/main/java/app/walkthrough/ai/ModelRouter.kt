package app.walkthrough.ai

import kotlinx.coroutines.CancellationException

interface ModelBackend {
    val modelName: String
    suspend fun generate(prompt: String, image: ByteArray?, maxTokens: Int, workfile: WorkfileDraft? = null): String
}

sealed interface ModelResult<out T> {
    data class Success<T>(val value: T, val path: String, val modelName: String) : ModelResult<T>
    data object NeedsConsent : ModelResult<Nothing>
    data class Failure(val errorClass: String, val message: String) : ModelResult<Nothing>
}

class ModelRouter(
    private val local: suspend () -> ModelBackend?,
    private val cloud: ModelBackend?,
) {
    suspend fun <T> generate(
        prompt: String,
        image: ByteArray?,
        maxTokens: Int,
        cloudAllowed: Boolean,
        cloudOnly: Boolean = false,
        workfile: WorkfileDraft? = null,
        decode: (String) -> T,
    ): ModelResult<T> {
        var localFailure: Exception? = null
        if (!cloudOnly) {
            val backend = local()
            if (backend != null) {
                try {
                    return ModelResult.Success(decode(backend.generate(prompt, image, maxTokens, workfile)), "ON_DEVICE", backend.modelName)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    localFailure = e
                }
            }
        }
        if (cloud == null) {
            return ModelResult.Failure(
                if (localFailure == null) "ModelNotInstalled" else "LocalInferenceFailed",
                if (localFailure == null) "Download the on-device model in AI settings." else
                    "The local model could not finish this request. Try again or edit by hand. Cloud fallback is not configured.",
            )
        }
        if (!cloudAllowed) return ModelResult.NeedsConsent
        return try {
            ModelResult.Success(decode(cloud.generate(prompt, image, maxTokens, workfile)), "IN_CLOUD", cloud.modelName)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            ModelResult.Failure(e.javaClass.simpleName, (e as? CloudHttpException)?.status?.toString().orEmpty())
        }
    }
}
