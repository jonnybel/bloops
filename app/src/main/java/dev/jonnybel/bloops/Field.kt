package dev.jonnybel.bloops

import android.content.Context
import android.graphics.Bitmap
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Matrix as DrawMatrix
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private class Shimmer {
    val light = ShineLight()
    var twinkle = 0f
    var seconds = 0f
    var quiet = TWINKLE_SECONDS

    fun step(dt: Float, gravity: Gravity, moving: Boolean) {
        val ease = min(1f, dt * LIGHT_EASE)
        val turned = kotlin.math.abs(gravity.upX - light.upX) +
            kotlin.math.abs(gravity.upY - light.upY) +
            kotlin.math.abs(gravity.upZ - light.upZ)
        light.upX += (gravity.upX - light.upX) * ease
        light.upY += (gravity.upY - light.upY) * ease
        light.upZ += (gravity.upZ - light.upZ) * ease
        light.aim()
        quiet = if (moving || turned > SHINE_TURNING) 0f else quiet + dt
        val target = 1f - smoothstep(TWINKLE_HOLD, TWINKLE_SECONDS, quiet)
        twinkle = if (target > twinkle) twinkle + (target - twinkle) * min(1f, dt * TWINKLE_EASE) else target
        seconds = (seconds + dt) % 3600f
    }
}

internal fun starBitmap(size: Int): ImageBitmap {
    val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
    val canvas = android.graphics.Canvas(bitmap)
    val center = size / 2f
    val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
    fun ray(length: Float, width: Float, degrees: Float) {
        paint.shader = android.graphics.RadialGradient(
            center, center, length,
            intArrayOf(0xFFFFFFFF.toInt(), 0x99E4DEFF.toInt(), 0x00C8C0FF),
            floatArrayOf(0f, 0.35f, 1f), android.graphics.Shader.TileMode.CLAMP,
        )
        canvas.save()
        canvas.rotate(degrees, center, center)
        canvas.drawPath(android.graphics.Path().apply {
            moveTo(center, center - length)
            lineTo(center + width, center)
            lineTo(center, center + length)
            lineTo(center - width, center)
            close()
        }, paint)
        canvas.restore()
    }
    ray(center, size * 0.035f, 0f)
    ray(center, size * 0.035f, 90f)
    ray(center * 0.45f, size * 0.02f, 45f)
    ray(center * 0.45f, size * 0.02f, 135f)
    paint.shader = android.graphics.RadialGradient(
        center, center, size * 0.14f,
        intArrayOf(0xFFFFFFFF.toInt(), 0x66DCD4FF, 0x00DCD4FF),
        floatArrayOf(0f, 0.4f, 1f), android.graphics.Shader.TileMode.CLAMP,
    )
    canvas.drawCircle(center, center, size * 0.14f, paint)
    return bitmap.asImageBitmap()
}

