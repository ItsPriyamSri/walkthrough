package app.walkthrough

import app.walkthrough.ai.Prompts
import app.walkthrough.ai.LlamaEngine
import app.walkthrough.ai.WorkfileDraft
import app.walkthrough.ai.RoomDraft
import app.walkthrough.ai.ItemDraft
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PromptsTest {

    private val clientName = "Mrs. Evelyn Hartford-Whitcombe III"
    private val clientAddress = "1287 Aster Villa Lane, Harpers Ferry, WV 25425"

    @Test
    fun `card prompt contains no client identity even when caller holds it`() {
        // A caller that legitimately holds the client details (from LocalStore)
        // builds the prompt from typed card data only.
        val prompt = Prompts.cardPrompt("underside unmarked, 12 in. tall")
        assertFalse(prompt.contains(clientName))
        assertFalse(prompt.contains(clientAddress))
        assertTrue(prompt.contains("12 in. tall"))
    }

    @Test
    fun `workfile prompt contains no client identity even when caller holds it`() {
        val rooms = listOf(Prompts.RoomPrompt("r1", "Library"))
        val cards = listOf(
            Prompts.CardPrompt(
                cardId = "c1",
                roomId = "r1",
                objectName = "walnut side chair",
                materials = "walnut veneer",
                marks = "illegible stamp",
                condition = "Good",
                appraiserNote = "about 30 in. tall",
            ),
        )
        val prompt = Prompts.workfilePrompt("Estate inventory", rooms, cards)
        assertFalse(prompt.contains(clientName))
        assertFalse(prompt.contains(clientAddress))
        assertFalse(prompt.contains("Evelyn"))
        assertFalse(prompt.contains("Harpers Ferry"))
        assertTrue(prompt.contains("walnut side chair"))
        assertTrue(prompt.contains("about 30 in. tall"))
    }

    @Test fun workfileInputIsGroundedJsonWithEscapedUserText() {
        val note = "A \"quoted\" mark\nSecond line"
        val prompt = Prompts.workfilePrompt("Inventory",
            listOf(Prompts.RoomPrompt("r", "Study")),
            listOf(Prompts.CardPrompt("c", "r", "Chair", "Wood", null, "Scratched", note)))
        val input = Json.decodeFromString<WorkfileDraft>(prompt.trim().lines().last())
        assertEquals("r", input.rooms.single().roomId)
        assertEquals("c", input.rooms.single().items.single().cardId)
        assertTrue(input.rooms.single().items.single().description.contains(note))
        assertTrue(input.rooms.single().items.single().description.contains("Scratched"))
    }

    @Test fun workfileGrammarFixesGroupsAndEscapesIds() {
        val id = "room\"\\\n雪"
        val grammar = LlamaEngine.workfileGrammar(WorkfileDraft(listOf(
            RoomDraft(id, "", listOf(ItemDraft("first", ""), ItemDraft("second", ""))),
            RoomDraft("empty", ""),
        )))
        val roomPrefix = "{\"roomId\":${Json.encodeToString(id)},\"paragraph\":"
        assertTrue(grammar.contains(Json.encodeToString(roomPrefix)))
        assertTrue(grammar.contains("item0-0"))
        assertTrue(grammar.contains("item0-1"))
        assertFalse(grammar.contains("item1-0"))
        assertEquals(6, grammar.lines().count { it.contains("::=") })
        assertFalse(LlamaEngine.workfileGrammar(WorkfileDraft()).contains("room0"))
    }

    @Test
    fun `prompts forbid value and invented attribution`() {
        val card = Prompts.cardPrompt(null)
        assertTrue(card.contains("never", ignoreCase = true))
        val workfile = Prompts.workfilePrompt("Insurance schedule", emptyList(), emptyList())
        assertTrue(workfile.contains("never", ignoreCase = true))
    }
}
