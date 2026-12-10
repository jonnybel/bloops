package dev.jonnybel.bloops

import android.graphics.Matrix
import android.graphics.PathMeasure
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Matrix as DrawMatrix
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.IntSize
import androidx.graphics.shapes.CornerRounding
import androidx.graphics.shapes.Morph
import androidx.graphics.shapes.RoundedPolygon
import androidx.graphics.shapes.circle
import androidx.graphics.shapes.rectangle
import androidx.graphics.shapes.toPath
import androidx.graphics.shapes.transformed
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

internal enum class Primary(val paint: Int) { YELLOW(PAINT_YELLOW), BLUE(PAINT_BLUE), RED(PAINT_RED) }

internal object Outlines {
    private val circle = RoundedPolygon.circle(numVertices = 12)
    private val square = RoundedPolygon.rectangle(width = 1.8f, height = 1.8f, rounding = CornerRounding(0.35f))
    private val triangle = RoundedPolygon(numVertices = 3, radius = 1.3f, rounding = CornerRounding(0.3f))
        .transformed(Matrix().apply { setRotate(-90f) })

    private fun of(primary: Primary) = when (primary) {
        Primary.YELLOW -> circle
        Primary.BLUE -> square
        Primary.RED -> triangle
    }

    fun restPoints(dominant: Primary, second: Primary, progress: Float, seed: Int): FloatArray {
        val measure = PathMeasure(Morph(of(dominant), of(second)).toPath(progress), true)
        val position = FloatArray(2)
        val points = FloatArray(RING * 2)
        val phases = FloatArray(3) { ((seed ushr (it * 8)) and 0xFF) / 255f * 2f * PI.toFloat() }
        for (i in 0 until RING) {
            measure.getPosTan(measure.length * i / RING, position, null)
            val angle = atan2(position[1], position[0])
            val lumpiness = 1f +
                IRREGULARITY * sin(2 * angle + phases[0]) +
                IRREGULARITY * 0.6f * sin(3 * angle + phases[1]) +
                IRREGULARITY * 0.35f * sin(5 * angle + phases[2])
            points[i * 2] = position[0] * lumpiness
            points[i * 2 + 1] = position[1] * lumpiness
        }
        return points
    }
}

internal class Body(val app: LaunchableApp, val dusty: Boolean = false) {
    val seed = app.component.packageName.hashCode()
    val paint: PaintSurface by lazy { PaintSurface(ramp, (seed and 0xFFFF) / 65535f, patchRamp, patchThreshold) }
    val rest: FloatArray
    val iconTint: Color?
    val icon: ImageBitmap = app.icon.asImageBitmap()
    val angle = ((seed and 0xFF) / 255f - 0.5f) * 0.6f
    val ring = FloatArray(RING * 2)
    val ringVelocity = FloatArray(RING * 2)
    val target = FloatArray(RING * 2)
    val outline = Path()
    val edge = FloatArray(RING * 4 + 2)
    val iconFilter by lazy { iconTint?.let { ColorFilter.tint(it) } }
    val iconTransform = DrawMatrix()
    private val ramp: IntArray
    var lite = false
    private val patchRamp: IntArray
    private val patchThreshold: Float
    val litePaint by lazy { PaintSurface(ramp, (seed and 0xFFFF) / 65535f, patchRamp, patchThreshold, lite = true) }
    val haloColor: Color
    private var haloRadius = -1f
    private var haloBrush: Brush? = null

    fun halo(): Brush {
        if (haloRadius != radius || haloBrush == null) {
            haloRadius = radius
            haloBrush = Brush.radialGradient(
                0f to haloColor.copy(alpha = HALO_ALPHA),
                0.55f to haloColor.copy(alpha = HALO_ALPHA * 0.35f),
                1f to Color.Transparent,
                center = Offset.Zero,
                radius = radius * HALO_REACH,
            )
        }
        return haloBrush!!
    }

    var wobbliness = 0f
    var activeFor = 0f
    var ringMoving = false
    var deformA = 1f
    var deformB = 0f
    var deformC = 0f
    var deformD = 1f
    var shiftX = 0f
    var shiftY = 0f
    var radius = 0f
    var targetRadius = 0f
    var x = 0f
    var y = 0f
    var previousX = 0f
    var previousY = 0f
    var stretchX = 0f
    var stretchY = 0f
    var spin = 0f
    var spinVelocity = 0f
    var twist = 0f
    var popDelay = 0f
    var pressedFor = -1f
    var reach = 0f
    private val profile = FloatArray(PROFILE)
    val widest get() = profile.max()