@Composable
private fun rememberGravity(onChange: () -> Unit): Gravity {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val gravity = remember { Gravity() }
    val latestOnChange by rememberUpdatedState(onChange)
    DisposableEffect(context, lifecycle) {
        val sensors = context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
            ?: return@DisposableEffect onDispose {}
        var settledX = gravity.x
        var settledY = gravity.y
        var shineX = gravity.upX
        var shineY = gravity.upY
        var shineZ = gravity.upZ
        var hasAccelSample = false
        var accelGravityX = 0f
        var accelGravityY = 0f
        var accelGravityZ = 0f
        val gravitySensor = sensors.getDefaultSensor(Sensor.TYPE_GRAVITY)
        val linearAccelSensor = sensors.getDefaultSensor(Sensor.TYPE_LINEAR_ACCELERATION)
        val accelSensor = if (gravitySensor == null) sensors.getDefaultSensor(Sensor.TYPE_ACCELEROMETER) else null

        fun applyGravity(rawX: Float, rawY: Float, rawZ: Float) {
            val screenX = -rawX / SensorManager.GRAVITY_EARTH
            val screenY = rawY / SensorManager.GRAVITY_EARTH
            gravity.upX = -screenX
            gravity.upY = -screenY
            gravity.upZ = rawZ / SensorManager.GRAVITY_EARTH
            if (gravity.wakesForShine &&
                kotlin.math.abs(gravity.upX - shineX) +
                kotlin.math.abs(gravity.upY - shineY) +
                kotlin.math.abs(gravity.upZ - shineZ) > SHINE_WAKE
            ) {
                shineX = gravity.upX
                shineY = gravity.upY
                shineZ = gravity.upZ
                latestOnChange()
            }
            val tilt = hypot(screenX, screenY)
            val flatness = ((FLAT_TILT - tilt) / FLAT_TILT).coerceIn(0f, 1f)
            val blendedX = screenX * (1f - flatness)
            val blendedY = screenY * (1f - flatness) + flatness
            val length = hypot(blendedX, blendedY).coerceAtLeast(0.0001f)
            val strength = tilt.coerceIn(REST_PULL, 1f)
            gravity.x += (blendedX / length * strength - gravity.x) * TILT_SMOOTHING
            gravity.y += (blendedY / length * strength - gravity.y) * TILT_SMOOTHING
            if (kotlin.math.abs(gravity.x - settledX) + kotlin.math.abs(gravity.y - settledY) > TILT_WAKE) {
                settledX = gravity.x
                settledY = gravity.y
                latestOnChange()
            }
        }

        fun applyLinearAcceleration(rawX: Float, rawY: Float) {
            val screenX = -rawX / SensorManager.GRAVITY_EARTH
            val screenY = rawY / SensorManager.GRAVITY_EARTH
            if (hypot(screenX, screenY) < SHAKE_THRESHOLD) return
            gravity.shakeX -= screenX
            gravity.shakeY -= screenY
            latestOnChange()
        }

        val listener = object : SensorEventListener {
            override fun onSensorChanged(event: SensorEvent) {
                when (event.sensor.type) {
                    Sensor.TYPE_GRAVITY -> applyGravity(event.values[0], event.values[1], event.values[2])
                    Sensor.TYPE_ACCELEROMETER -> {
                        val vx = event.values[0]
                        val vy = event.values[1]
                        val vz = event.values[2]
                        if (!hasAccelSample) {
                            hasAccelSample = true
                            accelGravityX = vx
                            accelGravityY = vy
                            accelGravityZ = vz
                        } else {
                            accelGravityX = ACCEL_LOW_PASS * accelGravityX + (1f - ACCEL_LOW_PASS) * vx
                            accelGravityY = ACCEL_LOW_PASS * accelGravityY + (1f - ACCEL_LOW_PASS) * vy
                            accelGravityZ = ACCEL_LOW_PASS * accelGravityZ + (1f - ACCEL_LOW_PASS) * vz
                        }
                        applyGravity(accelGravityX, accelGravityY, accelGravityZ)
                        if (linearAccelSensor == null) {
                            applyLinearAcceleration(vx - accelGravityX, vy - accelGravityY)
                        }
                    }
                    Sensor.TYPE_LINEAR_ACCELERATION -> applyLinearAcceleration(event.values[0], event.values[1])
                }
            }

            override fun onAccuracyChanged(sensor: Sensor, accuracy: Int) = Unit
        }

        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> {
                    if (gravitySensor != null) {
                        sensors.registerListener(listener, gravitySensor, SensorManager.SENSOR_DELAY_UI)
                    } else if (accelSensor != null) {
                        sensors.registerListener(listener, accelSensor, SensorManager.SENSOR_DELAY_UI)
                    }
                    linearAccelSensor?.let { sensors.registerListener(listener, it, SensorManager.SENSOR_DELAY_UI) }
                }
                Lifecycle.Event.ON_STOP -> {
                    hasAccelSample = false
                    sensors.unregisterListener(listener)
                }
                else -> Unit
            }
        }
        lifecycle.addObserver(observer)
        onDispose {
            lifecycle.removeObserver(observer)
            sensors.unregisterListener(listener)
        }
    }
    return gravity
}

