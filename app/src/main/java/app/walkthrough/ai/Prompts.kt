package app.walkthrough.ai

/**
 * Prompt builders. These take ONLY typed room/card structures that carry no
 * client identity. Client name/address live in DataStore (see LocalStore) and
 * never reach this file — that is the mechanical guarantee behind PRD §4.6.
 */
object Prompts {

    /** Typed card data the model may see. No client fields exist here by construction. */
    data class CardPrompt(
        val cardId: String,
        val roomId: String,
        val objectName: String,
        val materials: String?,
        val marks: String?,
        val condition: String?,
        val appraiserNote: String,
    )

    data class RoomPrompt(
        val roomId: String,
        val name: String,
    )

    fun cardPrompt(appraiserNote: String?): String = buildString {
        appendLine("You are drafting an objective description of ONE object in an appraisal walkthrough.")
        appendLine("Rules:")
        appendLine("- Describe only what is visible in the photo, plus the appraiser's note if given.")
        appendLine("- If a fact is not visible or not in the note, say it is unknown. Never guess.")
        appendLine("- Never state or imply a value, price, estimate, worth, appraisal amount, or market figure. There is no field for it.")
        appendLine("- Never invent maker, attribution, date, era, provenance, or marks. Quote visible marks exactly; if illegible, say illegible.")
        appendLine("- Ordinary measurements mentioned in the note may be repeated (e.g. '12 in. tall').")
        appendLine("- Keep objectName generic; only use a maker/brand name if it is visibly on the object or in the note.")
        appendLine("- Reply with the structured CardSuggestion JSON only.")
        if (!appraiserNote.isNullOrBlank()) {
            appendLine()
            appendLine("Appraiser's note (verbatim): \"$appraiserNote\"")
        } else {
            appendLine()
            appendLine("Appraiser's note: (none)")
        }
    }

    fun workfilePrompt(
        purpose: String,
        rooms: List<RoomPrompt>,
        cards: List<CardPrompt>,
    ): String = buildString {
        appendLine("You are drafting a workfile for an appraisal visit.")
        appendLine("Purpose: $purpose")
        appendLine()
        appendLine("Rooms in walk order:")
        rooms.forEach { appendLine("- roomId=${it.roomId} name=\"${it.name}\"") }
        appendLine()
        appendLine("Kept item cards (text only — no photos are available; do not ask for them):")
        cards.forEach { c ->
            appendLine("- cardId=${c.cardId} roomId=${c.roomId}")
            appendLine("  object: ${c.objectName.ifBlank { "unknown" }}")
            if (!c.materials.isNullOrBlank()) appendLine("  materials: ${c.materials}")
            if (!c.marks.isNullOrBlank()) appendLine("  marks: ${c.marks}")
            if (!c.condition.isNullOrBlank()) appendLine("  condition: ${c.condition}")
            if (c.appraiserNote.isNotBlank()) appendLine("  appraiser note: ${c.appraiserNote}")
        }
        appendLine()
        appendLine("Rules:")
        appendLine("- Use ONLY the card text above. Do not add objects, marks, dates, makers, or measurements that are not present.")
        appendLine("- Never state or imply a value, price, estimate, worth, or market figure of any kind.")
        appendLine("- paragraph: one factual paragraph per room about what was found there.")
        appendLine("- items: exactly one item per kept card, keyed by its cardId, written as an objective workfile description.")
        appendLine("- missingFacts: consolidated list of facts still missing everywhere (dimensions, underside marks, provenance, condition detail). Aggregate, no duplicates.")
        appendLine("- Omit item entries for cardIds not listed above. Reply with the structured WorkfileDraft JSON only.")
    }
}