    init {
        val blend = app.blend
        val ranked = listOf(Primary.YELLOW to blend.yellow, Primary.BLUE to blend.blue, Primary.RED to blend.red)
            .sortedByDescending { it.second }
        val (dominant, dominantAmount) = ranked[0]
        val (second, secondAmount) = ranked[1]
        val progress = secondAmount / (dominantAmount + secondAmount).coerceAtLeast(0.0001f)
        val forgetting = MAX_BLACK * (1f - app.weight / FORGET_BELOW).coerceIn(0f, 1f).pow(2)
        val shadePaint = if (blend.shade >= 0f) PAINT_BLACK else PAINT_WHITE
        val shade = abs(blend.shade)
        fun forget(color: Int): Int {
            val shaded = if (shade > 0f) SpectralPaint.mix(color to 1f - shade, shadePaint to shade) else color
            return SpectralPaint.mix(shaded to 1f - forgetting, PAINT_BLACK to forgetting.coerceAtLeast(0.0001f))
        }
        val nearest = progress * RAMP_START_MIX
        val farthest = min(1f, 2f * progress) * RAMP_END_MIX
        val rawRamp = IntArray(RAMP_STEPS) { step ->
            val share = (nearest + (farthest - nearest) * step / (RAMP_STEPS - 1f)).coerceIn(0.0001f, 0.9999f)
            forget(mixPaints(dominant.paint, second.paint, share))
        }
        val (third, thirdAmount) = ranked[2]
        val middlePaint = rawRamp[rawRamp.size / 2]
        val patchColor = SpectralPaint.mix(middlePaint to 1f - PATCH_PURITY, forget(third.paint) to PATCH_PURITY)
        val rawPatchRamp = SpectralPaint.palette(SpectralPaint.mix(middlePaint to 0.7f, patchColor to 0.3f), patchColor, PATCH_STEPS)
        if (dusty) {
            val dust = 0xFF727278.toInt()
            ramp = IntArray(rawRamp.size) { i -> SpectralPaint.mix(rawRamp[i] to 0.28f, dust to 0.72f) }
            patchRamp = IntArray(rawPatchRamp.size) { i -> SpectralPaint.mix(rawPatchRamp[i] to 0.28f, dust to 0.72f) }
        } else {
            ramp = rawRamp
            patchRamp = rawPatchRamp
        }
        patchThreshold = if (thirdAmount < PATCH_FROM) 2f else PATCH_THRESHOLD_BASE - thirdAmount
        rest = Outlines.restPoints(dominant, second, progress, seed)
        traceProfile()
        val middle = Color(ramp[ramp.size / 2])
        haloColor = lerp(middle, Color.White, 0.55f)
        iconTint = if (app.iconIsMonochrome) Color(if (dusty) 0xA6FFFFFF else 0xEBFFFFFF) else null
    }

    private fun traceProfile() {
        val traced = FloatArray(RING * 4)
        for (i in 0 until RING) {
            val previous = ((i + RING - 1) % RING) * 2
            val next = ((i + 1) % RING) * 2
            val startX = (rest[previous] + rest[i * 2]) / 2f
            val startY = (rest[previous + 1] + rest[i * 2 + 1]) / 2f
            val endX = (rest[i * 2] + rest[next]) / 2f
            val endY = (rest[i * 2 + 1] + rest[next + 1]) / 2f
            traced[i * 4] = startX
            traced[i * 4 + 1] = startY
            traced[i * 4 + 2] = 0.25f * startX + 0.5f * rest[i * 2] + 0.25f * endX
            traced[i * 4 + 3] = 0.25f * startY + 0.5f * rest[i * 2 + 1] + 0.25f * endY
        }
        val count = RING * 2
        for (k in 0 until PROFILE) {
            val directionX = cos(k * TAU / PROFILE)
            val directionY = sin(k * TAU / PROFILE)
            var farthest = 0f
            for (i in 0 until count) {
                val fromX = traced[i * 2]
                val fromY = traced[i * 2 + 1]
                val edgeX = traced[((i + 1) % count) * 2] - fromX
                val edgeY = traced[((i + 1) % count) * 2 + 1] - fromY
                val denominator = directionX * edgeY - directionY * edgeX
                if (abs(denominator) < 1e-6f) continue
                val along = (fromX * edgeY - fromY * edgeX) / denominator
                val across = (fromX * directionY - fromY * directionX) / denominator
                if (along > 0f && across in 0f..1f) farthest = max(farthest, along)
            }
            profile[k] = farthest
        }
    }

    fun extent(worldAngle: Float): Float {
        var position = (worldAngle - spin) / TAU * PROFILE
        position -= floor(position / PROFILE) * PROFILE
        val index = position.toInt() % PROFILE
        val fraction = position - position.toInt()
        return radius * (profile[index] + (profile[(index + 1) % PROFILE] - profile[index]) * fraction)
    }

    fun resetRing() {
        for (i in 0 until RING * 2) {
            ring[i] = rest[i] * radius
            ringVelocity[i] = 0f
        }
        deformA = 1f; deformB = 0f; deformC = 0f; deformD = 1f
        shiftX = 0f; shiftY = 0f
        traceOutline()
    }

    fun aimRing() {
        val c = cos(spin)
        val s = sin(spin)
        val localX = c * stretchX + s * stretchY
        val localY = -s * stretchX + c * stretchY
        val amount = hypot(localX, localY)
        if (amount < 0.001f) {
            for (i in 0 until RING * 2) target[i] = rest[i] * radius
            return
        }
        val directionX = localX / amount
        val directionY = localY / amount
        val grow = 1f + amount
        val shrink = 1f / grow
        for (i in 0 until RING) {
            val restX = rest[i * 2] * radius
            val restY = rest[i * 2 + 1] * radius
            val along = restX * directionX + restY * directionY
            val acrossX = restX - along * directionX
            val acrossY = restY - along * directionY
            target[i * 2] = along * directionX * grow + acrossX * shrink
            target[i * 2 + 1] = along * directionY * grow + acrossY * shrink
        }
    }

