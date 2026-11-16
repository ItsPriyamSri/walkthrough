package app.walkthrough.ai

import android.util.Log
import com.google.firebase.Firebase
import com.google.firebase.ai.OnDeviceConfig
import com.google.firebase.ai.InferenceMode
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.GenerativeBackend
import com.google.firebase.ai.type.PublicPreviewAPI
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.content
import kotlinx.serialization.json.Json

sealed interface WorkfileResult {
    data class Success(val draft: WorkfileDraft, val modelName: String) : WorkfileResult
    data class Failure(val errorClass: String, val message: String) : WorkfileResult
}

/**
 * Workfile writer: ONLY_IN_CLOUD, text-only input. Never receives client
 * identity — callers pass typed RoomPrompt/CardPrompt built from card text.
 */
@OptIn(PublicPreviewAPI::class)
class WorkfileWriter {

    private val log = "Walkthrough/AI"

    suspend fun write(
        purpose: String,
        rooms: List<Prompts.RoomPrompt>,
        cards: List<Prompts.CardPrompt>,
    ): WorkfileResult {
        val modelName = CloudConfig.cloudModelName()
        val prompt = Prompts.workfilePrompt(purpose, rooms, cards)
        val content = com.google.firebase.ai.type.content {
            text(prompt)
        }
        val knownCardIds = cards.map { it.cardId }.toSet()
        val knownRoomIds = rooms.map { it.roomId }.toSet()

        val model = Firebase.ai(backend = GenerativeBackend.googleAI())
            .generativeModel(
                modelName = modelName,
                generationConfig = generationConfig { maxOutputTokens = 8192 },
                onDeviceConfig = OnDeviceConfig(mode = InferenceMode.ONLY_IN_CLOUD, maxOutputTokens = 8192),
            )

        return try {
            val response = model.generateObject(WorkfileDraft.firebaseAISchema(), content)
            val raw = runCatching { response.getObject() }.getOrNull()
                ?: throw IllegalStateException("generateObject returned no object")
            WorkfileResult.Success(postProcess(raw, knownCardIds, knownRoomIds), modelName)
        } catch (e: Exception) {
            Log.w(log, "workfile generateObject failed (${e.javaClass.simpleName}), falling back to text decode")
            try {
                val textResponse = model.generateContent(content)
                val rawText = textResponse.text
                    ?: throw IllegalStateException("empty response body")
                val scrubbedJson = ValueScrub.scrubJsonText(rawText)
                val decoded = Json { ignoreUnknownKeys = true }
                    .decodeFromString(WorkfileDraft.serializer(), scrubbedJson)
                WorkfileResult.Success(postProcess(decoded, knownCardIds, knownRoomIds), modelName)
            } catch (e2: Exception) {
                Log.w(log, "workfile failed: ${e2.javaClass.simpleName}")
                WorkfileResult.Failure(e2.javaClass.simpleName, e2.message?.take(200).orEmpty())
            }
        }
    }

    private fun postProcess(
        draft: WorkfileDraft,
        knownCardIds: Set<String>,
        knownRoomIds: Set<String>,
    ): WorkfileDraft {
        val scrubbed = ValueScrub.cleanWorkfile(draft)
        // Drop hallucinated ids: rooms not in the assignment, items with unknown cardIds.
        return scrubbed.copy(
            rooms = scrubbed.rooms
                .filter { it.roomId in knownRoomIds }
                .map { room ->
                    room.copy(items = room.items.filter { it.cardId in knownCardIds })
                },
        )
    }
}