@Composable
fun Field(
    apps: List<LaunchableApp>,
    freshStart: Int,
    settings: AppSettings,
    insetTop: Float,
    insetBottom: Float,
    corners: FloatArray,
    cutouts: FloatArray,
    dark: Boolean,
    onOpen: (LaunchableApp) -> Unit,
    onLongPress: () -> Unit,
) {
    val density = LocalDensity.current
    val minimumRadius = with(density) { 11.dp.toPx() }
    val smallestRadius = with(density) { (settings.smallestDiameter / 2f).dp.toPx() }
    val largestRadius = if (settings.largestDiameter >= LARGEST_DIAMETER_DP) {
        Float.MAX_VALUE
    } else {
        with(density) { (settings.largestDiameter / 2f).dp.toPx() }
    }
    val fill = settings.fill
    val gravityStrength = settings.gravity
    val shine = settings.shine
    val stars = settings.stars
    val dustyCorner = settings.dustyCorner

    var simulation by remember { mutableStateOf<Simulation?>(null) }
    var builtForFreshStart by remember { mutableIntStateOf(-1) }
    val glow = remember { Animatable(1f) }
    var frame by remember { mutableLongStateOf(0L) }
    val wake = remember { Channel<Unit>(Channel.CONFLATED) }
    val gravity = rememberGravity { wake.trySend(Unit) }
    gravity.wakesForShine = shine != Shine.OFF
    val shining by rememberUpdatedState(shine != Shine.OFF)
    val shimmer = remember { Shimmer() }
    val star = remember { starBitmap(STAR_PIXELS) }
    var foilSize by remember { mutableStateOf(IntSize.Zero) }
    var foilVersion by remember { mutableIntStateOf(0) }
    var foilReady by remember { mutableStateOf(false) }
    val foilReveal = remember { Animatable(0f) }
    val backdrop = remember { Backdrop() }
    LaunchedEffect(foilSize.width, foilSize.height) {
        if (foilSize.width <= 0 || foilSize.height <= 0) return@LaunchedEffect
        backdrop.bake(foilSize.width, foilSize.height)
        foilVersion++
        if (!foilReady) foilReady = true
        wake.trySend(Unit)
    }
    LaunchedEffect(foilReady) {
        if (foilReady) foilReveal.animateTo(1f, tween(FOIL_REVEAL_MS, easing = FastOutSlowInEasing))
    }
    LaunchedEffect(settings) {
        wake.trySend(Unit)
    }
    val scope = rememberCoroutineScope()

    LaunchedEffect(apps, freshStart, dustyCorner) {
        if (apps.isEmpty()) {
            simulation = null
            return@LaunchedEffect
        }
        val current = simulation
        val showing = current != null && current.bodies.isNotEmpty()
        val fresh = !showing || freshStart != builtForFreshStart
        val built = withContext(Dispatchers.Default) { Simulation(apps, current.takeUnless { fresh }, intro = fresh, dustyCorner = dustyCorner) }
        if (fresh) {
            glow.snapTo(1f)
            scope.launch { glow.animateTo(0f, tween(GLOW_OUT_MS, easing = FastOutSlowInEasing)) }
        }
        simulation = built
        builtForFreshStart = freshStart
        wake.trySend(Unit)
    }

    LaunchedEffect(simulation) {
        val running = simulation ?: return@LaunchedEffect
        while (true) {
            var last = 0L
            var stillFrames = 0
            shimmer.quiet = 0f
            while (stillFrames < SETTLED_FRAMES || (shining && shimmer.quiet < TWINKLE_SECONDS)) {
                withFrameNanos { now ->
                    val seconds = if (last == 0L) 1f / 60f else (now - last) / 1_000_000_000f
                    last = now
                    val motion = running.step(seconds, gravity)
                    stillFrames = if (motion < SETTLED_MOTION && running.dragged == null) stillFrames + 1 else 0
                    shimmer.step(min(seconds, 1f / 30f), gravity, moving = stillFrames == 0)
                    frame = now
                }
            }
            if (shining) shimmer.twinkle = 0f
            wake.receive()
        }
    }

    Canvas(
        modifier = Modifier
            .fillMaxSize()
            .onSizeChanged { foilSize = it }
            .pointerInput(simulation) {
                val running = simulation ?: return@pointerInput
                awaitPointerEventScope {
                    while (true) {
                        val change = awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull() ?: continue
                        if (change.pressed) running.touch(change.position.x, change.position.y) else running.release()
                        wake.trySend(Unit)
                    }
                }
            }
            .pointerInput(simulation) {
                val running = simulation ?: return@pointerInput
                detectTapGestures(
                    onTap = { position ->
                        running.bodyAt(position)?.let {
                            it.pressedFor = 0f
                            if (it.wobbliness > 0f) {
                                it.activeFor = max(it.activeFor, ACTIVE_SECONDS * 0.55f)
                                it.ringMoving = true
                                val impulse = it.radius * TAP_SQUISH_IMPULSE * it.wobbliness
                                for (i in 0 until RING) {
                                    it.ringVelocity[i * 2] += it.rest[i * 2] * impulse * 0.9f
                                    it.ringVelocity[i * 2 + 1] -= it.rest[i * 2 + 1] * impulse
                                }
                            }
                            wake.trySend(Unit)
                            scope.launch {
                                delay(SQUISH_OPEN_MS)
                                onOpen(it.app)
                            }
                        }
                    },
                    onLongPress = {
                        running.release()
                        onLongPress()
                    },
                )
            }
            .pointerInput(simulation) {
                val running = simulation ?: return@pointerInput
                detectDragGestures(
                    onDragStart = { position ->
                        running.dragged = running.bodyAt(position)
                        running.dragged?.let {
                            running.grabX = position.x - it.x
                            running.grabY = position.y - it.y
                            running.dragTargetX = it.x
                            running.dragTargetY = it.y
                        }
                        wake.trySend(Unit)
                    },
                    onDragEnd = { running.dragged = null },
                    onDragCancel = { running.dragged = null },
                    onDrag = { change, amount ->
                        running.dragged?.let {
                            change.consume()
                            running.dragTargetX += amount.x
                            running.dragTargetY += amount.y
                            it.twist += (running.grabX * amount.y - running.grabY * amount.x) / (it.radius * it.radius)
                            wake.trySend(Unit)
                        }
                    },
                )
            },
    ) {
        @Suppress("UNUSED_VARIABLE") val now = frame
        @Suppress("UNUSED_VARIABLE") val bakedVersion = foilVersion
        backdrop.show(size.width, size.height, dark, foilReveal.value)
        val running = simulation
        if (running == null) {
            drawRect(backdrop.brush)
            return@Canvas
        }
        backdrop.update(running.swayX, running.swayY, running.wakes, running.wakeRadii, running.taps, glow.value, shimmer.light)
        drawRect(backdrop.brush)
        running.pivot = LIGHTEST_PIVOT * (1f - gravityStrength)
        running.layout(IntSize(size.width.toInt(), size.height.toInt()), insetTop, insetBottom, minimumRadius, smallestRadius, largestRadius, fill, corners, cutouts)
        for (body in running.bodies) {
            if (body.y + body.radius * 2f < 0f || body.y - body.radius * 2f > size.height) continue
            val appear = running.appear(body)
            if (appear <= 0f) continue
            val (pressX, pressY) = running.press(body)
            val surface = if (body.lite) body.litePaint else body.paint
            surface.shine(if (body.dusty) Shine.OFF else shine, shimmer.light)
            surface.lift(if (dark) 0f else LIGHT_MODE_LIFT)
            surface.update(
                body.shiftX, body.shiftY, body.radius, body.angle,
                body.deformA, body.deformB, body.deformC, body.deformD,
            )
            if (!body.lite) {
                surface.setOutline(body.edge)
                running.touchesFor(body, appear * pressX, appear * pressY)
                surface.touches(running.localWakes, running.localWakeRadii, running.localTaps)
            }
            val brush = surface.brush
            val iconSize = min(body.radius * if (body.iconTint != null) 1.1f else 0.9f, body.icon.width.toFloat()).toInt()
            body.iconTransform.reset()
            body.iconTransform.values.apply {
                this[DrawMatrix.ScaleX] = body.deformA
                this[DrawMatrix.SkewY] = body.deformC
                this[DrawMatrix.SkewX] = body.deformB
                this[DrawMatrix.ScaleY] = body.deformD
            }
            withTransform({
                translate(body.x, body.y)
                rotate(body.spin * RADIANS_TO_DEGREES, pivot = Offset.Zero)
                if (appear != 1f || pressX != 1f || pressY != 1f) scale(appear * pressX, appear * pressY, pivot = Offset.Zero)
            }) {
                if (!body.dusty && shine == Shine.CHROME && !body.lite) {
                    drawCircle(body.halo(), radius = body.radius * HALO_REACH, center = Offset.Zero, blendMode = BlendMode.Plus)
                }
                drawPath(body.outline, brush)
                withTransform({
                    translate(body.shiftX, body.shiftY)
                    if (body.ringMoving) transform(body.iconTransform)
                }) {
                    drawImage(
                        body.icon,
                        dstOffset = IntOffset(-iconSize / 2, -iconSize / 2),
                        dstSize = IntSize(iconSize, iconSize),
                        alpha = if (body.dusty) 0.65f else 1f,
                        colorFilter = body.iconFilter,
                    )
                }
            }
            if (!body.dusty && shine != Shine.OFF && !body.lite && body.radius >= minimumRadius * GLINT_FROM) {
                if (stars) drawGlints(body, star, shimmer, appear * pressX)
            }
        }
    }
}