    fun fitDeformation() {
        var meanX = 0f
        var meanY = 0f
        for (i in 0 until RING) {
            meanX += ring[i * 2]
            meanY += ring[i * 2 + 1]
        }
        shiftX = meanX / RING
        shiftY = meanY / RING
        var crossXX = 0f; var crossXY = 0f; var crossYX = 0f; var crossYY = 0f
        var restXX = 0f; var restXY = 0f; var restYY = 0f
        for (i in 0 until RING) {
            val restX = rest[i * 2] * radius
            val restY = rest[i * 2 + 1] * radius
            val nowX = ring[i * 2] - shiftX
            val nowY = ring[i * 2 + 1] - shiftY
            crossXX += nowX * restX; crossXY += nowX * restY
            crossYX += nowY * restX; crossYY += nowY * restY
            restXX += restX * restX; restXY += restX * restY; restYY += restY * restY
        }
        val determinant = restXX * restYY - restXY * restXY
        if (abs(determinant) < 0.0001f) return
        val inverseXX = restYY / determinant
        val inverseXY = -restXY / determinant
        val inverseYY = restXX / determinant
        deformA = crossXX * inverseXX + crossXY * inverseXY
        deformB = crossXX * inverseXY + crossXY * inverseYY
        deformC = crossYX * inverseXX + crossYY * inverseXY
        deformD = crossYX * inverseXY + crossYY * inverseYY
    }

    fun resize(newRadius: Float) {
        val ratio = newRadius / radius
        radius = newRadius
        for (i in 0 until RING * 2) ring[i] *= ratio
        shiftX *= ratio
        shiftY *= ratio
        traceOutline()
    }

    fun traceOutline() {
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
        outline.reset()
        val lastX = ring[(RING - 1) * 2]
        val lastY = ring[(RING - 1) * 2 + 1]
        outline.moveTo((lastX + ring[0]) / 2f, (lastY + ring[1]) / 2f)
        for (i in 0 until RING) {
            val next = (i + 1) % RING
            val pointX = ring[i * 2]
            val pointY = ring[i * 2 + 1]
            val nextX = ring[next * 2]
            val nextY = ring[next * 2 + 1]
            outline.quadraticTo(pointX, pointY, (pointX + nextX) / 2f, (pointY + nextY) / 2f)
        }
        outline.close()
    }
}

internal class Gravity {
    var x = 0f
    var y = 1f
    var shakeX = 0f
    var shakeY = 0f
    var upX = 0f
    var upY = -1f
    var upZ = 0f
    var wakesForShine = false
}

internal fun smoothstep(edge0: Float, edge1: Float, x: Float): Float {
    val t = ((x - edge0) / (edge1 - edge0)).coerceIn(0f, 1f)
    return t * t * (3f - 2f * t)
}

internal class Simulation(apps: List<LaunchableApp>, previous: Simulation?, val intro: Boolean, val dustyCorner: Boolean = false) {
    val bodies = apps.map { Body(it, dusty = dustyCorner && it.rarelyUsed) }
    private var width = 0f
    private var height = 0f
    private var topInset = 0f
    private var bottomInset = 0f
    private var corners = FloatArray(0)
    private var obstacles = FloatArray(0)
    private var edgePadding = 0f
    private var touchReach = 0f
    private val previousPositions = previous?.bodies?.associate { it.app.component to Offset(it.x, it.y) }.orEmpty()
    private val previousRadii = previous?.bodies?.associate { it.app.component to it.radius }.orEmpty()
    private var minimumRadius = 0f
    var dragged: Body? = null
    var grabX = 0f
    var grabY = 0f
    var dragTargetX = 0f
    var dragTargetY = 0f
    private var age = 0f
    private val introLength: Float
    private var contacts = IntArray(256)
    private var contactCount = 0
    val wakes = FloatArray(WAKES * 4)
    val wakeRadii = FloatArray(WAKES)
    private val trail = FloatArray(WAKES * 4)
    private val trailLife = FloatArray(WAKES)
    val taps = FloatArray(TAPS * 4)
    private var nextTap = 0
    private var nextTrail = 0
    private var trailFrom = 0f
    private var touching = false
    private var fingerX = 0f
    private var fingerY = 0f
    private var touchX = 0f
    private var touchY = 0f
    private var touchWakeX = 0f
    private var touchWakeY = 0f
    var swayX = 0f
    var swayY = 0f
    private var swayVelocityX = 0f
    private var swayVelocityY = 0f
    private var quietFor = 0f
    private var lastGravityX = 0f
    private var lastGravityY = 0f

    init {
        val spread = min(POP_STAGGER * bodies.size, POP_SPREAD)
        val last = (bodies.size - 1).coerceAtLeast(1)
        bodies.sortedByDescending { it.app.weight }.forEachIndexed { rank, body ->
            val share = rank.toFloat() / last
            body.popDelay = spread * (0.5f - sin(asin(1f - 2f * share) / 3f))
        }
        introLength = if (intro) spread + POP_SECONDS else 0f
    }

