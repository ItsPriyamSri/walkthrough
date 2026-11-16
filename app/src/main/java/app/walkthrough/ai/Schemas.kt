package app.walkthrough.ai

import com.google.firebase.ai.annotations.Generable
import com.google.firebase.ai.annotations.Guide
import kotlinx.serialization.Serializable

/**
 * Model-facing schemas. NOTE: there is deliberately NO price/value/cost field
 * anywhere in these types. `ValueScrub` strips value content from model output
 * before storage.
 */
@Serializable
@Generable(description = "Objective description of one object photographed for an appraisal walkthrough")
data class CardSuggestion(
    @Guide(description = "What the object is, in generic terms (e.g. 'walnut side chair'). No brand or maker attribution unless the mark is visible and quoted in marks.")
    val objectName: String,
    @Guide(description = "Materials visible or confidently identifiable from the photo; null if unknown")
    val materials: String? = null,
    @Guide(description = "Visible marks, signatures, labels exactly as seen; null if none visible. Do not invent or complete partial marks.")
    val marks: String? = null,
    @Guide(description = "Objective condition notes visible in the photo (scratches, wear, repairs); null if not assessable")
    val condition: String? = null,
    @Guide(description = "Facts not determinable from this photo, e.g. dimensions, underside mark, provenance. Plain list.")
    val notVisible: List<String> = emptyList(),
) {
    companion object
}

@Serializable
@Generable(description = "One kept card rendered as an objective item description")
data class ItemDraft(
    @Guide(description = "The card id exactly as given in the input, nothing else")
    val cardId: String,
    @Guide(description = "Objective one-to-three sentence description for the workfile. No value, no price, no attribution beyond visible evidence.")
    val description: String,
) {
    companion object
}

@Serializable
@Generable(description = "Draft of one room section of the workfile")
data class RoomDraft(
    @Guide(description = "The room id exactly as given in the input, nothing else")
    val roomId: String,
    @Guide(description = "A factual paragraph about the room and what it contained, derived only from the kept card text given. No value, no price.")
    val paragraph: String,
    val items: List<ItemDraft> = emptyList(),
) {
    companion object
}

@Serializable
@Generable(description = "Workfile draft built from kept card text only")
data class WorkfileDraft(
    val rooms: List<RoomDraft> = emptyList(),
    @Guide(description = "Consolidated list of facts still missing across all items (dimensions, underside marks, provenance)")
    val missingFacts: List<String> = emptyList(),
) {
    companion object
}