private fun DrawScope.drawGlints(body: Body, star: ImageBitmap, shimmer: Shimmer, scale: Float) {
    val halfway = shimmer.light.halfway
    val reach = 1f / (2f * DOME_FOR_GLINTS * halfway[2].coerceAtLeast(0.2f))
    var spotX = halfway[0] * reach
    var spotY = halfway[1] * reach
    val spread = hypot(spotX, spotY)
    if (spread > MAX_GLINT_SPREAD) {
        spotX *= MAX_GLINT_SPREAD / spread
        spotY *= MAX_GLINT_SPREAD / spread
    }
    val phase = (body.seed and 0xFFF) / 4095f * TAU
    val offCenter = GLINT_OFF_CENTER_MIN + (GLINT_OFF_CENTER_MAX - GLINT_OFF_CENTER_MIN) * ((body.seed ushr 16) and 0xFF) / 255f
    spotX += cos(phase * 1.7f) * offCenter
    spotY += sin(phase * 1.7f) * offCenter
    val rate = 4f + (body.seed ushr 12 and 7)
    val twinkle = shimmer.twinkle
    if (twinkle < 0.01f) return
    val pulse = 1f + twinkle * CENTER_GLINT_PULSE * sin(shimmer.seconds * rate + phase)
    val turn = twinkle * GLINT_TURN * sin(shimmer.seconds * 1.3f + phase)
    glint(
        star,
        body.x + spotX * body.radius * scale,
        body.y + spotY * body.radius * scale,
        min(body.radius * GLINT_SIZE, MAX_CENTER_GLINT_PIXELS) * scale * pulse * (0.5f + 0.5f * twinkle),
        turn,
        CENTER_GLINT_ALPHA * twinkle,
    )
    if (body.seed and 1 == 0) {
        val rimAngle = atan2(halfway[1], halfway[0]) + 0.35f * sin(phase)
        val rim = body.extent(rimAngle) * RIM_GLINT_INSET * scale
        val rimPulse = 1f + twinkle * GLINT_PULSE * sin(shimmer.seconds * (rate + 1.7f) + phase * 2f)
        glint(
            star,
            body.x + cos(rimAngle) * rim,
            body.y + sin(rimAngle) * rim,
            min(body.radius * RIM_GLINT_SIZE, MAX_GLINT_PIXELS) * scale * rimPulse * (0.5f + 0.5f * twinkle),
            45f * twinkle - turn,
            0.75f * twinkle,
        )
    }
}