    fun appear(body: Body): Float {
        if (!intro) return 1f
        if (age >= introLength) return 1f
        val t = age - body.popDelay
        if (t <= 0f) return 0f
        if (t >= POP_SECONDS) return 1f
        val damped = POP_DAMPING * POP_FREQUENCY
        val ringing = POP_FREQUENCY * sqrt(1f - POP_DAMPING * POP_DAMPING)
        return 1f - exp(-damped * t) * (cos(ringing * t) + damped / ringing * sin(ringing * t))
    }

    var pivot = 0.25f
        set(value) {
            if (value != field) quietFor = 0f
            field = value
        }

    private var laidOutSmallest = -1f
    private var laidOutLargest = -1f
    private var laidOutFill = -1f

    fun layout(
        size: IntSize,
        insetTop: Float,
        insetBottom: Float,
        minimumRadius: Float,
        smallestRadius: Float,
        largestRadius: Float,
        fill: Float,
        screenCorners: FloatArray,
        cutouts: FloatArray,
    ) {
        corners = screenCorners
        obstacles = cutouts
        edgePadding = minimumRadius * EDGE_PADDING
        touchReach = minimumRadius * TOUCH_REACH
        topInset = insetTop
        bottomInset = insetBottom
        val resized = size.width.toFloat() != width || size.height.toFloat() != height
        if (!resized && smallestRadius == laidOutSmallest && largestRadius == laidOutLargest && fill == laidOutFill) return
        val rescaleOnly = !resized && laidOutSmallest >= 0f
        laidOutSmallest = smallestRadius
        laidOutLargest = largestRadius
        laidOutFill = fill
        width = size.width.toFloat()
        height = size.height.toFloat()
        val shares = bodies.map {
            val weight = it.app.weight
            (SMALLEST_SHARE + (1f - SMALLEST_SHARE) * weight) * (1f + TOP_BOOST * weight.pow(6))
        }
        val shareArea = shares.sumOf { (it * it).toDouble() }.toFloat().coerceAtLeast(0.0001f)
        val baseRadius = sqrt(fill * width * height / (PI.toFloat() * shareArea))
        val smallest = min(smallestRadius, sqrt(fill * width * height / (PI.toFloat() * bodies.size.coerceAtLeast(1))))
        this.minimumRadius = minimumRadius
        bodies.forEachIndexed { index, body ->
            body.targetRadius = if (body.dusty) {
                (smallest * 1.05f).coerceIn(smallest, max(smallest, largestRadius))
            } else {
                (baseRadius * shares[index]).coerceIn(smallest, max(smallest, largestRadius))
            }
            if (rescaleOnly) {
                body.resize(body.targetRadius)
                sized(body)
                return@forEachIndexed
            }
            body.radius = previousRadii[body.app.component]?.takeIf { !intro && it > 0f } ?: body.targetRadius
            sized(body)
            val kept = previousPositions[body.app.component]
            body.x = kept?.x ?: if (body.dusty) {
                edgePadding + body.radius * (1.4f + ((body.seed and 0xFF) / 255f) * 1.5f)
            } else {
                (((body.seed and 0xFFFF) / 65535f) * (width - 2 * body.radius) + body.radius)
            }
            body.y = kept?.y ?: if (body.dusty) {
                topInset + edgePadding + body.radius * (1.4f + (((body.seed ushr 8) and 0xFF) / 255f) * 1.5f)
            } else {
                (body.app.weight * 0.6f + 0.2f) * height
            }
            body.previousX = body.x
            body.previousY = body.y
            body.resetRing()
        }
    }

    private fun sized(body: Body) {
        body.reach = body.radius * body.widest
        body.wobbliness = if (body.app.launches <= 1) 0f
            else smoothstep(minimumRadius * 1.5f, width * 0.16f, body.radius)
        body.lite = body.radius < minimumRadius * LITE_BELOW
    }

