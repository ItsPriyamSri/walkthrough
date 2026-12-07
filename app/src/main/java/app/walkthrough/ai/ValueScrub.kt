package app.walkthrough.ai

object ValueScrub {

    // Currency amounts: $1,200  €99  £10.50  ₹500  ¥1000  USD 100  100 dollars
    private val currencyAmount = Regex(
        """([$€£₹¥]\s?\d[\d,]*(\.\d+)?|\d[\d,]*(\.\d+)?\s?(USD|EUR|GBP|INR|JPY|CAD|AUD|dollars?|euros?|rupees?|yen))""",
        RegexOption.IGNORE_CASE
    )

    // Valuation / price phrases. Note: plain "estimate" included by design —
    // an appraisal workfile must never carry one.
    private val valuePhrase = Regex(
        """\b(worth|valued\s+(at|around|about|near|roughly)|valuation|appraised\s+(at|for)|appraisal\s+(value|amount|figure)|""" +
            """estimat\w*|market\s+value|fair\s+market|replacement\s+cost|retail\s+value|""" +
            """purchase\s+price|sale\s+price|asking\s+price|price|msrp|insurable\s+value|""" +
            """investment\s+grade)\b""",
        RegexOption.IGNORE_CASE
    )

    private fun hasValueMarker(s: String): Boolean =
        currencyAmount.containsMatchIn(s) || valuePhrase.containsMatchIn(s)

    // Sentence boundary: . ! ? followed by whitespace and a capital letter or digit, or a newline.
    // (Does not split "12 in. tall" because "tall" is lowercase.)
    private val sentenceSplit = Regex("""(?<=[.!?])\s+(?=[A-Z0-9])|\n+""")

    /**
     * Remove clauses (comma/semicolon-separated) or full sentences that carry
     * value content. Keeps everything else, including ordinary measurements.
     */
    fun clean(text: String?): String? {
        if (text == null) return null
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return ""
        val kept = mutableListOf<String>()
        for (sentence in trimmed.split(sentenceSplit)) {
            val s = sentence.trim()
            if (s.isEmpty()) continue
            if (!hasValueMarker(s)) {
                kept.add(s)
                continue
            }
            // Salvage non-value clauses inside the sentence.
            val clauses = s.split(Regex("""\s*[,;]\s*"""))
            val good = clauses.map { it.trim() }.filter { it.isNotEmpty() && !hasValueMarker(it) }
            if (good.isNotEmpty()) kept.add(good.joinToString(", "))
            // else: drop the whole sentence
        }
        return kept.joinToString(" ")
            .replace(Regex("""\s+([.,;])"""), "$1")
            .replace(Regex("""([,;])\s*[.,;]+"""), "$1")
            .trim()
    }

    /** Scrub every nullable string field of a CardSuggestion. */
    fun cleanSuggestion(s: CardSuggestion): CardSuggestion =
        s.copy(
            objectName = clean(s.objectName) ?: "",
            materials = clean(s.materials)?.takeIf { it.isNotBlank() },
            marks = clean(s.marks)?.takeIf { it.isNotBlank() },
            condition = clean(s.condition)?.takeIf { it.isNotBlank() },
            notVisible = s.notVisible.mapNotNull { clean(it) }.filter { it.isNotBlank() },
        )

    /** Scrub a whole WorkfileDraft (paragraphs, item descriptions, missing facts). */
    fun cleanWorkfile(d: WorkfileDraft): WorkfileDraft =
        d.copy(
            rooms = d.rooms.map { room ->
                room.copy(
                    paragraph = clean(room.paragraph) ?: "",
                    items = room.items.map { item ->
                        item.copy(description = clean(item.description) ?: "")
                    },
                )
            },
            missingFacts = d.missingFacts.mapNotNull { clean(it) }.filter { it.isNotBlank() },
        )
}
