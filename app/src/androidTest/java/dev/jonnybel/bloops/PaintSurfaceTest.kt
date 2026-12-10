package dev.jonnybel.bloops

import android.graphics.Bitmap
import android.graphics.ColorSpace
import android.graphics.HardwareRenderer
import android.graphics.PixelFormat
import android.graphics.RenderNode
import android.hardware.HardwareBuffer
import android.media.ImageReader
import android.util.Log
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.Path
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import kotlin.random.Random

@RunWith(AndroidJUnit4::class)
class PaintSurfaceTest {

    private val yellow = 0xFFF5C518.toInt()
    private val blue = 0xFF123E7A.toInt()
    private val red = 0xFFB0193A.toInt()

    private class Blob(
        val surface: PaintSurface,
        val centerX: Float,
        val centerY: Float,
        val radius: Float,
        val angle: Float,
    )

    private fun ramp(from: Int, to: Int) = SpectralPaint.palette(from, to, 16)

    @Test
    fun rendersOilPaintSamples() {
        val outputDirectory = File(
            InstrumentationRegistry.getInstrumentation().targetContext.getExternalFilesDir(null),
            "paint",
        ).apply { mkdirs() }

        val samples = mapOf(
            "yellow_blue_large_calm" to listOf(Blob(PaintSurface(ramp(yellow, blue), 1.3f), 256f, 256f, 230f, 0f)),
            "yellow_blue_large_upside_down" to listOf(Blob(PaintSurface(ramp(yellow, blue), 1.3f), 256f, 256f, 230f, Math.PI.toFloat())),
            "red_yellow_large" to listOf(Blob(PaintSurface(ramp(red, yellow), 7.9f), 256f, 256f, 230f, 0f)),
            "blue_red_large_rotated" to listOf(Blob(PaintSurface(ramp(blue, red), 42.2f), 256f, 256f, 230f, 0.8f)),
            "small_mixed" to listOf(
                Blob(PaintSurface(ramp(yellow, blue), 2.1f), 70f, 70f, 20f, 0.3f),
                Blob(PaintSurface(ramp(red, yellow), 3.4f), 180f, 80f, 40f, 1.1f),
                Blob(PaintSurface(ramp(blue, red), 5.6f), 370f, 110f, 70f, 2.0f),
                Blob(PaintSurface(ramp(yellow, blue), 8.8f), 130f, 330f, 110f, -0.4f),
                Blob(PaintSurface(ramp(red, yellow), 9.9f), 390f, 380f, 110f, 0.6f),
            ),
        )

        for ((name, blobs) in samples) {
            val bitmap = render(512, 512, blobs)
            File(outputDirectory, "$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }

            val first = blobs.first()
            val centerPixel = bitmap.getPixel(first.centerX.toInt(), first.centerY.toInt())
            assertEquals("centre is opaque in $name", 255, centerPixel ushr 24)
            val distinctColors = HashSet<Int>()
            for (y in 0 until bitmap.height step 4) for (x in 0 until bitmap.width step 4) distinctColors += bitmap.getPixel(x, y)
            assertTrue("$name has ${distinctColors.size} distinct colours", distinctColors.size > 200)
        }

        logPerformance()
    }

    private fun logPerformance() {
        val width = 1080
        val height = 2410
        val random = Random(7)
        val ramps = listOf(ramp(yellow, blue), ramp(red, yellow), ramp(blue, red))
        val constructionStart = System.nanoTime()
        val blobs = List(150) { index ->
            val radius = if (index < 10) 140f + random.nextFloat() * 120f else 25f + random.nextFloat() * 50f
            Blob(
                PaintSurface(ramps[index % 3], index * 1.37f),
                random.nextFloat() * width, random.nextFloat() * height,
                radius, random.nextFloat() * 6f,
            )
        }
        val constructionMs = (System.nanoTime() - constructionStart) / 1e6

        val coverage = blobs.sumOf { Math.PI * it.radius * it.radius } / (width * height)
        val stacked = blobs + blobs + blobs + blobs
        val paintMs = timeFrames(width, height, blobs, flat = false)
        val flatMs = timeFrames(width, height, blobs, flat = true)
        val stackedPaintMs = timeFrames(width, height, stacked, flat = false)
        val stackedFlatMs = timeFrames(width, height, stacked, flat = true)
        Log.i(
            "PaintSurfaceTest",
            ("150 shapes, coverage %.2f, construct %.1f ms. One layer: paint %.2f ms, flat %.2f ms. " +
                "Four layers: paint %.2f ms, flat %.2f ms, so shader cost per layer about %.2f ms")
                .format(coverage, constructionMs, paintMs, flatMs, stackedPaintMs, stackedFlatMs, (stackedPaintMs - stackedFlatMs) / 4),
        )
    }

    private fun record(width: Int, height: Int, blobs: List<Blob>, flat: Boolean, time: Float? = null): RenderNode {
        val node = RenderNode("paint").apply { setPosition(0, 0, width, height) }
        val recordingCanvas = node.beginRecording()
        val canvas = Canvas(recordingCanvas)
        canvas.drawRect(Rect(0f, 0f, width.toFloat(), height.toFloat()), Paint().apply { color = Color.Black })
        val paint = Paint()
        for (blob in blobs) {
            blob.surface.update(blob.centerX, blob.centerY, blob.radius, blob.angle, 1f, 0f, 0f, 1f)
            if (flat) {
                paint.shader = null
                paint.color = Color(0xFF57983C)
            } else {
                blob.surface.brush.applyTo(Size(width.toFloat(), height.toFloat()), paint, 1f)
            }
            val path = Path().apply {
                addOval(Rect(blob.centerX - blob.radius, blob.centerY - blob.radius, blob.centerX + blob.radius, blob.centerY + blob.radius))
            }
            canvas.drawPath(path, paint)
        }
        node.endRecording()
        return node
    }

    private fun timeFrames(width: Int, height: Int, blobs: List<Blob>, flat: Boolean): Double {
        val reader = ImageReader.newInstance(
            width, height, PixelFormat.RGBA_8888, 2,
            HardwareBuffer.USAGE_GPU_SAMPLED_IMAGE or HardwareBuffer.USAGE_GPU_COLOR_OUTPUT,
        )
        val renderer = HardwareRenderer()
        try {
            renderer.setSurface(reader.surface)
            fun frame(index: Int) {
                val node = record(width, height, blobs, flat, time = index / 60f)
                renderer.setContentRoot(node)
                renderer.createRenderRequest().setWaitForPresent(true).syncAndDraw()
                reader.acquireLatestImage()?.close()
            }
            repeat(5) { frame(it) }
            val frames = 30
            val start = System.nanoTime()
            repeat(frames) { frame(it) }
            return (System.nanoTime() - start) / 1e6 / frames
        } finally {
            renderer.destroy()
            reader.close()
        }
    }

    private fun render(width: Int, height: Int, blobs: List<Blob>, flat: Boolean = false): Bitmap {
        val node = record(width, height, blobs, flat)
        val reader = ImageReader.newInstance(
            width, height, PixelFormat.RGBA_8888, 1,
            HardwareBuffer.USAGE_GPU_SAMPLED_IMAGE or HardwareBuffer.USAGE_GPU_COLOR_OUTPUT,
        )
        val renderer = HardwareRenderer()
        try {
            renderer.setSurface(reader.surface)
            renderer.setContentRoot(node)
            renderer.createRenderRequest().setWaitForPresent(true).syncAndDraw()
            val image = reader.acquireNextImage()
            try {
                val buffer = image.hardwareBuffer!!
                val hardwareBitmap = Bitmap.wrapHardwareBuffer(buffer, ColorSpace.get(ColorSpace.Named.SRGB))!!
                val softwareBitmap = hardwareBitmap.copy(Bitmap.Config.ARGB_8888, false)
                buffer.close()
                return softwareBitmap
            } finally {
                image.close()
            }
        } finally {
            renderer.destroy()
            reader.close()
            node.discardDisplayList()
        }
    }
}