    fun step(seconds: Float, gravity: Gravity): Float {
        if (width == 0f) return 1f
        val dt = seconds.coerceIn(1e-4f, 1f / 30f)
        if (intro) age += dt
        var motion = 0f
        val growth = 1f - exp(-dt / GROW_SECONDS)
        for (body in bodies) {
            val gap = body.targetRadius - body.radius
            if (gap == 0f) continue
            body.resize(if (abs(gap) < 0.5f) body.targetRadius else body.radius + gap * growth)
            sized(body)
            motion = max(motion, 1f)
        }
        val disturbed = dragged != null || gravity.shakeX != 0f || gravity.shakeY != 0f ||
            abs(gravity.x - lastGravityX) + abs(gravity.y - lastGravityY) > CALM_TILT_PER_SECOND * dt
        lastGravityX = gravity.x
        lastGravityY = gravity.y
        quietFor = if (disturbed) 0f else quietFor + dt
        val calming = exp(-CALMING * ((quietFor - CALM_AFTER) / CALM_AFTER).coerceIn(0f, 1f) * dt)
        val damping = DAMPING.pow(dt * 60f) * calming
        val follow = 1f - exp(-DRAG_FOLLOW * dt)
        val resting = quietFor > CALM_AFTER * REST_AFTER_CALM
        for (body in bodies) {
            if (body === dragged) {
                body.previousX = body.x
                body.previousY = body.y
                body.x += (dragTargetX - body.x) * follow
                body.y += (dragTargetY - body.y) * follow
                continue
            }
            val velocityX = (body.x - body.previousX) * damping + gravity.shakeX * SHAKE_TO_VELOCITY
            val velocityY = (body.y - body.previousY) * damping + gravity.shakeY * SHAKE_TO_VELOCITY
            body.previousX = body.x
            body.previousY = body.y
            if (resting && velocityX * velocityX + velocityY * velocityY < REST_SPEED * REST_SPEED) continue
            if (body.dusty) {
                val cornerX = edgePadding + body.radius * 1.4f
                val cornerY = topInset + edgePadding + body.radius * 1.4f
                val pull = DUST_PULL * dt * dt
                body.x += velocityX + (cornerX - body.x) * pull
                body.y += velocityY + (cornerY - body.y) * pull
            } else {
                val lift = body.app.weight - pivot
                val buoyancy = GRAVITY * lift / (abs(lift) + TILT_SIGN_SOFTNESS) * (abs(lift) + MIN_TILT_RESPONSE) * dt * dt
                body.x += velocityX + gravity.x * buoyancy
                body.y += velocityY + gravity.y * buoyancy
            }
            motion = max(motion, velocityX * velocityX + velocityY * velocityY)
        }
        val shaken = gravity.shakeX != 0f || gravity.shakeY != 0f
        motion = max(motion, sway(gravity, dt))
        gravity.shakeX = 0f
        gravity.shakeY = 0f
        contactCount = 0
        repeat(SOLVER_ITERATIONS) { iteration ->
            separate(collectContacts = iteration == 0)
            confine(gravity)
        }
        dragged?.activeFor = ACTIVE_SECONDS
        for (k in 0 until contactCount) {
            val a = bodies[contacts[k * 2]]
            val b = bodies[contacts[k * 2 + 1]]
            if (a === dragged) b.activeFor = max(b.activeFor, ACTIVE_SECONDS * 0.6f)
            if (b === dragged) a.activeFor = max(a.activeFor, ACTIVE_SECONDS * 0.6f)
        }
        for (body in bodies) {
            if (shaken && body.wobbliness > 0f) body.activeFor = ACTIVE_SECONDS
            body.activeFor = max(0f, body.activeFor - dt)
        }
        for (body in bodies) {
            val movedX = body.x - body.previousX
            val movedY = body.y - body.previousY
            turn(body, movedX, movedY, gravity, dt)
            body.spinVelocity *= calming
            if (calming < 1f) for (i in 0 until RING * 2) body.ringVelocity[i] *= calming
            motion = max(motion, (body.spinVelocity * dt * body.radius).pow(2))
            stretch(body, movedX, movedY, dt)
            if (body.wobbliness > 0f && (body.activeFor > 0f || body.ringMoving)) {
                val c = cos(body.spin)
                val s = sin(body.spin)
                val fastest = wobble(body, c * movedX + s * movedY, -s * movedX + c * movedY, dt)
                motion = max(motion, fastest)
                body.ringMoving = body.activeFor > 0f || fastest > RING_REST_SPEED
            }
        }
        for (k in 0 until contactCount) {
            val a = bodies[contacts[k * 2]]
            val b = bodies[contacts[k * 2 + 1]]
            if (a.ringMoving) dent(a, b)
            if (b.ringMoving) dent(b, a)
        }
        for (body in bodies) if (body.ringMoving) {
            body.fitDeformation()
            body.traceOutline()
        }
        motion = max(motion, collectWakes(dt))
        for (body in bodies) if (body.pressedFor >= 0f) {
            body.pressedFor += dt
            if (body.pressedFor > SQUISH_SECONDS) body.pressedFor = -1f else motion = max(motion, 1f)
        }
        if (intro && age < introLength) return 1f
        return sqrt(motion)
    }

    private fun sway(gravity: Gravity, dt: Float): Float {
        swayVelocityX += ((gravity.x * SWAY_REACH - swayX) * SWAY_STIFFNESS) * dt - gravity.shakeX * SWAY_FROM_SHAKE
        swayVelocityY += ((gravity.y * SWAY_REACH - swayY) * SWAY_STIFFNESS) * dt - gravity.shakeY * SWAY_FROM_SHAKE
        val damping = exp(-SWAY_DAMPING * dt)
        swayVelocityX *= damping
        swayVelocityY *= damping
        swayX += swayVelocityX * dt
        swayY += swayVelocityY * dt
        return (hypot(swayVelocityX, swayVelocityY) * dt).pow(2)
    }

    fun touch(x: Float, y: Float) {
        if (!touching) {
            nextTap = (nextTap + 1) % TAPS
            taps[nextTap * 4] = x
            taps[nextTap * 4 + 1] = y
            taps[nextTap * 4 + 2] = 0f
            taps[nextTap * 4 + 3] = 1f
            touchX = x
            touchY = y
            trailFrom = 0f
        }
        touching = true
        fingerX = x
        fingerY = y
    }

    val localWakes = FloatArray(WAKES * 4)
    val localWakeRadii = FloatArray(WAKES)
    val localTaps = FloatArray(TAPS * 4)

