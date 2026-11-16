package app.walkthrough

import app.walkthrough.ai.Prompts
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

    @Test
    fun `prompts forbid value and invented attribution`() {
        val card = Prompts.cardPrompt(null)
        assertTrue(card.contains("never", ignoreCase = true))
        val workfile = Prompts.workfilePrompt("Insurance schedule", emptyList(), emptyList())
        assertTrue(workfile.contains("never", ignoreCase = true))
    }
}
