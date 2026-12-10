package dev.jonnybel.bloops

import kotlin.math.cos
import kotlin.math.exp

const val SQUISH_SECONDS = 0.65f
const val SQUISH_OPEN_MS = 185L

fun pressSquish(elapsedSeconds: Float): Pair<Float, Float> {
    if (elapsedSeconds < 0f || elapsedSeconds > SQUISH_SECONDS) return 1f to 1f
    if (elapsedSeconds < 0.11f) {
        val p = elapsedSeconds / 0.11f
        val e = 1f - (1f - p) * (1f - p)
        return (1f + 0.18f * e) to (1f - 0.20f * e)
    }
    val dt = elapsedSeconds - 0.11f
    val wave = exp(-6.5f * dt) * cos(24f * dt)
    return (1f + 0.18f * wave) to (1f - 0.20f * wave)
}
