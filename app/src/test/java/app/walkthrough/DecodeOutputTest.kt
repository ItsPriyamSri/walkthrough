package app.walkthrough

import app.walkthrough.ai.DecodeOutput
import app.walkthrough.ai.Prompts
import kotlinx.serialization.SerializationException
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Test

class DecodeOutputTest {
    private val rooms = listOf(Prompts.RoomPrompt("room-1", "Living room"))
    private val cards = listOf(Prompts.CardPrompt("card-1", "room-1", "Chair", null, null, null, ""))

    @Test fun acceptsFencedJsonAndIgnoresUnknownKeys() {
        val result = DecodeOutput.card("```json\n{\"objectName\":\"Chair\",\"price\":200}\n```")
        assertEquals("Chair", result.objectName)
    }

    @Test fun cardDropsPriceKeysBeforeSerialization() {
        val result = DecodeOutput.card("""{"objectName":"Chair","price":"$400","condition":"Good"}""")
        val serialized = Json.encodeToString(result)
        assertEquals("Chair", result.objectName)
        assertEquals("Good", result.condition)
        assertFalse(serialized.contains("price"))
        assertFalse(serialized.contains("$400"))
    }

    @Test fun workfileDropsNestedValueKeysAndScrubsText() {
        val result = DecodeOutput.workfile(
            """{"rooms":[{"roomId":"room-1","paragraph":"Fine. Estimated value €800.","items":[{"cardId":"card-1","description":"Chair","price":99}]}],"total_value":10000}""",
            cards,
            rooms,
        )
        val serialized = Json.encodeToString(result)
        assertEquals("Fine.", result.rooms.single().paragraph)
        assertEquals("Chair", result.rooms.single().items.single().description)
        assertFalse(serialized.contains("price"))
        assertFalse(serialized.contains("99"))
        assertFalse(serialized.contains("total_value"))
        assertFalse(serialized.contains("10000"))
        assertFalse(serialized.contains("€800"))
    }

    @Test fun scrubsValuationsButKeepsMeasurements() {
        val result = DecodeOutput.card("""{"objectName":"Chair","condition":"12 in. tall. Worth $400."}""")
        assertEquals("12 in. tall.", result.condition)
    }

    @Test fun rejectsEmptyInvalidOrTruncatedDescriptions() {
        listOf("{}", "not json", "{\"objectName\":", "{\"objectName\":\"\"}", "{\"objectName\":\"Worth $400\"}").forEach { raw ->
            assertThrows(SerializationException::class.java) { DecodeOutput.card(raw) }
        }
    }

    @Test fun validatesWorkfileCoverageAndStripsUnknownIds() {
        val result = DecodeOutput.workfile("""{"rooms":[{"roomId":"room-1","paragraph":"A chair.","items":[{"cardId":"card-1","description":"Wooden chair."},{"cardId":"invented","description":"Wrong."}]}],"missingFacts":[]}""", cards, rooms)
        assertEquals(listOf("card-1"), result.rooms.single().items.map { it.cardId })
    }

    @Test fun rejectsWorkfileThatDropsCards() {
        assertThrows(SerializationException::class.java) { DecodeOutput.workfile("{}", cards, rooms) }
    }

    @Test fun rejectsDuplicateOrWrongRoomCards() {
        assertThrows(SerializationException::class.java) {
            DecodeOutput.workfile("""{"rooms":[{"roomId":"room-1","paragraph":"A chair.","items":[{"cardId":"card-1","description":"Chair."},{"cardId":"card-1","description":"Chair."}]}]}""", cards, rooms)
        }
        assertThrows(SerializationException::class.java) {
            DecodeOutput.workfile("""{"rooms":[{"roomId":"room-2","paragraph":"A chair.","items":[{"cardId":"card-1","description":"Chair."}]}]}""", cards, rooms + Prompts.RoomPrompt("room-2", "Kitchen"))
        }
    }
}
