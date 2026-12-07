package app.walkthrough.ai

import kotlinx.serialization.Serializable

@Serializable
data class CardSuggestion(
    val objectName: String,
    val materials: String? = null,
    val marks: String? = null,
    val condition: String? = null,
    val notVisible: List<String> = emptyList(),
)

@Serializable
data class ItemDraft(val cardId: String, val description: String)

@Serializable
data class RoomDraft(
    val roomId: String,
    val paragraph: String,
    val items: List<ItemDraft> = emptyList(),
)

@Serializable
data class WorkfileDraft(
    val rooms: List<RoomDraft> = emptyList(),
    val missingFacts: List<String> = emptyList(),
)
