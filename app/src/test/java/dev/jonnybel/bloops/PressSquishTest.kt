package dev.jonnybel.bloops

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class PressSquishTest {

    @Test
    fun outOfRangeReturnsIdentity() {
        assertEquals(1f to 1f, pressSquish(-0.01f))
        assertEquals(1f to 1f, pressSquish(-1f))
        assertEquals(1f to 1f, pressSquish(SQUISH_SECONDS + 0.01f))
        assertEquals(1f to 1f, pressSquish(2f))
    }

    @Test
    fun peakCompressionWidensXAndCompressesY() {
        val (startX, startY) = pressSquish(0f)
        assertEquals(1f, startX, 1e-5f)
        assertEquals(1f, startY, 1e-5f)

        val (midX, midY) = pressSquish(0.055f)
        assertTrue("expected midX > 1f, got $midX", midX > 1f)
        assertTrue("expected midY < 1f, got $midY", midY < 1f)

        val (peakX, peakY) = pressSquish(0.11f)
        assertTrue("expected peakX > 1.15f, got $peakX", peakX > 1.15f)
        assertTrue("expected peakY < 0.85f, got $peakY", peakY < 0.85f)
    }

    @Test
    fun reboundOscillatesAndDecaysNearIdentity() {
        val (reboundX, reboundY) = pressSquish(0.24f)
        assertTrue("expected reboundX < 1f, got $reboundX", reboundX < 1f)
        assertTrue("expected reboundY > 1f, got $reboundY", reboundY > 1f)

        val (endX, endY) = pressSquish(0.60f)
        assertTrue("expected endX near 1f, got $endX", abs(endX - 1f) < 0.02f)
        assertTrue("expected endY near 1f, got $endY", abs(endY - 1f) < 0.02f)
    }
}
