package app.walkthrough.ai

import androidx.annotation.Keep
import java.io.File
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/**
 * CPU-only SmolVLM-500M inference. [modelDir] must contain model.gguf and mmproj.gguf.
 * Returns complete JSON constrained to the selected structure; callers validate content.
 * Oversized input or an exhausted output budget fails instead of returning partial JSON.
 * Model/context/projector are released after every request, including cancellation.
 */
@Keep // JNI names must survive R8, including the private native methods.
class LlamaEngine(private val modelDir: File) {
    enum class OutputSchema(val nativeId: Int) { JSON(0), CARD(1), WORKFILE(2) }

    suspend fun generate(
        prompt: String,
        image: ByteArray?,
        maxTokens: Int,
        schema: OutputSchema = OutputSchema.JSON,
        workfile: WorkfileDraft? = null,
    ): String =
        generationMutex.withLock {
            // The queue wait is cancellable; the 120s budget starts once we own the engine.
            withContext(Dispatchers.IO) {
                withTimeoutOrNull(120_000L) {
                    require(maxTokens in 1..1024) { "Output budget must be between 1 and 1024 tokens." }
                    require(prompt.isNotBlank() && prompt.length <= 32_768) { "Prompt is empty or too large." }
                    require(image == null || image.size in 1..MAX_IMAGE_BYTES) { "Image is empty or too large." }
                    val grammar = if (schema == OutputSchema.WORKFILE) {
                        workfileGrammar(requireNotNull(workfile)).toByteArray(Charsets.UTF_8).also {
                            require(it.size <= 65_536) { "Workfile structure is too large." }
                        }
                    } else null
                    val promptBytes = prompt.toByteArray(Charsets.UTF_8)
                    require(promptBytes.size <= 32_768) { "Prompt is too large." }
                    check(File(modelDir, "model.gguf").isFile && File(modelDir, "mmproj.gguf").isFile) {
                        "The on-device model is not installed."
                    }
                    try {
                        NativeLibrary.ensureLoaded()
                    } catch (_: LinkageError) {
                        throw IllegalStateException("The on-device engine is unavailable on this device.")
                    }
                    val request = nativeCreateRequest()
                    try {
                        coroutineScope {
                            // This child runs on a DIFFERENT dispatcher from the blocking JNI call.
                            // Parent cancellation/timeout invokes nativeCancel immediately, not only
                            // after nativeGenerate returns. Joining it before destroy prevents UAF.
                            val cancellationSignal = launch(Dispatchers.Default, start = CoroutineStart.UNDISPATCHED) {
                                try {
                                    awaitCancellation()
                                } finally {
                                    nativeCancel(request)
                                }
                            }
                            try {
                                ensureActive()
                                val result = nativeGenerate(
                                    request,
                                    modelDir.absolutePath.toByteArray(Charsets.UTF_8),
                                    promptBytes,
                                    image,
                                    maxTokens,
                                    schema.nativeId,
                                    grammar,
                                )
                                ensureActive()
                                result.toString(Charsets.UTF_8)
                            } catch (failure: RuntimeException) {
                                // Preserve coroutine cancellation, rather than exposing native's
                                // sanitized cancellation RuntimeException as an inference failure.
                                ensureActive()
                                throw failure
                            } finally {
                                // Do not release the global mutex or native request while decoding
                                // or its cancellation callback is still running.
                                withContext(NonCancellable) { cancellationSignal.cancelAndJoin() }
                            }
                        }
                    } finally {
                        nativeDestroyRequest(request)
                    }
                } ?: throw java.io.IOException("On-device generation timed out.")
            }
        }

    private external fun nativeCreateRequest(): Long
    private external fun nativeCancel(request: Long)
    private external fun nativeDestroyRequest(request: Long)
    private external fun nativeGenerate(
        request: Long,
        modelDirectory: ByteArray,
        prompt: ByteArray,
        image: ByteArray?,
        maxTokens: Int,
        schema: Int,
        grammar: ByteArray?,
    ): ByteArray

    private object NativeLibrary {
        init { System.loadLibrary("walkthrough_llama") }
        fun ensureLoaded() = Unit
    }

    companion object {
        // All instances share this lock, including instances for different model directories.
        private val generationMutex = Mutex()
        private const val MAX_IMAGE_BYTES = 12 * 1024 * 1024

        internal fun workfileGrammar(workfile: WorkfileDraft): String = buildString {
            fun literal(value: String) = Json.encodeToString(value)
            append("root ::= ws ${literal("{\"rooms\":[")} ws ")
            append(workfile.rooms.indices.joinToString(" ${literal(",")} ws ") { "room$it" })
            appendLine(" ${literal("],\"missingFacts\":")} ws strings ${literal("}")} ws")
            appendLine("strings ::= \"[\" ws (string (\",\" ws string)*)? \"]\" ws")
            workfile.rooms.forEachIndexed { roomIndex, room ->
                append("room$roomIndex ::= ${literal("{\"roomId\":${Json.encodeToString(room.roomId)},\"paragraph\":")} ws string ")
                append("${literal(",\"items\":[")} ws ")
                append(room.items.indices.joinToString(" ${literal(",")} ws ") { "item$roomIndex-$it" })
                appendLine(" ${literal("]}")} ws")
                room.items.forEachIndexed { itemIndex, item ->
                    appendLine("item$roomIndex-$itemIndex ::= ${literal("{\"cardId\":${Json.encodeToString(item.cardId)},\"description\":")} ws string ${literal("}")} ws")
                }
            }
        }
    }
}