    fun touchesFor(body: Body, scaleX: Float, scaleY: Float) {
        val c = cos(body.spin)
        val s = sin(body.spin)
        val scale = max(min(scaleX, scaleY), 0.01f)
        for (slot in 0 until WAKES) {
            val dx = wakes[slot * 4] - body.x
            val dy = wakes[slot * 4 + 1] - body.y
            localWakes[slot * 4] = (c * dx + s * dy) / scaleX.coerceAtLeast(0.01f)
            localWakes[slot * 4 + 1] = (-s * dx + c * dy) / scaleY.coerceAtLeast(0.01f)
            localWakes[slot * 4 + 2] = c * wakes[slot * 4 + 2] + s * wakes[slot * 4 + 3]
            localWakes[slot * 4 + 3] = -s * wakes[slot * 4 + 2] + c * wakes[slot * 4 + 3]
            localWakeRadii[slot] = wakeRadii[slot] / scale
        }
        for (slot in 0 until TAPS) {
            val dx = taps[slot * 4] - body.x
            val dy = taps[slot * 4 + 1] - body.y
            localTaps[slot * 4] = (c * dx + s * dy) / scaleX.coerceAtLeast(0.01f)
            localTaps[slot * 4 + 1] = (-s * dx + c * dy) / scaleY.coerceAtLeast(0.01f)
            localTaps[slot * 4 + 2] = taps[slot * 4 + 2] / scale
            localTaps[slot * 4 + 3] = taps[slot * 4 + 3]
        }
    }

    fun release() {
        touching = false
    }

    private fun collectWakes(dt: Float): Float {
        if (touching) {
            val wantedX = ((fingerX - touchX) / dt * WAKE_SECONDS).coerceIn(-MAX_WAKE_PIXELS, MAX_WAKE_PIXELS)
            val wantedY = ((fingerY - touchY) / dt * WAKE_SECONDS).coerceIn(-MAX_WAKE_PIXELS, MAX_WAKE_PIXELS)
            touchWakeX += (wantedX - touchWakeX) * min(1f, dt * WAKE_EASE)
            touchWakeY += (wantedY - touchWakeY) * min(1f, dt * WAKE_EASE)
            trailFrom += hypot(fingerX - touchX, fingerY - touchY)
            touchX = fingerX
            touchY = fingerY
            if (trailFrom >= TRAIL_SPACING && hypot(touchWakeX, touchWakeY) > 0.5f) {
                trailFrom = 0f
                nextTrail = (nextTrail + 1) % WAKES
                trail[nextTrail * 4] = touchX
                trail[nextTrail * 4 + 1] = touchY
                trail[nextTrail * 4 + 2] = touchWakeX
                trail[nextTrail * 4 + 3] = touchWakeY
                trailLife[nextTrail] = 1f
            }
        } else {
            touchWakeX = 0f
            touchWakeY = 0f
        }
        var alive = false
        for (slot in 0 until TAPS) {
            if (taps[slot * 4 + 3] <= 0f) continue
            taps[slot * 4 + 2] += TAP_SPEED * dt
            taps[slot * 4 + 3] = max(0f, taps[slot * 4 + 3] - dt / TAP_SECONDS)
            alive = true
        }
        for (slot in 0 until WAKES) {
            trailLife[slot] = max(0f, trailLife[slot] - dt / TRAIL_SECONDS)
            val life = trailLife[slot] * trailLife[slot] * (3f - 2f * trailLife[slot])
            if (life > 0f) alive = true
            wakes[slot * 4] = trail[slot * 4]
            wakes[slot * 4 + 1] = trail[slot * 4 + 1]
            wakes[slot * 4 + 2] = trail[slot * 4 + 2] * life
            wakes[slot * 4 + 3] = trail[slot * 4 + 3] * life
            wakeRadii[slot] = if (life > 0f) WAKE_RADIUS_PIXELS else 0f
        }
        return if (alive || (touching && hypot(touchWakeX, touchWakeY) > 0.5f)) 1f else 0f
    }

    private fun turn(body: Body, movedX: Float, movedY: Float, gravity: Gravity, dt: Float) {
        val roll = if (hypot(movedX, movedY) < ROLL_DEADZONE) 0f
            else (movedX * gravity.y - movedY * gravity.x) / body.radius
        val wanted = (ROLL_COUPLING * roll + DRAG_TWIST * body.twist) / dt
        body.twist = 0f
        body.spinVelocity += (wanted - body.spinVelocity) * SPIN_GRIP - body.spin * SPIN_RETURN * dt
        body.spin = (body.spin + body.spinVelocity * dt).coerceIn(-MAX_SPIN, MAX_SPIN)
    }

    private fun stretch(body: Body, movedX: Float, movedY: Float, dt: Float) {
        var wantedX = 0f
        var wantedY = 0f
        val moved = hypot(movedX, movedY)
        if (body === dragged && moved > 0f) {
            val amount = min(MAX_STRETCH, moved / dt / body.radius * STRETCH_PER_SPEED)
            wantedX = movedX / moved * amount
            wantedY = movedY / moved * amount
        }
        body.stretchX += (wantedX - body.stretchX) * STRETCH_EASE
        body.stretchY += (wantedY - body.stretchY) * STRETCH_EASE
    }

