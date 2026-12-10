package dev.jonnybel.bloops

import kotlin.math.pow

const val NOVELTY_MEDIUM_WEIGHT = 0.32f
private const val MILLIS_PER_DAY = 86_400_000f
private const val NOVELTY_THRESHOLD = 0.01f

fun noveltyHalfLifeDays(rangeDays: Long?): Float = when (rangeDays) {
    null -> 7f
    else -> (rangeDays * 0.12f).coerceIn(1f, 7f)
}

private fun noveltyFactor(
    firstInstallTimeMillis: Long,
    nowMillis: Long,
    rangeDays: Long?,
): Float {
    if (firstInstallTimeMillis <= 0L || nowMillis <= firstInstallTimeMillis) return 0f
    val ageDays = (nowMillis - firstInstallTimeMillis).toFloat() / MILLIS_PER_DAY
    return 0.5f.pow(ageDays / noveltyHalfLifeDays(rangeDays))
}

fun isInNoveltyWindow(
    firstInstallTimeMillis: Long,
    nowMillis: Long,
    rangeDays: Long?,
): Boolean = noveltyFactor(firstInstallTimeMillis, nowMillis, rangeDays) >= NOVELTY_THRESHOLD

fun isInNoveltyWindow(
    firstInstallTimeMillis: Long,
    nowMillis: Long,
    rangeDays: Int,
): Boolean = isInNoveltyWindow(firstInstallTimeMillis, nowMillis, rangeDays.toLong())

fun applyNoveltyScale(
    rawWeight: Float,
    firstInstallTimeMillis: Long,
    nowMillis: Long,
    rangeDays: Long?,
): Float {
    val clampedRaw = rawWeight.coerceIn(0f, 1f)
    val novelty = noveltyFactor(firstInstallTimeMillis, nowMillis, rangeDays)
    if (novelty < NOVELTY_THRESHOLD) return clampedRaw
    return (clampedRaw * (1f - novelty) + NOVELTY_MEDIUM_WEIGHT * novelty).coerceIn(0f, 1f)
}
