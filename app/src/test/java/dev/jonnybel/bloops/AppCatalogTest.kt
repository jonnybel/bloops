package dev.jonnybel.bloops

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.pow

class AppCatalogTest {

    @Test
    fun targetsFromEmptyOrOnlyUnmeasuredReturnsEmpty() {
        assertTrue(targetsFrom(emptyMap(), 1f, emptySet()).isEmpty())
        assertTrue(targetsFrom(mapOf("a" to 0L), 1f, emptySet()).isEmpty())
        assertTrue(targetsFrom(mapOf("launcher" to 100_000L), 1f, setOf("launcher")).isEmpty())
    }

    @Test
    fun targetsFromExcludesUnmeasuredFromMostAndClampsToOne() {
        val times = mapOf(
            "launcher" to 10_000_000L,
            "browser" to 1_000_000L,
            "notes" to 250_000L,
        )
        val targets = targetsFrom(times, weeks = 1f, unmeasured = setOf("launcher"))
        assertEquals(1f, targets.getValue("launcher"), 0f)
        assertEquals(1f, targets.getValue("browser"), 0f)
        assertTrue(targets.getValue("notes") in 0f..1f)
        assertTrue(targets.getValue("notes") < targets.getValue("browser"))
    }

    @Test
    fun targetsFromFollowsBelowAndAboveSinkingCurveAndClamps() {
        val minuteMillis = 60_000L
        val mostMillis = 10_000L * minuteMillis
        val belowMillis = 15L * minuteMillis // share = 0.5 < 1.0
        val atSinkingMillis = 30L * minuteMillis // share = 1.0
        val aboveMillis = 120L * minuteMillis // share = 4.0 > 1.0

        val targets = targetsFrom(
            times = mapOf(
                "most" to mostMillis,
                "below" to belowMillis,
                "at" to atSinkingMillis,
                "above" to aboveMillis,
                "negative" to -500L,
            ),
            weeks = 1f,
            unmeasured = emptySet(),
        )

        val expectedBelow = 0.3f * 0.5f.pow(1.5f)
        val expectedAt = 0.3f
        val expectedAbove = 0.3f * 4.0f.pow(0.3f)

        assertEquals(expectedBelow, targets.getValue("below"), 0.001f)
        assertEquals(expectedAt, targets.getValue("at"), 0.001f)
        assertEquals(expectedAbove, targets.getValue("above"), 0.001f)
        assertEquals(0f, targets.getValue("negative"), 0f)
        assertEquals(1f, targets.getValue("most"), 0f)
        assertTrue(targets.values.all { !it.isNaN() && it in 0f..1f })
    }

    @Test
    fun mixPaintsProducesRybMidpoints() {
        assertEquals(PAINT_PURPLE, mixPaints(PAINT_BLUE, PAINT_RED, 0.5f))
        assertEquals(PAINT_PURPLE, mixPaints(PAINT_RED, PAINT_BLUE, 0.5f))
        assertEquals(PAINT_ORANGE, mixPaints(PAINT_RED, PAINT_YELLOW, 0.5f))
        assertEquals(PAINT_ORANGE, mixPaints(PAINT_YELLOW, PAINT_RED, 0.5f))
        assertEquals(PAINT_GREEN, mixPaints(PAINT_YELLOW, PAINT_BLUE, 0.5f))
        assertEquals(PAINT_GREEN, mixPaints(PAINT_BLUE, PAINT_YELLOW, 0.5f))
    }

    @Test
    fun meaningsMatchPrefixesAndWholeWordsWithoutPartialFalsePositives() {
        // Prefix keywords (ending with '*')
        assertNotNull(blendForMeaning("com.example.meditation", "Meditation"))
        assertNotNull(blendForMeaning("com.example.app", "Messaging"))
        assertNotNull(blendForMeaning("com.example.banking", "My Bank"))

        // Whole-word keywords should match delimited tokens, not substrings of longer words
        assertNotNull(blendForMeaning("com.example.chat", "Chat"))
        assertNull(blendForMeaning("com.example.chatterbox", "Chatterbox"))

        assertNotNull(blendForMeaning("com.example.mail", "Fast Mail"))
        assertNull(blendForMeaning("com.example.mailbox", "Mailbox"))

        assertNotNull(blendForMeaning("com.example.chess", "Chess"))
        assertNull(blendForMeaning("com.example.chessmaster", "Chessmaster"))
    }
}