    private fun wobble(body: Body, movedX: Float, movedY: Float, dt: Float): Float {
        body.aimRing()
        var fastest = 0f
        val ring = body.ring
        val target = body.target
        val velocity = body.ringVelocity
        val stiffness = if (body.activeFor > 0f) ACTIVE_STIFFNESS else RING_STIFFNESS
        for (i in 0 until RING) {
            val ix = i * 2
            val iy = ix + 1
            val before = ((i + RING - 1) % RING) * 2
            val after = ((i + 1) % RING) * 2
            val offsetX = ring[ix] - target[ix]
            val offsetY = ring[iy] - target[iy]
            val neighbourX = (ring[before] - target[before]) + (ring[after] - target[after]) - 2f * offsetX
            val neighbourY = (ring[before + 1] - target[before + 1]) + (ring[after + 1] - target[after + 1]) - 2f * offsetY
            val springX = -offsetX * stiffness + neighbourX * SURFACE_TENSION
            val springY = -offsetY * stiffness + neighbourY * SURFACE_TENSION
            velocity[ix] = (velocity[ix] + springX * dt - movedX * RING_INERTIA * body.wobbliness) * RING_DAMPING
            velocity[iy] = (velocity[iy] + springY * dt - movedY * RING_INERTIA * body.wobbliness) * RING_DAMPING
            ring[ix] += velocity[ix] * dt
            ring[iy] += velocity[iy] * dt
            val limit = body.radius * MAX_BULGE
            val bulgeX = ring[ix] - target[ix]
            val bulgeY = ring[iy] - target[iy]
            val bulge = hypot(bulgeX, bulgeY)
            if (bulge > limit) {
                ring[ix] -= bulgeX * (1f - limit / bulge)
                ring[iy] -= bulgeY * (1f - limit / bulge)
            }
            fastest = max(fastest, abs(velocity[ix]) + abs(velocity[iy]))
        }
        return fastest * dt
    }

    private fun dent(body: Body, other: Body) {
        val c = cos(body.spin)
        val s = sin(body.spin)
        for (i in 0 until RING) {
            val ix = i * 2
            val iy = ix + 1
            val worldX = body.x + c * body.ring[ix] - s * body.ring[iy]
            val worldY = body.y + s * body.ring[ix] + c * body.ring[iy]
            val dx = worldX - other.x
            val dy = worldY - other.y
            val distance = hypot(dx, dy)
            if (distance >= other.reach * DENT_REACH || distance == 0f) continue
            val limit = other.extent(atan2(dy, dx)) * DENT_REACH
            if (distance >= limit) continue
            val push = (limit - distance) / distance * DENT_SOFTNESS * body.wobbliness
            body.ring[ix] += (c * dx + s * dy) * push
            body.ring[iy] += (-s * dx + c * dy) * push
        }
    }

    private fun separate(collectContacts: Boolean) {
        for (i in bodies.indices) {
            val a = bodies[i]
            for (j in i + 1 until bodies.size) {
                val b = bodies[j]
                val dx = b.x - a.x
                val dy = b.y - a.y
                val distanceSquared = dx * dx + dy * dy
                val contactReach = (a.reach + b.reach) * CONTACT_REACH
                if (distanceSquared >= contactReach * contactReach || distanceSquared == 0f) continue
                val angle = atan2(dy, dx)
                val minimum = a.extent(angle) + b.extent(angle + PI.toFloat())
                if (collectContacts && distanceSquared < minimum * CONTACT_REACH * minimum * CONTACT_REACH) {
                    if (contactCount * 2 + 2 > contacts.size) contacts = contacts.copyOf(contacts.size * 2)
                    contacts[contactCount * 2] = i
                    contacts[contactCount * 2 + 1] = j
                    contactCount++
                }
                if (distanceSquared >= minimum * minimum || distanceSquared == 0f) continue
                val distance = sqrt(distanceSquared)
                val overlap = (minimum - distance) / distance
                val massA = a.radius * a.radius
                val massB = b.radius * b.radius
                val shareA = massB / (massA + massB)
                val shareB = massA / (massA + massB)
                a.x -= dx * overlap * shareA
                a.y -= dy * overlap * shareA
                b.x += dx * overlap * shareB
                b.y += dy * overlap * shareB
            }
        }
    }

