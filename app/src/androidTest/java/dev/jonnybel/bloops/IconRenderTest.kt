package dev.jonnybel.bloops

import android.graphics.Bitmap
import android.graphics.ColorSpace
import android.graphics.HardwareRenderer
import android.graphics.Matrix
import android.graphics.PathMeasure
import android.graphics.PixelFormat
import android.graphics.RenderNode
import android.hardware.HardwareBuffer
import android.media.ImageReader
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.Path
import androidx.graphics.shapes.CornerRounding
import androidx.graphics.shapes.Morph
import androidx.graphics.shapes.RoundedPolygon
import androidx.graphics.shapes.circle
import androidx.graphics.shapes.rectangle
import androidx.graphics.shapes.toPath
import androidx.graphics.shapes.transformed
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Ignore
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.sin

@RunWith(AndroidJUnit4::class)
class IconRenderTest {

    private val yellow = 0xFFF5C518.toInt()
    private val blue = 0xFF123E7A.toInt()
    private val red = 0xFFB0193A.toInt()

    private val circle = RoundedPolygon.circle(numVertices = 12)
    private val square = RoundedPolygon.rectangle(width = 1.8f, height = 1.8f, rounding = CornerRounding(0.35f))
    private val triangle = RoundedPolygon(numVertices = 3, radius = 1.3f, rounding = CornerRounding(0.3f))
        .transformed(Matrix().apply { setRotate(-90f) })

    private class Candidate(
        val name: String,
        val main: Int,
        val second: Int,
        val streak: Int,
        val from: RoundedPolygon,
        val to: RoundedPolygon,
        val progress: Float,
        val seed: Int,
        val angle: Float,
        val shine: Shine = Shine.HOLO,
    )

