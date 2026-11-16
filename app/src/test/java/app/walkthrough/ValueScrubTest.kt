package app.walkthrough

import app.walkthrough.ai.CardSuggestion
import app.walkthrough.ai.ValueScrub
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ValueScrubTest {

    @Test
    fun `json key price is dropped`() {
        val raw = """{"objectName":"Chair","price":"$400","condition":"Good"}"""
        val scrubbed = ValueScrub.scrubJsonText(raw)
        assertFalse("price key must be dropped: $scrubbed", scrubbed.contains("price"))
        assertFalse(scrubbed.contains("$400"))
        assertTrue(scrubbed.contains("Chair"))
    }

    @Test
    fun `value clause is removed from condition`() {
        val cleaned = ValueScrub.clean("Good, worth about $300")
        assertEquals("Good", cleaned)
    }

    @Test
    fun `measurements survive`() {
        assertEquals("12 in. tall", ValueScrub.clean("12 in. tall"))
        assertEquals(
            "About 30 cm wide, oak frame.",
            ValueScrub.clean("About 30 cm wide, oak frame."),
        )
        assertEquals(
            "Satinwood veneer, 61 cm wide",
            ValueScrub.clean("Satinwood veneer, 61 cm wide"),
        )
    }

    @Test
    fun `currency symbols and codes are removed`() {
        val cleaned = ValueScrub.clean("Fine condition. Retail value around $1,200. Oak frame.")
        assertFalse(cleaned.orEmpty().contains("$1,200"))
        assertTrue(cleaned.orEmpty().contains("Oak frame"))
        val cleaned2 = ValueScrub.clean("Good. Estimated at USD 250.")
        assertFalse(cleaned2.orEmpty().contains("USD 250"))
    }

    @Test
    fun `appraisal phrases are removed`() {
        assertFalse(ValueScrub.clean("Appraised at $500 for auction").orEmpty().contains("500"))
        assertFalse(ValueScrub.clean("Market value unknown").orEmpty().contains("Market value"))
        assertFalse(ValueScrub.clean("Worth about $50 to repair").orEmpty().contains("worth"))
    }

    @Test
    fun `suggestion with price leak is scrubbed field by field`() {
        val s = CardSuggestion(
            objectName = "side chair",
            materials = "walnut, worth about $150",
            marks = null,
            condition = "Good, worth about $300",
            notVisible = listOf("dimensions", "valued at $900 wholesale"),
        )
        val out = ValueScrub.cleanSuggestion(s)
        assertEquals("side chair", out.objectName)
        assertEquals("walnut", out.materials)
        assertEquals("Good", out.condition)
        assertFalse(out.notVisible.any { it.contains("$") })
        assertTrue(out.notVisible.any { it.contains("dimensions") })
    }

    @Test
    fun `nested json value keys are dropped`() {
        val raw = """{"rooms":[{"roomId":"r1","paragraph":"Fine. Estimated value €800.","items":[{"cardId":"c1","description":"Chair","price":99}]}],"total_value":10000}"""
        val scrubbed = ValueScrub.scrubJsonText(raw)
        assertFalse(scrubbed.contains("price"))
        assertFalse(scrubbed.contains("99"))
        assertFalse(scrubbed.contains("total_value"))
        assertFalse(scrubbed.contains("€800"))
        assertTrue(scrubbed.contains("Chair"))
    }

    @Test
    fun `ordinary numbers that are not value phrases survive`() {
        assertEquals("Lot 12, oak frame", ValueScrub.clean("Lot 12, oak frame"))
        assertEquals("12 in. tall, 8 in. wide", ValueScrub.clean("12 in. tall, 8 in. wide"))
    }
}
