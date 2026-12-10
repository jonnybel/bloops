package dev.jonnybel.bloops

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class SpectralPaintTest {

    private val yellow = 0xFFFFD21F.toInt()
    private val blue = 0xFF1F5BD8.toInt()
    private val red = 0xFFE8262B.toInt()
    private val black = 0xFF000000.toInt()
    private val white = 0xFFFFFFFF.toInt()

    private fun color(hex: String): Int = (0xFF000000 or hex.removePrefix("#").toLong(16)).toInt()

    private fun assertColorClose(expectedHex: String, actual: Int) {
        val expected = color(expectedHex)
        val actualHex = "#%06X".format(actual and 0xFFFFFF)
        assertEquals("alpha of $actualHex", 0xFF, (actual ushr 24) and 0xFF)
        for (shift in intArrayOf(16, 8, 0)) {
            val difference = abs(((expected shr shift) and 0xFF) - ((actual shr shift) and 0xFF))
            assertTrue("expected $expectedHex, got $actualHex", difference <= 1)
        }
    }

    @Test
    fun yellowAndBlueMakeGreen() = assertColorClose("#5CA547", SpectralPaint.mix(yellow to 0.5f, blue to 0.5f))

    @Test
    fun yellowAndRedMakeOrange() = assertColorClose("#FB5E2D", SpectralPaint.mix(yellow to 0.5f, red to 0.5f))

    @Test
    fun redAndBlueMakePurple() = assertColorClose("#563B46", SpectralPaint.mix(red to 0.5f, blue to 0.5f))

    @Test
    fun threeColourMix() = assertColorClose("#7F623E", SpectralPaint.mix(yellow to 1f, blue to 1f, red to 1f))

    @Test
    fun unevenFactors() {
        assertColorClose("#C4CD2D", SpectralPaint.mix(yellow to 0.8f, blue to 0.2f))
        assertColorClose("#923535", SpectralPaint.mix(red to 3f, blue to 1f))
    }

    @Test
    fun mixingWithBlack() = assertColorClose("#989638", SpectralPaint.mix(yellow to 0.5f, black to 0.5f))

    @Test
    fun mixingWithWhite() {
        assertColorClose("#6AB0F4", SpectralPaint.mix(blue to 0.5f, white to 0.5f))
        assertColorClose("#F33E42", SpectralPaint.mix(red to 0.7f, white to 0.3f))
    }

    @Test
    fun paletteFromYellowToBlue() {
        val expected = listOf("#FFD21F", "#D0CF2A", "#95C039", "#5CA547", "#278659", "#006F82", "#1F5BD8")
        val actual = SpectralPaint.palette(yellow, blue, 7)
        assertEquals(expected.size, actual.size)
        expected.forEachIndexed { index, hex -> assertColorClose(hex, actual[index]) }
    }

    @Test
    fun outOfGamutPrimariesClipBackToThemselves() {
        for (hex in listOf("#00FF00", "#FF00FF", "#00FFFF", "#FFFF00", "#FF0000", "#0000FF")) {
            assertColorClose(hex, SpectralPaint.mix(color(hex) to 1f))
        }
        val expected = listOf("#FF0000", "#911D1F", "#4A182B", "#2B184B", "#0000FF")
        val actual = SpectralPaint.palette(color("#FF0000"), color("#0000FF"), 5)
        expected.forEachIndexed { index, hex -> assertColorClose(hex, actual[index]) }
    }

    @Test
    fun outOfGamutMixesUseChromaSearch() {
        assertColorClose("#004566", SpectralPaint.mix(color("#0000FF") to 9f, color("#008000") to 1f))
        assertColorClose("#003585", SpectralPaint.mix(color("#0000C8") to 9f, color("#C8FF40") to 1f))
    }
}
