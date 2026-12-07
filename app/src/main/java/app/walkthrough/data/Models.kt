package app.walkthrough.data

import app.walkthrough.ai.CardSuggestion

data class Assignment(
    val id: String,
    val name: String,
    val purpose: String,
    val createdAt: Long,
    val status: String, // walking | drafted | done
)

data class RoomInfo(
    val id: String,
    val assignmentId: String,
    val name: String,
    val order: Int,
    val createdAt: Long,
)

data class CardItem(
    val id: String,
    val assignmentId: String,
    val roomId: String,
    val createdAt: Long,
    val photoFile: String, // local filename only, relative to photosDir
    val detailFiles: List<String> = emptyList(),
    val appraiserNote: String = "",
    val suggestion: CardSuggestion? = null,
    val kept: CardSuggestion? = null,
    val path: String? = null, // ON_DEVICE | IN_CLOUD | null until first describe
    val modelName: String? = null,
    val describeFailed: Boolean = false,
)

data class WorkfileDoc(
    val generatedAt: String = "",
    val roomParagraphs: Map<String, String> = emptyMap(),
    val itemDescriptions: Map<String, String> = emptyMap(),
    val missingFacts: List<String> = emptyList(),
    val edited: Boolean = false,
    val path: String? = null,
    val modelName: String? = null,
)
