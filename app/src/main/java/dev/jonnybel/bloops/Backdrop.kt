package dev.jonnybel.bloops

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Matrix
import android.graphics.RuntimeShader
import android.graphics.Shader
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.ShaderBrush
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
class Backdrop {

    private val shader = RuntimeShader(BACKDROP_SHADER)

    val brush: Brush = ShaderBrush(shader)

    private var foil: Bitmap? = null
    private val flatFoil = Bitmap.createBitmap(intArrayOf(FLAT_FOIL), 1, 1, Bitmap.Config.ARGB_8888)
    private var foilShown: Bitmap? = null
    private var shownFlatScale = -1f
    private var foilWidth = 0
    private var foilHeight = 0
    private var shownDark: Boolean? = null

    suspend fun bake(width: Int, height: Int) {
        if (width <= 0 || height <= 0) return
        if (width == foilWidth && height == foilHeight && foil != null) return
        val baked = withContext(Dispatchers.Default) {
            bakeFoil((width / FOIL_SCALE).toInt() + 1, (height / FOIL_SCALE).toInt() + 1)
        }
        foilWidth = width
        foilHeight = height
        foil = baked
    }

    fun show(width: Float, height: Float, dark: Boolean, reveal: Float) {
        if (width <= 0f || height <= 0f) return
        shader.setFloatUniform("reveal", reveal)
        val current = foil ?: flatFoil
        val flatScale = if (current === flatFoil) max(width, height) else FOIL_SCALE
        if (current !== foilShown || (current === flatFoil && flatScale != shownFlatScale)) {
            foilShown = current
            shownFlatScale = flatScale
            val foilShader = smooth(current)
            foilShader.setLocalMatrix(Matrix().apply { setScale(flatScale, flatScale) })
            shader.setInputShader("foil", foilShader)
        }
        if (dark != shownDark) {
            shownDark = dark
            shader.setFloatUniform("dark", if (dark) 1f else 0f)
        }
    }

    private fun smooth(bitmap: Bitmap) = BitmapShader(bitmap, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP).apply {
        filterMode = BitmapShader.FILTER_MODE_LINEAR
    }

    fun update(swayX: Float, swayY: Float, wakes: FloatArray, wakeRadii: FloatArray, taps: FloatArray, glow: Float, light: ShineLight) {
        shader.setFloatUniform("glow", glow)
        shader.setFloatUniform("taps", taps)
        shader.setFloatUniform("sway", swayX, swayY)
        shader.setFloatUniform("wakes", wakes)
        shader.setFloatUniform("wakeRadius", wakeRadii)
        shader.setFloatUniform("up", light.upX, light.upY, light.upZ)
        shader.setFloatUniform("halfway", light.halfway)
    }
}

private suspend fun bakeFoil(width: Int, height: Int): Bitmap = coroutineScope {
    val heights = FloatArray(width * height)
    val films = FloatArray(width * height)
    val workers = Runtime.getRuntime().availableProcessors().coerceAtLeast(1)
    (0 until workers).map { worker ->
        async(Dispatchers.Default) {
            for (row in worker until height step workers) {
                ensureActive()
                for (column in 0 until width) {
                    val qx = column * FOIL_SCALE / 450f
                    val qy = row * FOIL_SCALE / 450f
                    val warpX = fbm(qx * 1.2f, qy * 1.2f)
                    val warpY = fbm(qx * 1.2f + 5.2f, qy * 1.2f + 1.3f)
                    heights[row * width + column] = noise(qx + 1.2f * warpX, qy + 1.2f * warpY)
                    films[row * width + column] = fbm(qx * 0.7f + 2.0f * warpY, qy * 0.7f - 1.1f)
                }
            }
        }
    }.awaitAll()
    val pixels = IntArray(width * height)
    for (row in 0 until height) for (column in 0 until width) {
        val left = heights[row * width + max(column - 1, 0)]
        val right = heights[row * width + min(column + 1, width - 1)]
        val above = heights[max(row - 1, 0) * width + column]
        val below = heights[min(row + 1, height - 1) * width + column]
        val slopeX = ((right - left) * FOIL_STEEPNESS * 0.5f + 0.5f).coerceIn(0f, 1f)
        val slopeY = ((below - above) * FOIL_STEEPNESS * 0.5f + 0.5f).coerceIn(0f, 1f)
        val film = films[row * width + column].coerceIn(0f, 1f)
        pixels[row * width + column] = (0xFF shl 24) or
            ((slopeX * 255f).toInt() shl 16) or
            ((slopeY * 255f).toInt() shl 8) or
            (film * 255f).toInt()
    }
    Bitmap.createBitmap(pixels, width, height, Bitmap.Config.ARGB_8888)
}

private fun fract(value: Float) = value - floor(value)

