package dev.jonnybel.bloops

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.RuntimeShader
import android.graphics.Shader
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.ShaderBrush
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

internal const val RING = 20
internal const val OUTLINE_SEGMENTS = RING * 2
internal const val WAKES = 6
internal const val TAPS = 3

class ShineLight {
    var upX = 0f
    var upY = -1f
    var upZ = 0f
    val sun = FloatArray(3)
    val halfway = FloatArray(3)

    init {
        aim()
    }

    fun aim() {
        normalizeInto(sun, upX + SUN_FROM_LEFT, upY + SUN_FROM_TOP, upZ + SUN_TOWARD_VIEWER)
        normalizeInto(halfway, sun[0], sun[1], sun[2] + 1f)
    }

    private fun normalizeInto(target: FloatArray, x: Float, y: Float, z: Float) {
        val length = sqrt(x * x + y * y + z * z).coerceAtLeast(0.0001f)
        target[0] = x / length
        target[1] = y / length
        target[2] = z / length
    }
}

private const val SUN_TOWARD_VIEWER = 0.8f
private const val SUN_FROM_LEFT = -0.45f
private const val SUN_FROM_TOP = -0.2f

class PaintSurface(rampColors: IntArray, seed: Float, patchColors: IntArray = rampColors, patchThreshold: Float = 2f, lite: Boolean = false) {

    private val shader = RuntimeShader(if (lite) LITE_PAINT_SHADER else PAINT_SHADER)

    val brush: Brush = ShaderBrush(shader)

