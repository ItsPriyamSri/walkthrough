package app.walkthrough.ai

sealed interface WorkfileResult {
    data class Success(val draft: WorkfileDraft, val path: String, val modelName: String) : WorkfileResult
    data object NeedsConsent : WorkfileResult
    data class Failure(val errorClass: String, val message: String) : WorkfileResult
}

class WorkfileWriter(private val router: ModelRouter) {
    suspend fun write(
        purpose: String,
        rooms: List<Prompts.RoomPrompt>,
        cards: List<Prompts.CardPrompt>,
        cloudAllowed: Boolean = false,
        cloudOnly: Boolean = false,
    ): WorkfileResult = when (val result = router.generate(
        Prompts.workfilePrompt(purpose, rooms, cards), null, 8192, cloudAllowed, cloudOnly,
        workfile = WorkfileDraft(rooms.map { room ->
            RoomDraft(room.roomId, "", cards.filter { it.roomId == room.roomId }.map { ItemDraft(it.cardId, "") })
        }),
    ) { DecodeOutput.workfile(it, cards, rooms) }) {
        is ModelResult.Success -> WorkfileResult.Success(result.value, result.path, result.modelName)
        is ModelResult.NeedsConsent -> WorkfileResult.NeedsConsent
        is ModelResult.Failure -> WorkfileResult.Failure(result.errorClass, result.message)
    }
}
