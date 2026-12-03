package com.brendan.taverndeck

import com.brendan.taverndeck.data.DeckstringCodec
import org.junit.Assert.assertEquals
import org.junit.Test

class DeckstringCodecTest {
    @Test
    fun roundTripMurlocQuestPaladin() {
        val original = "AAECAZ8FAt2UB4qdBw6cnwS1nwTrnwTunwSioASroATJoAS6tATu0wS0nga1ngbUngahlwfQ6gcA"
        val decoded = DeckstringCodec.decode(original)
        assertEquals("Standard", decoded.format)
        assertEquals(30, decoded.cards.sumOf { it.second })
        val reencoded = DeckstringCodec.encode(decoded.format, "PA", decoded.cards)
        assertEquals(original, reencoded)
    }
}
