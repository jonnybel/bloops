package dev.jonnybel.bloops

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class NoveltyScaleTest {

    private val dayMillis = 86_400_000L
    private val now = 1_700_000_000_000L

    @Test
    fun newAppWithZeroUsageStartsNearMediumWeight() {
        val weight = applyNoveltyScale(
            rawWeight = 0f,
            firstInstallTimeMillis = now - 60_000L,
            nowMillis = now,
            rangeDays = 30L,
        )
        assertEquals(NOVELTY_MEDIUM_WEIGHT, weight, 0.01f)
    }

    @Test
    fun newAppWithHeavyUsageIsDampedNearMediumWeight() {
        val weight = applyNoveltyScale(
            rawWeight = 1f,
            firstInstallTimeMillis = now - 60_000L,
            nowMillis = now,
            rangeDays = 30L,
        )
        assertEquals(NOVELTY_MEDIUM_WEIGHT, weight, 0.01f)
        assertTrue(weight < 0.5f)
    }

    @Test
    fun outOfRangeRawWeightIsClampedBeforeBlending() {
        val halfLifeDays = noveltyHalfLifeDays(30L)
        val installTime = now - (halfLifeDays * dayMillis).toLong()
        val weightFromClamped = applyNoveltyScale(1f, installTime, now, 30L)
        val weightFromOverOne = applyNoveltyScale(5f, installTime, now, 30L)
        assertEquals(weightFromClamped, weightFromOverOne, 0.0001f)
        assertEquals((1f + NOVELTY_MEDIUM_WEIGHT) * 0.5f, weightFromOverOne, 0.01f)

        val weightFromZero = applyNoveltyScale(0f, installTime, now, 30L)
        val weightFromNegative = applyNoveltyScale(-2f, installTime, now, 30L)
        assertEquals(weightFromZero, weightFromNegative, 0.0001f)
    }

    @Test
    fun isInNoveltyWindowFollowsInstallTimeAndDecayThreshold() {
        assertTrue(isInNoveltyWindow(now - 60_000L, now, 30))
        assertTrue(isInNoveltyWindow(now - 60_000L, now, null))
        assertTrue(isInNoveltyWindow(now - 2L * dayMillis, now, 7))

        assertFalse(isInNoveltyWindow(0L, now, 30))
        assertFalse(isInNoveltyWindow(-100L, now, 30))
        assertFalse(isInNoveltyWindow(now, now, 30))
        assertFalse(isInNoveltyWindow(now + 1_000L, now, 30))
        assertFalse(isInNoveltyWindow(now - 60L * dayMillis, now, 30))
        assertFalse(isInNoveltyWindow(now - 60L * dayMillis, now, null))
    }

    @Test
    fun oldAppConvergesExactlyToRawWeight() {
        val installTime = now - 60L * dayMillis
        for (rangeDays in listOf(7L, 30L, 365L, null)) {
            assertEquals(0f, applyNoveltyScale(0f, installTime, now, rangeDays), 0f)
            assertEquals(0.75f, applyNoveltyScale(0.75f, installTime, now, rangeDays), 0f)
            assertEquals(1f, applyNoveltyScale(1f, installTime, now, rangeDays), 0f)
        }
    }

    @Test
    fun decayScalesWithRangeDays() {
        val installTime = now - 3L * dayMillis
        val raw = 0.9f
        val weekWeight = applyNoveltyScale(raw, installTime, now, 7L)
        val monthWeight = applyNoveltyScale(raw, installTime, now, 30L)
        val allTimeWeight = applyNoveltyScale(raw, installTime, now, null)

        val weekDist = abs(raw - weekWeight)
        val monthDist = abs(raw - monthWeight)
        val allTimeDist = abs(raw - allTimeWeight)

        assertTrue("week ($weekWeight) should be much closer to raw ($raw) than month ($monthWeight)", weekDist < monthDist * 0.5f)
        assertTrue("week ($weekWeight) should be much closer to raw ($raw) than all-time ($allTimeWeight)", weekDist < allTimeDist * 0.5f)
        assertTrue("month ($monthWeight) should be closer to raw ($raw) than all-time ($allTimeWeight)", monthDist < allTimeDist)
    }

    @Test
    fun invalidOrZeroInstallTimeReturnsRawWeight() {
        assertEquals(0.8f, applyNoveltyScale(0.8f, 0L, now, 30L), 0f)
        assertEquals(0.8f, applyNoveltyScale(0.8f, -100L, now, 30L), 0f)
        assertEquals(0.8f, applyNoveltyScale(0.8f, now, now, 30L), 0f)
        assertEquals(0.8f, applyNoveltyScale(0.8f, now + 1_000L, now, 30L), 0f)
    }
}