    init {
        require(rampColors.isNotEmpty())
        val rampBitmap = Bitmap.createBitmap(rampColors, rampColors.size, 1, Bitmap.Config.ARGB_8888)
        val rampShader = BitmapShader(rampBitmap, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
        rampShader.filterMode = BitmapShader.FILTER_MODE_LINEAR
        shader.setInputShader("ramp", rampShader)
        shader.setFloatUniform("rampSize", rampColors.size.toFloat())
        shader.setFloatUniform("seed", seed)
        val patchBitmap = Bitmap.createBitmap(patchColors, patchColors.size, 1, Bitmap.Config.ARGB_8888)
        shader.setInputShader("patchRamp", BitmapShader(patchBitmap, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP).apply {
            filterMode = BitmapShader.FILTER_MODE_LINEAR
        })
        shader.setFloatUniform("patchSize", patchColors.size.toFloat())
        shader.setFloatUniform("patchThreshold", patchThreshold)
        shader.setFloatUniform("shineMode", 0f)
        shader.setFloatUniform("lift", 0f)
        shader.setFloatUniform("up", 0f, -1f, 0f)
        shader.setFloatUniform("sun", 0f, -0.78f, 0.62f)
        shader.setFloatUniform("halfway", 0f, -0.45f, 0.89f)
    }

    private var lastRadius = -1f
    private var lastShine = Shine.OFF

    private var lastLift = 0f

    fun lift(amount: Float) {
        if (amount == lastLift) return
        lastLift = amount
        shader.setFloatUniform("lift", amount)
    }

    fun shine(mode: Shine, light: ShineLight) {
        if (mode != lastShine) {
            lastShine = mode
            shader.setFloatUniform("shineMode", mode.level)
        }
        if (mode == Shine.OFF) return
        shader.setFloatUniform("up", light.upX, light.upY, light.upZ)
        shader.setFloatUniform("sun", light.sun)
        shader.setFloatUniform("halfway", light.halfway)
    }

    fun touches(wakes: FloatArray, wakeRadii: FloatArray, taps: FloatArray) {
        shader.setFloatUniform("wakes", wakes)
        shader.setFloatUniform("wakeRadius", wakeRadii)
        shader.setFloatUniform("taps", taps)
    }

    fun setOutline(edge: FloatArray) {
        shader.setFloatUniform("outline", edge)
    }

    fun update(
        centerX: Float,
        centerY: Float,
        radius: Float,
        angle: Float,
        deformA: Float,
        deformB: Float,
        deformC: Float,
        deformD: Float,
    ) {
        val safeRadius = radius.coerceAtLeast(1f)
        if (safeRadius != lastRadius) {
            lastRadius = safeRadius
            shader.setFloatUniform("radius", safeRadius)
            shader.setFloatUniform("ridgeFrequency", (safeRadius / 14f).coerceIn(3f, 22f))
            shader.setFloatUniform("detail", smoothstep(24f, 160f, safeRadius))
        }
        val determinant = (deformA * deformD - deformB * deformC).takeIf { kotlin.math.abs(it) > 0.0001f } ?: 1f
        val inverseA = deformD / determinant
        val inverseB = -deformB / determinant
        val inverseC = -deformC / determinant
        val inverseD = deformA / determinant
        val c = cos(angle)
        val s = sin(angle)
        shader.setFloatUniform(
            "toLocal",
            c * inverseA + s * inverseC,
            c * inverseB + s * inverseD,
            -s * inverseA + c * inverseC,
            -s * inverseB + c * inverseD,
        )
        shader.setFloatUniform("center", centerX, centerY)
    }
}


private const val SHINE_UNIFORMS = """
uniform shader ramp;
uniform float rampSize;
uniform shader patchRamp;
uniform float patchSize;
uniform float patchThreshold;
uniform float seed;
uniform float2 center;
uniform float radius;
uniform float4 toLocal;
uniform float ridgeFrequency;
uniform float detail;
uniform float shineMode;
uniform float3 up;
uniform float3 sun;
uniform float3 halfway;
uniform float lift;

const float TAU = 6.2831853;
const float CHROME_DOME = 0.45;
const float PATCH_SOFTNESS = 0.2;
const float MIX_SPREAD = 0.65;
const float CHROME_CONTRAST = 0.6;

float2 toScreen(float2 localGradient) {
    return float2(toLocal.x * localGradient.x + toLocal.z * localGradient.y, toLocal.y * localGradient.x + toLocal.w * localGradient.y);
}

float hash(float2 p) {
    float3 p3 = fract(float3(p.xyx) * 0.1031);
    p3 += dot(p3, p3.yzx + 33.33);
    return fract((p3.x + p3.y) * p3.z);
}

// AGSL has no dFdx/dFdy, so normals come from noise that returns its own gradient: (value, d/dx, d/dy).
float3 noiseWithGradient(float2 p) {
    float2 i = floor(p);
    float2 f = fract(p);
    float2 u = f * f * f * (f * (f * 6.0 - 15.0) + 10.0);
    float2 du = 30.0 * f * f * (f * (f - 2.0) + 1.0);
    float a = hash(i);
    float b = hash(i + float2(1.0, 0.0));
    float c = hash(i + float2(0.0, 1.0));
    float d = hash(i + float2(1.0, 1.0));
    float k1 = b - a;
    float k2 = c - a;
    float k4 = a - b - c + d;
    return float3(a + k1 * u.x + k2 * u.y + k4 * u.x * u.y,
                  du * float2(k1 + k4 * u.y, k2 + k4 * u.x));
}

float3 withPatches(float3 paint, float patchNoise) {
    float coverage = smoothstep(patchThreshold - PATCH_SOFTNESS, patchThreshold + PATCH_SOFTNESS, patchNoise);
    if (coverage <= 0.0) return paint;
    float3 patchColor = patchRamp.eval(float2(coverage * (patchSize - 1.0) + 0.5, 0.5)).rgb;
    return mix(paint, patchColor, smoothstep(0.0, 0.35, coverage));
}

float3 applyShine(float3 color, float3 paint, float2 chromeSlope, float filmNoise, float paintMix, float sheenNoise) {
    float3 surface = normalize(float3(-chromeSlope, 1.0));
    float facing = surface.z;
    float fresnel = pow(max(1.0 - facing, 0.0), 3.0);
    float highlight = pow(max(dot(surface, halfway), 0.0), 120.0);
    float3 reflected = float3(2.0 * facing * surface.xy, 2.0 * facing * facing - 1.0);
    float filmPhase = 0.55 + 0.9 * filmNoise + 0.35 * paintMix + 1.2 * (1.0 - facing) + 0.5 * (up.x + 0.6 * up.y);
    float3 film = 0.5 + 0.5 * cos(TAU * (filmPhase + float3(0.0, 0.33, 0.67)));
    float highlightStrength = 0.5;
    if (shineMode > 2.5) {
        float elevation = dot(reflected, up);
        float3 sky = mix(float3(1.0, 0.98, 1.0), float3(0.42, 0.50, 1.0), smoothstep(0.0, 0.75, elevation));
        float3 ground = mix(float3(0.16, 0.10, 0.24), float3(0.45, 0.30, 0.55), smoothstep(0.0, 0.8, -elevation));
        float3 environment = mix(float3(0.62, 0.58, 0.72), mix(ground, sky, smoothstep(-0.3, 0.3, elevation)), CHROME_CONTRAST);
        float softbox = pow(max(dot(reflected, sun), 0.0), 40.0);
        float brightness = dot(environment, float3(0.3, 0.59, 0.11));
        float3 tint = mix(paint * 1.4 + 0.06, film, 0.3);
        color = mix(color, brightness * tint * 1.35 + softbox * 0.7, 0.45);
        highlightStrength = 0.4;
    } else if (shineMode > 1.5) {
        float sheen = 0.25 + 0.55 * fresnel + 0.2 * smoothstep(0.4, 0.9, sheenNoise);
        color = mix(color, color * 0.55 + film * 0.6, sheen);
    } else {
        highlightStrength = 0.55;
    }
    return color + highlight * highlightStrength + fresnel * 0.12 * (shineMode > 1.5 ? film : float3(1.0));
}
"""

private const val LITE_PAINT_SHADER = SHINE_UNIFORMS + """
half4 main(float2 fragCoord) {
    float2 d = (fragCoord - center) / radius;
    float2 p = float2(toLocal.x * d.x + toLocal.y * d.y, toLocal.z * d.x + toLocal.w * d.y);
    float2 seedOffset = mod(seed * float2(17.13, 31.71), 97.0);
    float seedPhase = fract(seed * 0.6180339);

    float3 swirl = noiseWithGradient(p * 1.6 + seedOffset);
    float strokeCoord = p.y + 0.5 * swirl.x;
    float2 gradStroke = float2(0.0, 1.0) + 0.8 * swirl.yz;
    float3 bristle = noiseWithGradient(float2(strokeCoord * ridgeFrequency, p.x * 1.4 + seedOffset.x));
    float paintMix = smoothstep(0.1, 0.9, 0.6 * swirl.x + 0.25 * (p.y * 0.5 + 0.5) + 0.3 * (bristle.x - 0.5) + 0.2 * seedPhase);
    paintMix = 0.5 + (paintMix - 0.5) * MIX_SPREAD;
    float3 paint = ramp.eval(float2(paintMix * (rampSize - 1.0) + 0.5, 0.5)).rgb;
    paint = withPatches(paint, noiseWithGradient(float2(strokeCoord * 3.2, p.x * 2.4) + seedOffset.yx + 3.7).x);

    float distanceFromCenter = max(length(p), 0.001);
    float rim = clamp((1.0 - distanceFromCenter) / 0.3, 0.0, 1.0);
    float2 inward = -p / distanceFromCenter;
    float2 gradHeight = 0.2 * bristle.y * gradStroke + float2(0.2 / ridgeFrequency * 1.4 * bristle.z, 0.0)
        - 0.2 * p + 0.5 * rim * (1.0 - rim) * inward;
    float2 slope = toScreen(gradHeight);

    float3 normal = normalize(float3(-slope, 1.0));
    bool shining = shineMode > 0.5;
    float3 light = shining ? sun : normalize(float3(-0.55, -0.65, 0.75));
    float3 lightHalfway = shining ? halfway : normalize(light + float3(0.0, 0.0, 1.0));
    float shade = (1.04 + 0.3 * (dot(normal, light) - light.z)) * mix(0.85, 1.0, smoothstep(0.0, 0.5, rim));
    float specular = pow(max(dot(normal, lightHalfway), 0.0), 48.0) * 0.15 * mix(0.3, 1.0, smoothstep(0.45, 0.8, bristle.x));
    float grain = hash(floor(fragCoord * 0.5) + seedOffset) - 0.5;
    float3 color = paint * shade * (1.0 + 0.02 * grain) + specular * float3(1.0, 0.98, 0.93);

    if (shining) {
        color = applyShine(color, paint, 0.5 * slope + toScreen(-2.0 * CHROME_DOME * p), swirl.x, paintMix, swirl.x);
    }
    color = mix(color, float3(1.0), lift);
    return half4(half3(clamp(color, 0.0, 1.0)), 1.0);
}
"""

private const val PAINT_SHADER = SHINE_UNIFORMS + """
const float BEVEL_PIXELS = 22.0;
const float TOUCH_SLOPE = 0.015;
const float CHROME_RIM_WIDTH = 0.5;
const float CHROME_TEXTURE = 0.3;
uniform float2 outline[${OUTLINE_SEGMENTS + 1}];
uniform float4 wakes[$WAKES];
uniform float wakeRadius[$WAKES];
uniform float4 taps[$TAPS];

float2 touchOffset(float2 point) {
    float2 offset = float2(0.0);
    for (int i = 0; i < $WAKES; i++) {
        float reach = wakeRadius[i];
        if (reach > 0.0) {
            float2 d = point - wakes[i].xy;
            offset += wakes[i].zw * exp(-dot(d, d) / (reach * reach));
        }
    }
    for (int i = 0; i < $TAPS; i++) {
        float4 tap = taps[i];
        if (tap.w > 0.0) {
            float2 d = point - tap.xy;
            float distance = max(length(d), 1.0);
            float behind = (distance - tap.z) / 34.0;
            offset += d / distance * tap.w * 16.0 * sin(behind * 2.4) * exp(-behind * behind);
        }
    }
    return offset;
}

float2 hashPair(float2 p) {
    float3 p3 = fract(float3(p.xyx) * float3(0.1031, 0.1030, 0.0973));
    p3 += dot(p3, p3.yzx + 33.33);
    return fract((p3.xx + p3.yz) * p3.zy);
}

float2 noisePairWithGradient(float2 p, out float4 gradient) {
    float2 i = floor(p);
    float2 f = fract(p);
    float2 u = f * f * (3.0 - 2.0 * f);
    float2 du = 6.0 * f * (1.0 - f);
    float2 a = hashPair(i);
    float2 b = hashPair(i + float2(1.0, 0.0));
    float2 c = hashPair(i + float2(0.0, 1.0));
    float2 d = hashPair(i + float2(1.0, 1.0));
    float2 k1 = b - a;
    float2 k2 = c - a;
    float2 k4 = a - b - c + d;
    float2 alongX = du.x * (k1 + k4 * u.y);
    float2 alongY = du.y * (k2 + k4 * u.x);
    gradient = float4(alongX.x, alongY.x, alongX.y, alongY.y);
    return a + k1 * u.x + k2 * u.y + k4 * u.x * u.y;
}

float2 fbmPair(float2 p, int octaveCount, out float4 gradient) {
    float2 sum = float2(0.0);
    float4 gradientSum = float4(0.0);
    float amplitude = 0.5;
    float frequency = 1.0;
    float total = 0.0;
    for (int octave = 0; octave < 3; octave++) {
        if (octave >= octaveCount) break;
        float4 octaveGradient;
        float2 n = noisePairWithGradient(p * frequency + float2(float(octave) * 7.31, float(octave) * 3.17), octaveGradient);
        sum += amplitude * n;
        gradientSum += amplitude * frequency * octaveGradient;
        total += amplitude;
        frequency *= 2.03;
        amplitude *= 0.5;
    }
    gradient = gradientSum / total;
    return sum / total;
}

half4 main(float2 fragCoord) {
    float2 touched = touchOffset(fragCoord);
    float2 d = (fragCoord - touched - center) / radius;
    float2 p = float2(toLocal.x * d.x + toLocal.y * d.y, toLocal.z * d.x + toLocal.w * d.y);

    float2 seedOffset = mod(seed * float2(17.13, 31.71), 97.0);
    float seedPhase = fract(seed * 0.6180339);
    float warpAmount = 1.9;

    float2 stretch = float2(0.9, 1.6);
    float2 q = p * stretch;

    float4 gradientW1;
    float2 w1 = fbmPair(q * 1.3 + seedOffset, 1, gradientW1);
    float2 gradW1x = gradientW1.xy * 1.3 * stretch;
    float2 gradW1y = gradientW1.zw * 1.3 * stretch;

    float2 warped = q + warpAmount * w1;
    float2 jacobianRow0 = float2(stretch.x, 0.0) + warpAmount * gradW1x;
    float2 jacobianRow1 = float2(0.0, stretch.y) + warpAmount * gradW1y;

    float4 gradientW2;
    float2 w2 = fbmPair(warped + float2(1.7, 9.2) + seedOffset.yx, 2, gradientW2);
    float2 gradW2x = gradientW2.x * jacobianRow0 + gradientW2.y * jacobianRow1;
    float2 gradW2y = gradientW2.z * jacobianRow0 + gradientW2.w * jacobianRow1;

    float foldScale = mix(0.5, 1.0, detail);
    float phase = (p.y * 0.9 + 1.9 * w2.x + 1.1 * w2.y) * foldScale + seedPhase;
    float2 gradPhase = (float2(0.0, 0.9) + 1.9 * gradW2x + 1.1 * gradW2y) * foldScale;
    float2 gradPhaseTamed = gradPhase / (1.0 + 0.3 * length(gradPhase));

    float strokeCoord = p.y + 0.45 * w1.x + 0.2 * w1.y;
    float2 gradStroke = float2(0.0, 1.0) + 0.45 * gradW1x + 0.2 * gradW1y;

    float3 bristle1 = noiseWithGradient(float2(strokeCoord * ridgeFrequency, p.x * 1.4 + seedOffset.x));
    float bristle = bristle1.x;
    float bristleAcross = bristle1.y * ridgeFrequency;
    float bristleAlong = bristle1.z * 1.4;
    float2 gradBristle = bristleAcross * gradStroke + float2(bristleAlong, 0.0);

    float folds = sin(TAU * phase);
    float body = (w2.y - 0.5) * 2.4 + (w1.x - 0.5) * 1.2;
    float smear = smoothstep(0.36, 0.72, w1.y);
    float dragged = (bristle - 0.5) * mix(0.3, 1.2, detail) * (1.0 + 3.0 * smear);
    float sharpness = mix(0.95, 0.6, smear);
    float paintMix = smoothstep(-1.0, 1.0, clamp((1.15 * folds + body + dragged) * sharpness, -1.0, 1.0));
    float streakTone = smoothstep(0.3, 0.7, bristle1.x);
    paintMix = mix(paintMix, streakTone, 0.45 * smear * (0.4 + 0.6 * detail));

    float bristleHeight = detail * 0.28 / ridgeFrequency;
    float foldHeight = 0.012;
    float lumpHeight = 0.05;
    float domeHeight = 0.1;
    float edgeDistance = 1000.0;
    float2 inward = float2(0.0, 1.0);
    for (int i = 0; i < $OUTLINE_SEGMENTS; i++) {
        float2 edgeStart = outline[i];
        float2 edgeEnd = outline[i + 1];
        float turn = edgeStart.x * edgeEnd.y - edgeStart.y * edgeEnd.x;
        if ((edgeStart.x * fragCoord.y - edgeStart.y * fragCoord.x) * turn >= 0.0 &&
            (fragCoord.x * edgeEnd.y - fragCoord.y * edgeEnd.x) * turn >= 0.0) {
            float2 along = edgeEnd - edgeStart;
            float2 normal = float2(along.y, -along.x) / max(length(along), 0.0001);
            if (dot(normal, edgeStart) > 0.0) normal = -normal;
            edgeDistance = dot(fragCoord - edgeStart, normal);
            inward = normal;
        }
    }
    float bevelPixels = min(BEVEL_PIXELS, radius * 0.2);
    float rim = clamp(edgeDistance / bevelPixels, 0.0, 1.0);
    float bevelSlope = 0.42 * rim * (1.0 - rim) * radius / bevelPixels;

    float2 gradHeight = bristleHeight * gradBristle
        + foldHeight * TAU * cos(TAU * phase) * gradPhaseTamed
        + lumpHeight * gradW2x
        - domeHeight * 2.0 * p;

    float2 slope = float2(toLocal.x * gradHeight.x + toLocal.z * gradHeight.y, toLocal.y * gradHeight.x + toLocal.w * gradHeight.y);
    slope += bevelSlope * inward + TOUCH_SLOPE * touched;
    float3 normal = normalize(float3(-slope, 1.0));
    bool shining = shineMode > 0.5;
    float3 light = shining ? sun : normalize(float3(-0.55, -0.65, 0.75));
    float3 lightHalfway = shining ? halfway : normalize(light + float3(0.0, 0.0, 1.0));

    float diffuse = dot(normal, light);
    float shade = (1.04 + 0.3 * (diffuse - light.z)) * mix(0.82, 1.0, smoothstep(0.0, 0.45, rim));
    float groove = mix(1.0, mix(0.96, 1.03, bristle), detail);
    float gloss = mix(0.25, 1.0, smoothstep(0.45, 0.8, bristle));
    float specular = pow(max(dot(normal, lightHalfway), 0.0), 48.0) * 0.2 * gloss * mix(0.35, 1.0, detail);

    float grain = hash(floor(fragCoord * 0.5) + seedOffset) - 0.5;
    float weave = sin(fragCoord.x * 1.9) * sin(fragCoord.y * 1.9);
    float grainShade = 1.0 + detail * (0.025 * grain + 0.01 * weave);

    paintMix = 0.5 + (paintMix - 0.5) * MIX_SPREAD;
    float3 paint = ramp.eval(float2(paintMix * (rampSize - 1.0) + 0.5, 0.5)).rgb;
    paint = withPatches(paint, 0.5 * noiseWithGradient(warped * 1.8 + seedOffset.yx + 3.7).x + 0.5 * noiseWithGradient(float2(strokeCoord * 3.2, p.x * 1.3) + seedOffset).x);
    float3 color = paint * shade * groove * grainShade + specular * float3(1.0, 0.98, 0.93);

    if (shining) {
        float chromeBevelPixels = bevelPixels * CHROME_RIM_WIDTH;
        float chromeRim = clamp(edgeDistance / chromeBevelPixels, 0.0, 1.0);
        float chromeBevelSlope = 0.6 * chromeRim * (1.0 - chromeRim) * radius / chromeBevelPixels;
        float2 chromeSlope = CHROME_TEXTURE * (slope - bevelSlope * inward) + chromeBevelSlope * inward + toScreen(-2.0 * CHROME_DOME * p);
        color = applyShine(color, paint, chromeSlope, w2.x, paintMix, w1.y);
    }
    color = mix(color, float3(1.0), lift);
    return half4(half3(clamp(color, 0.0, 1.0)), 1.0);
}
"""