private fun DrawScope.glint(star: ImageBitmap, x: Float, y: Float, size: Float, degrees: Float, alpha: Float) {
    if (size < 2f) return
    val pixels = size.toInt()
    withTransform({
        translate(x, y)
        if (degrees != 0f) rotate(degrees, pivot = Offset.Zero)
    }) {
        drawImage(
            star,
            dstOffset = IntOffset(-pixels / 2, -pixels / 2),
            dstSize = IntSize(pixels, pixels),
            alpha = alpha,
            blendMode = BlendMode.Plus,
        )
    }
}

private const val LIGHTEST_PIVOT = 0.6f
private const val FLAT_TILT = 0.12f
private const val REST_PULL = 0.3f
private const val TILT_SMOOTHING = 0.2f
private const val TILT_WAKE = 0.06f
private const val ACCEL_LOW_PASS = 0.8f
private const val SHAKE_THRESHOLD = 0.6f
private const val SETTLED_MOTION = 0.05f
private const val SETTLED_FRAMES = 30
private const val LIGHT_MODE_LIFT = 0.06f
private const val TAP_SQUISH_IMPULSE = 1.6f
private const val RADIANS_TO_DEGREES = 57.29578f
private const val GLOW_OUT_MS = 1400
private const val FOIL_REVEAL_MS = 1100
private const val LIGHT_EASE = 10f
private const val SHINE_WAKE = 0.02f
private const val SHINE_TURNING = 0.004f
private const val TWINKLE_HOLD = 0.3f
private const val TWINKLE_SECONDS = 1.2f
private const val TWINKLE_EASE = 10f
private const val STAR_PIXELS = 256
private const val GLINT_FROM = 3f
private const val DOME_FOR_GLINTS = 0.55f
private const val MAX_GLINT_SPREAD = 0.55f
private const val GLINT_SIZE = 0.4f
private const val GLINT_OFF_CENTER_MIN = 0.12f
private const val GLINT_OFF_CENTER_MAX = 0.28f
private const val MAX_CENTER_GLINT_PIXELS = 170f
private const val CENTER_GLINT_ALPHA = 0.6f
private const val CENTER_GLINT_PULSE = 0.18f
private const val RIM_GLINT_SIZE = 0.38f
private const val RIM_GLINT_INSET = 0.88f
private const val MAX_GLINT_PIXELS = 260f
private const val GLINT_PULSE = 0.35f
private const val GLINT_TURN = 12f