    private fun confine(gravity: Gravity) {
        for (body in bodies) {
            val drift = if (body.dusty) 0f else ((pivot - body.app.weight) / pivot.coerceAtLeast(0.0001f)).coerceIn(0f, 1f)
            val overshoot = drift * MAX_DRIFT * body.radius * 2f
            val left = edgePadding + body.extent(PI.toFloat()) - overshoot * max(0f, gravity.x)
            val right = width - edgePadding - body.extent(0f) + overshoot * max(0f, -gravity.x)
            val top = topInset + edgePadding + body.extent(-PI.toFloat() / 2f) - overshoot * max(0f, gravity.y)
            val bottom = height - bottomInset - edgePadding - body.extent(PI.toFloat() / 2f) + overshoot * max(0f, -gravity.y)
            body.x = body.x.coerceIn(min(left, right), max(left, right))
            body.y = body.y.coerceIn(min(top, bottom), max(top, bottom))
            for (k in 0 until obstacles.size / 3) {
                val dx = body.x - obstacles[k * 3]
                val dy = body.y - obstacles[k * 3 + 1]
                val distance = hypot(dx, dy).coerceAtLeast(0.0001f)
                val needed = obstacles[k * 3 + 2] + body.extent(atan2(-dy, -dx))
                if (distance < needed) {
                    body.x = obstacles[k * 3] + dx / distance * needed
                    body.y = obstacles[k * 3 + 1] + dy / distance * needed
                }
            }
            for (k in 0 until corners.size / 3) {
                val centerX = corners[k * 3]
                val centerY = corners[k * 3 + 1]
                val dx = body.x - centerX
                val dy = body.y - centerY
                if (dx * (centerX - width / 2f) <= 0f || dy * (centerY - height / 2f) <= 0f) continue
                val distance = hypot(dx, dy)
                val allowed = corners[k * 3 + 2] - edgePadding * CORNER_PADDING - body.extent(atan2(dy, dx)) + overshoot
                if (allowed > 0f && distance > allowed) {
                    body.x = centerX + dx / distance * allowed
                    body.y = centerY + dy / distance * allowed
                }
            }
        }
    }

    fun press(body: Body): Pair<Float, Float> = pressSquish(body.pressedFor)

    fun bodyAt(position: Offset): Body? {
        bodies.lastOrNull {
            if (appear(it) <= 0f) return@lastOrNull false
            val dx = it.x - position.x
            val dy = it.y - position.y
            dx * dx + dy * dy <= it.extent(atan2(-dy, -dx)).pow(2)
        }?.let { return it }
        return bodies.filter { appear(it) > 0f && hypot(it.x - position.x, it.y - position.y) <= touchReach }
            .minByOrNull { hypot(it.x - position.x, it.y - position.y) }
    }
}

internal const val TAU = 6.2831855f
internal const val ACTIVE_SECONDS = 1.6f
internal const val HALO_REACH = 1.45f

private const val PROFILE = 48
private const val RAMP_STEPS = 16
private const val PATCH_STEPS = 8
private const val RAMP_START_MIX = 0.3f
private const val RAMP_END_MIX = 0.85f
private const val PATCH_PURITY = 0.45f
private const val PATCH_FROM = 0.12f
private const val PATCH_THRESHOLD_BASE = 0.82f
private const val IRREGULARITY = 0.07f
private const val SMALLEST_SHARE = 0.07f
private const val TOP_BOOST = 0.8f
private const val GRAVITY = 3200f
private const val MIN_TILT_RESPONSE = 0.25f
private const val TILT_SIGN_SOFTNESS = 0.05f
private const val MAX_DRIFT = 0.6f
private const val MAX_BLACK = 0.35f
private const val FORGET_BELOW = 0.12f
private const val DAMPING = 0.92f
private const val SOLVER_ITERATIONS = 4
private const val RING_STIFFNESS = 420f
private const val ACTIVE_STIFFNESS = 120f
private const val SURFACE_TENSION = 450f
private const val MAX_BULGE = 0.3f
private const val RING_REST_SPEED = 4f
private const val RING_DAMPING = 0.86f
private const val RING_INERTIA = 7f
private const val CONTACT_REACH = 1.15f
private const val DENT_REACH = 1.02f
private const val DENT_SOFTNESS = 0.4f
private const val SHAKE_TO_VELOCITY = 10f
private const val LITE_BELOW = 2.2f
private const val DRAG_FOLLOW = 18f
private const val EDGE_PADDING = 0.45f
private const val TOUCH_REACH = 2.2f
private const val CORNER_PADDING = 2.5f
private const val ROLL_DEADZONE = 0.4f
private const val CALM_TILT_PER_SECOND = 0.2f
private const val CALM_AFTER = 3f
private const val REST_AFTER_CALM = 2f
private const val REST_SPEED = 0.5f
private const val CALMING = 12f
private const val SWAY_REACH = 12f
private const val SWAY_STIFFNESS = 30f
private const val SWAY_DAMPING = 3f
private const val SWAY_FROM_SHAKE = 20f
private const val WAKE_SECONDS = 0.04f
private const val MAX_WAKE_PIXELS = 45f
private const val WAKE_EASE = 14f
private const val WAKE_RADIUS_PIXELS = 216f
private const val TRAIL_SPACING = 70f
private const val TRAIL_SECONDS = 0.9f
private const val TAP_SPEED = 520f
private const val TAP_SECONDS = 0.9f
private const val DUST_PULL = 18f
private const val STRETCH_PER_SPEED = 0.06f
private const val MAX_STRETCH = 0.35f
private const val STRETCH_EASE = 0.3f
private const val ROLL_COUPLING = 0.25f
private const val DRAG_TWIST = 0.5f
private const val SPIN_GRIP = 0.15f
private const val SPIN_RETURN = 6f
private const val MAX_SPIN = 0.5f
private const val POP_SECONDS = 0.9f
private const val POP_STAGGER = 0.07f
private const val POP_SPREAD = 1.8f
private const val GROW_SECONDS = 0.45f
private const val POP_DAMPING = 0.45f
private const val POP_FREQUENCY = 16f
private const val HALO_ALPHA = 0.2f
