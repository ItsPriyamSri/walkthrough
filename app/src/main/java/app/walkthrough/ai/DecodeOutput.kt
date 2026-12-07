package app.walkthrough.ai

import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json

internal object DecodeOutput {
    private val json = Json { ignoreUnknownKeys = true }

    private fun jsonText(raw: String): String {
        val text = raw.trim()
        return if (text.startsWith("```")) {
            val firstLine = text.indexOf('\n')
            if (firstLine < 0 || !text.endsWith("```")) throw SerializationException("Incomplete JSON block")
            text.substring(firstLine + 1, text.length - 3).trim()
        } else text
    }

    fun card(raw: String): CardSuggestion {
        val decoded = json.decodeFromString<CardSuggestion>(jsonText(raw))
        val clean = ValueScrub.cleanSuggestion(decoded)
        if (clean.objectName.isBlank()) throw SerializationException("Object description is empty")
        return clean
    }

    fun workfile(raw: String, cards: List<Prompts.CardPrompt>, rooms: List<Prompts.RoomPrompt>): WorkfileDraft {
        val clean = ValueScrub.cleanWorkfile(json.decodeFromString<WorkfileDraft>(jsonText(raw)))
        val knownRooms = rooms.map { it.roomId }.toSet()
        val expected = cards.associateBy { it.cardId }
        val seen = mutableSetOf<String>()
        val seenRooms = mutableSetOf<String>()
        val filtered = clean.rooms.filter { it.roomId in knownRooms }.map { room ->
            if (!seenRooms.add(room.roomId)) throw SerializationException("Repeated room")
            room.copy(items = room.items.filter { it.cardId in expected }.onEach { item ->
                if (expected.getValue(item.cardId).roomId != room.roomId || !seen.add(item.cardId) || item.description.isBlank()) {
                    throw SerializationException("Invalid workfile item")
                }
            })
        }
        if (seen != expected.keys) throw SerializationException("Workfile omitted kept cards")
        return clean.copy(rooms = filtered)
    }
}