private fun hash(x: Float, y: Float): Float {
    var a = fract(x * 0.1031f)
    var b = fract(y * 0.1031f)
    var c = fract(x * 0.1031f)
    val dot = a * (b + 33.33f) + b * (c + 33.33f) + c * (a + 33.33f)
    a += dot; b += dot; c += dot
    return fract((a + b) * c)
}

private fun noise(x: Float, y: Float): Float {
    val ix = floor(x)
    val iy = floor(y)
    val fx = x - ix
    val fy = y - iy
    val ux = fx * fx * (3f - 2f * fx)
    val uy = fy * fy * (3f - 2f * fy)
    return mix(mix(hash(ix, iy), hash(ix + 1f, iy), ux), mix(hash(ix, iy + 1f), hash(ix + 1f, iy + 1f), ux), uy)
}

private fun fbm(x: Float, y: Float) =
    0.6f * noise(x, y) + 0.3f * noise(x * 2.03f + 4.7f, y * 2.03f + 4.7f) + 0.1f * noise(x * 4.01f - 2.3f, y * 4.01f - 2.3f)

private fun mix(from: Float, to: Float, amount: Float) = from + (to - from) * amount

private const val FOIL_SCALE = 2f
private const val FOIL_STEEPNESS = 14f
private const val FLAT_FOIL = 0xFF80807F.toInt()

private const val BACKDROP_SHADER = """
uniform shader foil;
uniform float glow;
uniform float reveal;
uniform float dark;
uniform float2 sway;
uniform float4 wakes[$WAKES];
uniform float wakeRadius[$WAKES];
uniform float4 taps[$TAPS];
uniform float3 up;
uniform float3 halfway;

const float TAU = 6.2831853;

float hash(float2 p) {
    float3 p3 = fract(float3(p.xyx) * 0.1031);
    p3 += dot(p3, p3.yzx + 33.33);
    return fract((p3.x + p3.y) * p3.z);
}

half4 main(float2 fragCoord) {
    float2 offset = sway;
    for (int i = 0; i < $WAKES; i++) {
        float radius = wakeRadius[i];
        if (radius > 0.0) {
            float2 d = fragCoord - wakes[i].xy;
            offset += wakes[i].zw * exp(-dot(d, d) / (radius * radius));
        }
    }
    for (int i = 0; i < $TAPS; i++) {
        float4 tap = taps[i];
        if (tap.w > 0.0) {
            float2 d = fragCoord - tap.xy;
            float distance = max(length(d), 1.0);
            float behind = (distance - tap.z) / 34.0;
            offset += d / distance * tap.w * 16.0 * sin(behind * 2.4) * exp(-behind * behind);
        }
    }
    float2 p = fragCoord - offset;

    float4 baked = foil.eval(p);
    float4 foilSample = mix(float4(0.5, 0.5, 0.5, 1.0), baked, smoothstep(0.0, 1.0, reveal * 1.6 - 0.6 * baked.b));
    float2 slope = (foilSample.rg - 0.5) * 2.0 + 0.011 * offset;
    float3 surface = normalize(float3(-slope, 1.0));
    float facing = surface.z;
    float3 reflected = float3(2.0 * facing * surface.xy, 2.0 * facing * facing - 1.0);
    float elevation = dot(reflected, up);
    float sheen = pow(max(dot(surface, halfway), 0.0), 24.0);
    float3 film = 0.5 + 0.5 * cos(TAU * (2.6 * foilSample.b + 1.6 * (1.0 - facing) + 0.35 * (up.x + 0.6 * up.y) + float3(0.0, 0.33, 0.67)));
    float grain = hash(floor(fragCoord * 0.5)) - 0.5;

    float3 color;
    if (dark > 0.5) {
        float3 metal = mix(float3(0.025, 0.022, 0.035), float3(0.13, 0.12, 0.17), smoothstep(-0.5, 0.7, elevation));
        color = metal * mix(float3(1.0), film * 1.4, 0.45) + sheen * float3(0.13, 0.12, 0.17) + 0.006 * grain;
    } else {
        float3 silver = mix(float3(0.55, 0.55, 0.62), float3(0.895, 0.895, 0.94), smoothstep(-0.5, 0.7, elevation));
        color = silver * mix(float3(1.0), 0.654 + 0.522 * film, 0.605) + sheen * 0.1 + 0.006 * grain;
    }
    float3 vivid = mix(float3(dot(color, float3(0.3, 0.59, 0.11))), color, 1.0 + 0.8 * glow);
    color = vivid * (1.0 + (dark > 0.5 ? 2.2 : 0.3) * glow) + 0.05 * glow;
    return half4(half3(clamp(color, 0.0, 1.0)), 1.0);
}
"""