    @Ignore("Manual asset generator")
    @Test
    fun rendersIconCandidates() {
        val output = File(InstrumentationRegistry.getInstrumentation().targetContext.getExternalFilesDir(null), "icon").apply { mkdirs() }
        val candidates = listOf(
            Candidate("g_violet_opal", 0xFF8A4FE8.toInt(), 0xFF3B1677.toInt(), 0xFF3FC8C0.toInt(), circle, square, 0.25f, 0x1F6B3D, 0.25f),
            Candidate("h_lilac_opal", 0xFFC3A6F5.toInt(), 0xFF6B34C8.toInt(), 0xFFF29A7A.toInt(), circle, triangle, 0.2f, 0x4C2A97, -0.15f),
            Candidate("i_night_opal", 0xFF2C0E5A.toInt(), 0xFFB23A9C.toInt(), 0xFF6ADCE6.toInt(), circle, square, 0.4f, 0x6E3B12, 0.05f, Shine.CHROME),
        )
        for (candidate in candidates) {
            for ((background, color) in listOf("light" to Color(0xFFE4E3EC), "dark" to Color(0xFF16141C))) {
                val bitmap = render(candidate, color)
                File(output, "${candidate.name}_$background.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
            }
        }
    }

    @Ignore("Manual asset generator")
    @Test
    fun rendersLauncherIcon() {
        val output = File(InstrumentationRegistry.getInstrumentation().targetContext.getExternalFilesDir(null), "icon").apply { mkdirs() }
        val opal = Candidate("lilac_opal", 0xFFC3A6F5.toInt(), 0xFF6B34C8.toInt(), 0xFFF29A7A.toInt(), circle, triangle, 0.2f, 0x4C2A97, -0.15f)
        for ((name, silhouette) in listOf("ic_launcher_foreground" to false, "ic_launcher_monochrome" to true)) {
            val bitmap = render(opal, Color.Transparent, ADAPTIVE_RADIUS, silhouette)
            File(output, "$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
    }

    @Ignore("Manual asset generator")
    @Test
    fun rendersRoundOpalIcon() {
        val output = File(InstrumentationRegistry.getInstrumentation().targetContext.getExternalFilesDir(null), "icon").apply { mkdirs() }
        val size = ICON_PIXELS
        val center = size / 2f
        val ramp = SpectralPaint.palette(0xFFC3A6F5.toInt(), 0xFF6B34C8.toInt(), 16)
        val middle = ramp[ramp.size / 2]
        val streak = SpectralPaint.mix(middle to 0.35f, 0xFFF29A7A.toInt() to 0.65f)
        val patchRamp = SpectralPaint.palette(SpectralPaint.mix(middle to 0.7f, streak to 0.3f), streak, 8)
        val surface = PaintSurface(ramp, (0x4C2A97 and 0xFFFF) / 65535f, patchRamp, 0.72f)
        surface.shine(Shine.HOLO, ShineLight().apply { upX = -0.3f; upY = -0.9f; upZ = 0.35f; aim() })
        surface.touches(FloatArray(WAKES * 4), FloatArray(WAKES), FloatArray(TAPS * 4))
        val edge = FloatArray(RING * 4 + 2)
        for (i in 0..RING * 2) {
            val angle = 2f * PI.toFloat() * i / (RING * 2)
            edge[i * 2] = kotlin.math.cos(angle) * size * 1.2f
            edge[i * 2 + 1] = kotlin.math.sin(angle) * size * 1.2f
        }
        surface.setOutline(edge)
        surface.update(center, center, size * 0.42f, -0.15f, 1f, 0f, 0f, 1f)

        val opal = RenderNode("opal").apply { setPosition(0, 0, size, size) }
        Canvas(opal.beginRecording()).apply {
            val paint = Paint()
            surface.brush.applyTo(Size(size.toFloat(), size.toFloat()), paint, 1f)
            drawRect(0f, 0f, size.toFloat(), size.toFloat(), paint)
        }
        opal.endRecording()
        File(output, "ic_launcher_opal.png").outputStream().use { capture(opal, size).compress(Bitmap.CompressFormat.PNG, 100, it) }

        val glints = RenderNode("glints").apply { setPosition(0, 0, size, size) }
        Canvas(glints.beginRecording()).apply {
            val star = starBitmap(STAR_PIXELS)
            for ((spotX, spotY, scale) in listOf(Triple(-0.13f, -0.15f, 0.2f), Triple(0.12f, 0.1f, 0.12f))) {
                val glintSize = (size * scale).toInt()
                drawImageRect(
                    star,
                    dstOffset = androidx.compose.ui.unit.IntOffset((center + spotX * size - glintSize / 2f).toInt(), (center + spotY * size - glintSize / 2f).toInt()),
                    dstSize = androidx.compose.ui.unit.IntSize(glintSize, glintSize),
                    paint = Paint(),
                )
            }
        }
        glints.endRecording()
        File(output, "ic_launcher_glints.png").outputStream().use { capture(glints, size).compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Ignore("Manual asset generator")
    @Test
    fun rendersRoundBlobIcon() {
        val output = File(InstrumentationRegistry.getInstrumentation().targetContext.getExternalFilesDir(null), "icon").apply { mkdirs() }
        val size = ICON_PIXELS
        val center = size / 2f
        val radius = size * ROUND_RADIUS
        val ramp = SpectralPaint.palette(0xFFC3A6F5.toInt(), 0xFF6B34C8.toInt(), 16)
        val middle = ramp[ramp.size / 2]
        val streak = SpectralPaint.mix(middle to 0.35f, 0xFFF29A7A.toInt() to 0.65f)
        val patchRamp = SpectralPaint.palette(SpectralPaint.mix(middle to 0.7f, streak to 0.3f), streak, 8)
        val surface = PaintSurface(ramp, (0x4C2A97 and 0xFFFF) / 65535f, patchRamp, 0.72f)
        surface.shine(Shine.HOLO, ShineLight().apply { upX = -0.3f; upY = -0.9f; upZ = 0.35f; aim() })
        surface.touches(FloatArray(WAKES * 4), FloatArray(WAKES), FloatArray(TAPS * 4))
        val edge = FloatArray(RING * 4 + 2)
        for (i in 0..RING * 2) {
            val angle = 2f * PI.toFloat() * i / (RING * 2)
            edge[i * 2] = kotlin.math.cos(angle) * radius
            edge[i * 2 + 1] = kotlin.math.sin(angle) * radius
        }
        surface.setOutline(edge)
        surface.update(center, center, radius, -0.15f, 1f, 0f, 0f, 1f)

        val node = RenderNode("round").apply { setPosition(0, 0, size, size) }
        Canvas(node.beginRecording()).apply {
            val paint = Paint()
            surface.brush.applyTo(Size(size.toFloat(), size.toFloat()), paint, 1f)
            drawCircle(Offset(center, center), radius, paint)
            val light = Offset(center - 0.38f * radius, center - 0.42f * radius)
            val sphere = Size(size.toFloat(), size.toFloat())
            fun layer(brush: Brush, mode: BlendMode, ringRadius: Float = radius) = drawCircle(
                Offset(center, center),
                ringRadius,
                Paint().apply {
                    brush.applyTo(sphere, this, 1f)
                    blendMode = mode
                },
            )
            layer(
                Brush.radialGradient(
                    0f to Color.White,
                    0.3f to Color(0xFFF6F1FC),
                    0.55f to Color(0xFFC4B2E0),
                    0.8f to Color(0xFF7A5FA8),
                    1f to Color(0xFF3E2868),
                    center = light,
                    radius = radius * 1.85f,
                ),
                BlendMode.Multiply,
            )
            layer(
                Brush.radialGradient(
                    0f to Color.White.copy(alpha = 0.42f),
                    0.5f to Color.White.copy(alpha = 0.1f),
                    1f to Color.Transparent,
                    center = light,
                    radius = radius * 0.9f,
                ),
                BlendMode.Screen,
            )
            layer(
                Brush.radialGradient(
                    0f to Color.Transparent,
                    0.7f to Color.Transparent,
                    1f to Color(0xFFB98CF0).copy(alpha = 0.28f),
                    center = Offset(center - 0.25f * radius, center - 0.3f * radius),
                    radius = radius * 1.3f,
                ),
                BlendMode.Screen,
            )
            val star = starBitmap(STAR_PIXELS)
            for ((spotX, spotY, scale) in listOf(Triple(-0.36f, -0.4f, 0.5f), Triple(0.3f, 0.26f, 0.3f))) {
                val glintSize = (radius * scale).toInt()
                drawImageRect(
                    star,
                    dstOffset = androidx.compose.ui.unit.IntOffset((center + spotX * radius - glintSize / 2f).toInt(), (center + spotY * radius - glintSize / 2f).toInt()),
                    dstSize = androidx.compose.ui.unit.IntSize(glintSize, glintSize),
                    paint = Paint().apply { blendMode = BlendMode.Plus },
                )
            }
        }
        node.endRecording()
        File(output, "ic_launcher_round_blob.png").outputStream().use { capture(node, size).compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Ignore("Manual asset generator")
    @Test
    fun rendersGlowUpComparison() {
        val output = File(InstrumentationRegistry.getInstrumentation().targetContext.getExternalFilesDir(null), "glow").apply { mkdirs() }
        val blends = listOf(
            "instagram" to Blend(0.15f, 0.05f, 0.80f),
            "whatsapp" to Blend(0.05f, 0.45f, 0.50f, 0.056f),
            "maps" to Blend(0.30f, 0.70f, 0.00f),
            "youtube" to Blend(0.70f, 0.05f, 0.25f),
            "claude" to Blend(0.14f, 0.60f, 0.26f, 0.056f),
            "chess" to Blend(0.65f, 0.15f, 0.20f),
        )
        for ((name, blend) in blends) for (glow in listOf(false, true)) {
            val bitmap = renderApp(blend, glow, name.hashCode())
            File(output, "${name}_${if (glow) "after" else "before"}.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
    }

    private fun renderApp(blend: Blend, glow: Boolean, seed: Int): Bitmap {
        val paints = mapOf(0 to yellow, 1 to 0xFF0A5BC4.toInt(), 2 to red)
        val ranked = listOf(0 to blend.yellow, 1 to blend.blue, 2 to blend.red).sortedByDescending { it.second }
        val dominant = paints.getValue(ranked[0].first)
        val second = paints.getValue(ranked[1].first)
        val third = paints.getValue(ranked[2].first)
        val progress = ranked[1].second / (ranked[0].second + ranked[1].second)
        val shade = blend.shade
        fun shaded(color: Int) = if (shade > 0f) SpectralPaint.mix(color to 1f - shade, 0xFF000000.toInt() to shade) else color
        fun mix(a: Int, b: Int, t: Float) = if (glow) mixPaints(a, b, t) else SpectralPaint.mix(a to 1f - t, b to t)
        val nearest = progress * 0.3f
        val farthest = minOf(1f, 2f * progress) * 0.85f
        val ramp = IntArray(16) { step ->
            val t = (nearest + (farthest - nearest) * step / 15f).coerceIn(0.0001f, 0.9999f)
            shaded(mix(dominant, second, t))
        }
        val middle = ramp[8]
        val patch = SpectralPaint.mix(middle to 0.55f, shaded(third) to 0.45f)
        val patchRamp = SpectralPaint.palette(SpectralPaint.mix(middle to 0.7f, patch to 0.3f), patch, 8)
        val threshold = if (ranked[2].second < 0.12f) 2f else 0.82f - ranked[2].second
        val candidate = Candidate("app", ramp.first(), ramp.last(), third, circle, square, progress, seed, 0f, Shine.CHROME)
        return render(candidate, Color(0xFFE4E3EC), surface = PaintSurface(ramp, (seed and 0xFFFF) / 65535f, patchRamp, threshold), glints = false)
    }

    private fun render(candidate: Candidate, background: Color, radiusShare: Float = 0.3f, silhouette: Boolean = false, surface: PaintSurface? = null, glints: Boolean = true): Bitmap {
        val size = ICON_PIXELS
        val center = size / 2f
        val radius = size * radiusShare
        val ramp = SpectralPaint.palette(candidate.main, candidate.second, 16)
        val middle = ramp[ramp.size / 2]
        val streak = SpectralPaint.mix(middle to 0.35f, candidate.streak to 0.65f)
        val patchRamp = SpectralPaint.palette(SpectralPaint.mix(middle to 0.7f, streak to 0.3f), streak, 8)
        val surface = surface ?: PaintSurface(ramp, (candidate.seed and 0xFFFF) / 65535f, patchRamp, 0.72f)
        val light = ShineLight().apply {
            upX = -0.3f
            upY = -0.9f
            upZ = 0.35f
            aim()
        }
        surface.shine(candidate.shine, light)
        surface.touches(FloatArray(WAKES * 4), FloatArray(WAKES), FloatArray(TAPS * 4))

        val ring = ringPoints(candidate, radius)
        val edge = FloatArray(RING * 4 + 2)
        for (i in 0 until RING) {
            val previous = ((i + RING - 1) % RING) * 2
            val next = ((i + 1) % RING) * 2
            val startX = (ring[previous] + ring[i * 2]) / 2f
            val startY = (ring[previous + 1] + ring[i * 2 + 1]) / 2f
            edge[i * 4] = startX
            edge[i * 4 + 1] = startY
            edge[i * 4 + 2] = 0.25f * startX + 0.5f * ring[i * 2] + 0.125f * (ring[i * 2] + ring[next])
            edge[i * 4 + 3] = 0.25f * startY + 0.5f * ring[i * 2 + 1] + 0.125f * (ring[i * 2 + 1] + ring[next + 1])
        }
        edge[RING * 4] = edge[0]
        edge[RING * 4 + 1] = edge[1]
        surface.setOutline(edge)
        surface.update(center, center, radius, 0f, 1f, 0f, 0f, 1f)

        val outline = Path().apply {
            moveTo(center + (ring[(RING - 1) * 2] + ring[0]) / 2f, center + (ring[(RING - 1) * 2 + 1] + ring[1]) / 2f)
            for (i in 0 until RING) {
                val next = (i + 1) % RING
                quadraticTo(
                    center + ring[i * 2], center + ring[i * 2 + 1],
                    center + (ring[i * 2] + ring[next * 2]) / 2f, center + (ring[i * 2 + 1] + ring[next * 2 + 1]) / 2f,
                )
            }
            close()
        }

        val node = RenderNode("icon").apply { setPosition(0, 0, size, size) }
        val canvas = Canvas(node.beginRecording())
        canvas.drawRect(0f, 0f, size.toFloat(), size.toFloat(), Paint().apply { color = background })
        if (silhouette) {
            canvas.drawPath(outline, Paint().apply { color = Color.White })
            node.endRecording()
            return capture(node, size)
        }
        val haloColor = Color(SpectralPaint.mix(candidate.main to 0.5f, candidate.second to 0.5f))
        canvas.drawCircle(
            Offset(center, center),
            radius * 1.45f,
            Paint().apply {
                Brush.radialGradient(
                    0f to haloColor.copy(alpha = 0.35f),
                    0.55f to haloColor.copy(alpha = 0.12f),
                    1f to Color.Transparent,
                    center = Offset(center, center),
                    radius = radius * 1.45f,
                ).applyTo(Size(size.toFloat(), size.toFloat()), this, 1f)
                blendMode = BlendMode.Plus
            },
        )
        val paint = Paint()
        surface.brush.applyTo(Size(size.toFloat(), size.toFloat()), paint, 1f)
        canvas.drawPath(outline, paint)
        val star = starBitmap(STAR_PIXELS)
        val glint = Paint().apply { blendMode = BlendMode.Plus }
        if (glints) for ((spotX, spotY, scale) in listOf(Triple(-0.38f, -0.42f, 0.55f), Triple(0.3f, 0.22f, 0.32f))) {
            val glintSize = (radius * scale).toInt()
            canvas.drawImageRect(
                star,
                dstOffset = androidx.compose.ui.unit.IntOffset((center + spotX * radius - glintSize / 2f).toInt(), (center + spotY * radius - glintSize / 2f).toInt()),
                dstSize = androidx.compose.ui.unit.IntSize(glintSize, glintSize),
                paint = glint,
            )
        }
        node.endRecording()
        return capture(node, size)
    }

    private fun ringPoints(candidate: Candidate, radius: Float): FloatArray {
        val measure = PathMeasure(Morph(candidate.from, candidate.to).toPath(candidate.progress), true)
        val position = FloatArray(2)
        val points = FloatArray(RING * 2)
        val phases = FloatArray(3) { ((candidate.seed ushr (it * 8)) and 0xFF) / 255f * 2f * PI.toFloat() }
        val turn = Matrix().apply { setRotate(candidate.angle * 180f / PI.toFloat()) }
        for (i in 0 until RING) {
            measure.getPosTan(measure.length * i / RING, position, null)
            val angle = atan2(position[1], position[0])
            val lumpiness = 1f + 0.07f * sin(2 * angle + phases[0]) + 0.042f * sin(3 * angle + phases[1]) + 0.0245f * sin(5 * angle + phases[2])
            val point = floatArrayOf(position[0] * lumpiness * radius, position[1] * lumpiness * radius)
            turn.mapVectors(point)
            points[i * 2] = point[0]
            points[i * 2 + 1] = point[1]
        }
        return points
    }

    private fun capture(node: RenderNode, size: Int): Bitmap {
        val reader = ImageReader.newInstance(size, size, PixelFormat.RGBA_8888, 1, HardwareBuffer.USAGE_GPU_SAMPLED_IMAGE or HardwareBuffer.USAGE_GPU_COLOR_OUTPUT)
        val renderer = HardwareRenderer()
        try {
            renderer.setSurface(reader.surface)
            renderer.setContentRoot(node)
            renderer.createRenderRequest().setWaitForPresent(true).syncAndDraw()
            val image = reader.acquireNextImage()
            try {
                val buffer = image.hardwareBuffer!!
                val bitmap = Bitmap.wrapHardwareBuffer(buffer, ColorSpace.get(ColorSpace.Named.SRGB))!!.copy(Bitmap.Config.ARGB_8888, false)
                buffer.close()
                return bitmap
            } finally {
                image.close()
            }
        } finally {
            renderer.destroy()
            reader.close()
            node.discardDisplayList()
        }
    }

    private companion object {
        const val ICON_PIXELS = 1024
        const val STAR_PIXELS = 256
        const val ADAPTIVE_RADIUS = 0.245f
        const val ROUND_RADIUS = 0.325f
    }
}
