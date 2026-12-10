package dev.jonnybel.bloops

import android.content.ClipData
import android.content.ClipboardManager
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.RangeSlider
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderColors
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppList(
    apps: List<LaunchableApp>,
    settings: AppSettings,
    loading: Boolean,
    onDismiss: () -> Unit,
    onRefresh: () -> Unit,
    onOpen: (LaunchableApp) -> Unit,
    onSetHidden: (packageName: String, hidden: Boolean) -> Unit,
    onSetColour: (packageName: String, blend: Blend?) -> Unit,
    onUpdateSettings: (save: Boolean, reloadApps: Boolean, transform: (AppSettings) -> AppSettings) -> Unit,
) {
    var showingSettings by remember { mutableStateOf(false) }
    var showingHidden by remember { mutableStateOf(false) }
    var colouringApp by remember { mutableStateOf<String?>(null) }
    val snackbar = remember { SnackbarHostState() }
    val sheetScope = rememberCoroutineScope()

    ModalBottomSheet(onDismissRequest = onDismiss) {
        BackHandler(enabled = showingSettings) {
            showingSettings = false
        }
        if (showingSettings) {
            SettingsPage(
                settings = settings,
                onBack = { showingSettings = false },
                onUpdateSettings = onUpdateSettings,
            )
            return@ModalBottomSheet
        }
        Column(Modifier.fillMaxHeight()) {
            Column(Modifier.fillMaxWidth().padding(horizontal = SHEET_MARGIN)) {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    SheetAction("Refresh", PAINT_YELLOW, Color.Black, Modifier.weight(1f), onRefresh)
                    SettingsButton { showingSettings = true }
                }
                Spacer(Modifier.height(20.dp))
                Choice(UsageRange.entries, settings.range, { it.label }) { picked ->
                    onUpdateSettings(true, true) { it.copy(range = picked) }
                }
                if (loading) LinearProgressIndicator(Modifier.fillMaxWidth().padding(top = 6.dp).height(2.dp))
                else Spacer(Modifier.height(8.dp))
            }
            val allowed = apps.filterNot { it.hidden }.sortedByDescending { it.foregroundMillis }
            val hidden = apps.filter { it.hidden }.sortedByDescending { it.foregroundMillis }
            PrimaryTabRow(
                selectedTabIndex = if (showingHidden) 1 else 0,
                containerColor = Color.Transparent,
                modifier = Modifier.padding(top = 12.dp),
            ) {
                Tab(selected = !showingHidden, onClick = { showingHidden = false }, text = { Text("Allowed ${allowed.size}") })
                Tab(selected = showingHidden, onClick = { showingHidden = true }, text = { Text("Hidden ${hidden.size}") })
            }
            Text(
                if (showingHidden) "Swipe right to show" else "Swipe left to hide",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = SHEET_MARGIN, end = SHEET_MARGIN, top = 12.dp, bottom = 4.dp),
            )
            Box(Modifier.fillMaxWidth().weight(1f)) {
                LazyColumn(Modifier.fillMaxSize().navigationBarsPadding()) {
                    items(if (showingHidden) hidden else allowed, key = { it.component.flattenToString() }) { app ->
                        val packageName = app.component.packageName
                        AppRow(
                            app = app,
                            loading = loading,
                            isColouring = colouringApp == packageName,
                            onToggleColour = {
                                colouringApp = if (colouringApp == packageName) null else packageName
                            },
                            onOpen = { onOpen(app) },
                            onToggleHidden = { toggled ->
                                val hide = !toggled.hidden
                                onSetHidden(toggled.component.packageName, hide)
                                sheetScope.launch {
                                    snackbar.currentSnackbarData?.dismiss()
                                    val result = snackbar.showSnackbar(
                                        "${toggled.label} ${if (hide) "hidden" else "shown"}",
                                        "Undo",
                                        duration = SnackbarDuration.Short,
                                    )
                                    if (result == SnackbarResult.ActionPerformed) {
                                        onSetHidden(toggled.component.packageName, toggled.hidden)
                                    }
                                }
                            },
                            onSetColour = onSetColour,
                        )
                    }
                }
                SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter).navigationBarsPadding())
            }
        }
    }
}

@Composable
private fun AppRow(
    app: LaunchableApp,
    loading: Boolean,
    isColouring: Boolean,
    onToggleColour: () -> Unit,
    onOpen: () -> Unit,
    onToggleHidden: (LaunchableApp) -> Unit,
    onSetColour: (packageName: String, blend: Blend?) -> Unit,
) {
    val scope = rememberCoroutineScope()
    var width by remember { mutableFloatStateOf(1f) }
    val direction = if (app.hidden) 1f else -1f
    var offset by remember(app.component, app.hidden) { mutableFloatStateOf(0f) }
    var finishing by remember(app.component, app.hidden) { mutableStateOf(false) }

    fun finish() {
        if (finishing) return
        finishing = true
        scope.launch {
            animate(offset, width * direction, animationSpec = tween(140)) { value, _ -> offset = value }
            onToggleHidden(app)
        }
    }

    Box(Modifier.fillMaxWidth().onSizeChanged { width = it.width.toFloat() }) {
        if (offset != 0f) {
            Box(
                Modifier.matchParentSize().background(Color(if (app.hidden) PAINT_BLUE else PAINT_RED)).padding(horizontal = 24.dp),
                contentAlignment = if (app.hidden) Alignment.CenterStart else Alignment.CenterEnd,
            ) { Text(if (app.hidden) "Show" else "Hide", color = Color.White) }
        }
        Row(
            modifier = Modifier
                .offset { IntOffset(offset.roundToInt(), 0) }
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.surfaceContainerLow)
                .draggable(
                    orientation = Orientation.Horizontal,
                    enabled = !finishing,
                    state = rememberDraggableState { delta ->
                        offset = ((offset + delta) * direction).coerceIn(0f, width) * direction
                        if (abs(offset) > width * SWIPE_AUTO_COMPLETE) finish()
                    },
                    onDragStopped = {
                        if (abs(offset) > width * SWIPE_THRESHOLD) finish()
                        else animate(offset, 0f, animationSpec = spring()) { value, _ -> offset = value }
                    },
                )
                .clickable(onClick = onOpen)
                .heightIn(min = 56.dp)
                .padding(start = SHEET_MARGIN, end = SHEET_MARGIN - 11.dp)
                .alpha(if (app.rarelyUsed && !app.hidden) 0.4f else 1f),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Image(app.listIcon.asImageBitmap(), contentDescription = null, modifier = Modifier.size(28.dp))
            Text(app.label, style = MaterialTheme.typography.bodyLarge, maxLines = 1, modifier = Modifier.weight(1f))
            UsageSummary(app.foregroundMillis, app.launches, loading)
            Box(
                Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .clickable(onClick = onToggleColour),
                contentAlignment = Alignment.Center,
            ) {
                ColourPie(
                    app.blend,
                    Modifier
                        .size(26.dp)
                        .clip(CircleShape)
                        .border(if (app.customMix != null) 2.dp else 0.dp, Color.White, CircleShape),
                )
            }
        }
    }
    if (isColouring) ColourChoices(app, onSetColour)
}

@Composable
private fun UsageSummary(foregroundMillis: Long, launches: Int, loading: Boolean) {
    Text(
        "${duration(foregroundMillis)} · ${launches}×",
        style = MaterialTheme.typography.bodySmall,
        color = Color.White.copy(alpha = if (loading) 0.25f else 0.6f),
    )
}

private fun duration(millis: Long): String {
    val minutes = millis / 60_000
    return when {
        minutes < 1 -> "<1m"
        minutes < 60 -> "${minutes}m"
        minutes % 60 == 0L -> "${minutes / 60}h"
        else -> "${minutes / 60}h ${"%02d".format(minutes % 60)}m"
    }
}

@Composable
private fun ColourPie(blend: Blend, modifier: Modifier) {
    val brush = remember(blend.yellow, blend.blue, blend.red) { paintedSweep(blend) }
    Canvas(modifier) {
        rotate(-90f) { drawCircle(brush) }
        drawCircle(
            Brush.radialGradient(
                0f to Color.White.copy(alpha = 0.35f),
                1f to Color.Transparent,
                center = Offset(size.width * 0.35f, size.height * 0.3f),
                radius = size.minDimension * 0.45f,
            ),
        )
    }
}

private fun paintedSweep(blend: Blend): Brush {
    val total = (blend.yellow + blend.blue + blend.red).coerceAtLeast(0.0001f)
    val slices = blend.primaries().filter { it.second / total > 0.01f }.map { it.first to it.second / total }
    if (slices.size == 1) return SolidColor(Color(slices[0].first))
    val stops = mutableListOf<Pair<Float, Color>>()
    var start = 0f
    slices.forEachIndexed { index, (paint, share) ->
        val next = slices[(index + 1) % slices.size].first
        val blur = min(PIE_BLEND, share / 2f)
        val end = start + share
        stops += start + blur to Color(paint)
        stops += end - blur to Color(paint)
        stops += end to Color(mixPaints(paint, next, 0.5f))
        start = end
    }
    val wrap = Color(mixPaints(slices.last().first, slices.first().first, 0.5f))
    return Brush.sweepGradient(*(listOf(0f to wrap) + stops.dropLast(1) + listOf(1f to wrap)).toTypedArray())
}

@Composable
private fun ColourChoices(
    app: LaunchableApp,
    onSetColour: (packageName: String, blend: Blend?) -> Unit,
) {
    val packageName = app.component.packageName
    var steps by remember(packageName, app.customMix, app.blend) {
        val mix = app.customMix
        mutableStateOf(
            if (mix != null) listOf(mix.yellow, mix.blue, mix.red)
            else listOf(app.blend.yellow, app.blend.blue, app.blend.red).map { (it * COLOUR_STEPS).roundToInt().toFloat() },
        )
    }
    fun save() {
        if (steps.sum() <= 0f) return
        onSetColour(packageName, Blend(steps[0], steps[1], steps[2]))
    }
    Column(
        Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surfaceContainerLow)
            .padding(start = SHEET_MARGIN + 42.dp, end = SHEET_MARGIN, bottom = 4.dp),
    ) {
        listOf("Yellow" to PAINT_YELLOW, "Blue" to PAINT_BLUE, "Red" to PAINT_RED).forEachIndexed { index, (name, paint) ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(name, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.width(64.dp))
                DragSlider(
                    value = steps[index],
                    onValueChange = { value -> steps = steps.toMutableList().also { it[index] = value } },
                    onValueChangeFinished = ::save,
                    valueRange = 0f..COLOUR_STEPS.toFloat(),
                    steps = COLOUR_STEPS - 1,
                    colors = SliderDefaults.colors(thumbColor = Color(paint), activeTrackColor = Color(paint)),
                    modifier = Modifier.weight(1f),
                )
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.heightIn(min = 48.dp)) {
            Text(
                if (steps.sum() <= 0f) "Pick at least one colour" else if (app.customMix != null) "Your mix" else "Default mix",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f),
            )
            if (app.customMix != null) {
                TextButton(onClick = { onSetColour(packageName, null) }) { Text("Reset") }
            }
        }
    }
}

@Composable
private fun SettingsPage(
    settings: AppSettings,
    onBack: () -> Unit,
    onUpdateSettings: (save: Boolean, reloadApps: Boolean, transform: (AppSettings) -> AppSettings) -> Unit,
) {
    val context = LocalContext.current
    Column(
        Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = SHEET_MARGIN)
            .padding(bottom = 32.dp)
            .navigationBarsPadding(),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(
                onClick = onBack,
                modifier = Modifier.offset(x = (-12).dp).semantics { contentDescription = "Back" },
            ) { BackChevron() }
            Text("Settings", style = MaterialTheme.typography.titleLarge, modifier = Modifier.offset(x = (-4).dp))
        }

        SettingsSection("Look")
        SettingLabel("Theme")
        Choice(Theme.entries, settings.theme, { it.label }) { picked ->
            onUpdateSettings(true, false) { it.copy(theme = picked) }
        }
        SettingLabel("Shine")
        Choice(Shine.entries, settings.shine, { it.label }) { picked ->
            onUpdateSettings(true, false) { it.copy(shine = picked) }
        }
        SettingSwitch("Stars", settings.stars) { checked ->
            onUpdateSettings(true, false) { it.copy(stars = checked) }
        }

        SettingsSection("Shapes")
        val sizeRange = settings.smallestDiameter..settings.largestDiameter
        val largest = if (sizeRange.endInclusive >= LARGEST_DIAMETER_DP) "no limit" else "${sizeRange.endInclusive.toInt()} dp"
        SettingLabel("Size", "${sizeRange.start.toInt()} dp – $largest")
        DragRangeSlider(
            value = sizeRange,
            onValueChange = { picked ->
                onUpdateSettings(false, false) {
                    it.copy(smallestDiameter = picked.start, largestDiameter = picked.endInclusive)
                }
            },
            onValueChangeFinished = { onUpdateSettings(true, false) { it } },
            valueRange = SMALLEST_DIAMETER_DP..LARGEST_DIAMETER_DP,
        )
        SettingLabel("Screen fill", "${(settings.fill * 100).roundToInt()}%")
        DragSlider(
            value = settings.fill,
            onValueChange = { value ->
                onUpdateSettings(false, false) { it.copy(fill = (value * 100).roundToInt() / 100f) }
            },
            onValueChangeFinished = { onUpdateSettings(true, false) { it } },
            valueRange = 0.3f..0.9f,
        )
        SettingLabel("Gravity", if (settings.gravity < 0.34f) "Low, more shapes float" else if (settings.gravity > 0.75f) "High, almost none float" else "Medium")
        DragSlider(
            value = settings.gravity,
            onValueChange = { value ->
                onUpdateSettings(false, false) { it.copy(gravity = value) }
            },
            onValueChangeFinished = { onUpdateSettings(true, false) { it } },
            valueRange = 0f..1f,
        )

        SettingsSection("Apps")
        var minimumStep by remember(settings.minimumMinutes) {
            mutableFloatStateOf(
                MINIMUM_MINUTE_STEPS.indices
                    .minBy { abs(MINIMUM_MINUTE_STEPS[it] - settings.minimumMinutes) }
                    .toFloat(),
            )
        }
        val pickedMinutes = MINIMUM_MINUTE_STEPS[minimumStep.roundToInt().coerceIn(0, MINIMUM_MINUTE_STEPS.lastIndex)]
        SettingLabel(
            if (settings.dustyCorner) "Dusty corner for apps under" else "Hide apps used less than",
            if (pickedMinutes == 0) "0m" else duration(pickedMinutes * 60_000L),
        )
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Switch(
                checked = settings.dustyCorner,
                onCheckedChange = { checked ->
                    onUpdateSettings(true, false) { it.copy(dustyCorner = checked) }
                },
                modifier = Modifier.semantics { contentDescription = "Dusty corner" },
            )
            DragSlider(
                value = minimumStep,
                onValueChange = { minimumStep = it },
                onValueChangeFinished = {
                    val minutes = MINIMUM_MINUTE_STEPS[minimumStep.roundToInt().coerceIn(0, MINIMUM_MINUTE_STEPS.lastIndex)]
                    onUpdateSettings(true, true) { it.copy(minimumMinutes = minutes) }
                },
                valueRange = 0f..(MINIMUM_MINUTE_STEPS.size - 1).toFloat(),
                steps = MINIMUM_MINUTE_STEPS.size - 2,
                modifier = Modifier.weight(1f),
            )
        }

        SettingsSection("Screen edges")
        SettingSwitch("Stay below the status bar", settings.topSpace) { checked ->
            onUpdateSettings(true, false) { it.copy(topSpace = checked) }
        }
        SettingSwitch("Stay above the navigation bar", settings.bottomSpace) { checked ->
            onUpdateSettings(true, false) { it.copy(bottomSpace = checked) }
        }

        var hasCrashLog by remember { mutableStateOf(CrashLog.read(context) != null) }
        if (hasCrashLog) {
            SettingsSection("Diagnostics")
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
            ) {
                TextButton(
                    onClick = {
                        CrashLog.read(context)?.let { log ->
                            context.getSystemService(ClipboardManager::class.java)
                                ?.setPrimaryClip(ClipData.newPlainText("Bloops crash log", log))
                        }
                    },
                ) { Text("Copy last crash log") }
                Spacer(Modifier.weight(1f))
                TextButton(
                    onClick = {
                        CrashLog.clear(context)
                        hasCrashLog = false
                    },
                ) { Text("Clear", color = MaterialTheme.colorScheme.onSurfaceVariant) }
            }
        }

        Spacer(Modifier.height(28.dp))
        Text(
            "Bloops v${BuildConfig.VERSION_NAME} · GPL-3.0\nColour mixing adapted from spectral.js (MIT)",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun DragSlider(
    value: Float,
    onValueChange: (Float) -> Unit,
    onValueChangeFinished: () -> Unit,
    valueRange: ClosedFloatingPointRange<Float>,
    modifier: Modifier = Modifier,
    steps: Int = 0,
    colors: SliderColors = SliderDefaults.colors(),
) {
    val current by rememberUpdatedState(value)
    val change by rememberUpdatedState(onValueChange)
    val finish by rememberUpdatedState(onValueChangeFinished)
    Box(modifier) {
        Slider(value, onValueChange, valueRange = valueRange, steps = steps, colors = colors, onValueChangeFinished = onValueChangeFinished)
        Box(
            Modifier.matchParentSize().pointerInput(valueRange, steps) {
                var raw = 0f
                detectHorizontalDragGestures(
                    onDragStart = { raw = current },
                    onDragEnd = { finish() },
                    onDragCancel = { finish() },
                    onHorizontalDrag = { pointer, dx ->
                        pointer.consume()
                        raw = dragged(raw, dx, size.width, valueRange)
                        change(snapped(raw, valueRange, steps))
                    },
                )
            },
        )
    }
}

@Composable
private fun DragRangeSlider(
    value: ClosedFloatingPointRange<Float>,
    onValueChange: (ClosedFloatingPointRange<Float>) -> Unit,
    onValueChangeFinished: () -> Unit,
    valueRange: ClosedFloatingPointRange<Float>,
) {
    val current by rememberUpdatedState(value)
    val change by rememberUpdatedState(onValueChange)
    val finish by rememberUpdatedState(onValueChangeFinished)
    Box {
        RangeSlider(value, onValueChange, valueRange = valueRange, onValueChangeFinished = onValueChangeFinished)
        Box(
            Modifier.matchParentSize().pointerInput(valueRange) {
                var movingStart = true
                var raw = 0f
                detectHorizontalDragGestures(
                    onDragStart = { position ->
                        val touched = valueRange.start + position.x / size.width * (valueRange.endInclusive - valueRange.start)
                        movingStart = abs(touched - current.start) <= abs(touched - current.endInclusive)
                        raw = if (movingStart) current.start else current.endInclusive
                    },
                    onDragEnd = { finish() },
                    onDragCancel = { finish() },
                    onHorizontalDrag = { pointer, dx ->
                        pointer.consume()
                        raw = dragged(raw, dx, size.width, valueRange)
                        change(if (movingStart) min(raw, current.endInclusive)..current.endInclusive else current.start..max(raw, current.start))
                    },
                )
            },
        )
    }
}

private fun dragged(raw: Float, dx: Float, width: Int, range: ClosedFloatingPointRange<Float>) =
    (raw + dx / width.coerceAtLeast(1) * (range.endInclusive - range.start)).coerceIn(range.start, range.endInclusive)

private fun snapped(raw: Float, range: ClosedFloatingPointRange<Float>, steps: Int): Float {
    if (steps <= 0) return raw
    val step = (range.endInclusive - range.start) / (steps + 1)
    return range.start + ((raw - range.start) / step).roundToInt() * step
}

@Composable
private fun SettingsSection(title: String) {
    Text(
        title,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(top = 28.dp, bottom = 4.dp),
    )
}

@Composable
private fun SettingLabel(label: String, value: String? = null) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(top = 12.dp, bottom = 4.dp)) {
        Text(label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
        if (value != null) Text(value, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun <T> Choice(options: List<T>, selected: T, label: (T) -> String, onPick: (T) -> Unit) {
    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
        options.forEachIndexed { index, option ->
            SegmentedButton(
                selected = selected == option,
                onClick = { onPick(option) },
                shape = SegmentedButtonDefaults.itemShape(index, options.size),
            ) { Text(label(option), maxLines = 1) }
        }
    }
}

@Composable
private fun BackChevron() {
    val ink = MaterialTheme.colorScheme.onSurface
    Canvas(Modifier.size(24.dp)) {
        val stroke = 2.dp.toPx()
        val path = Path().apply {
            moveTo(size.width * 0.62f, size.height * 0.22f)
            lineTo(size.width * 0.34f, size.height * 0.5f)
            lineTo(size.width * 0.62f, size.height * 0.78f)
        }
        drawPath(path, ink, style = Stroke(width = stroke, cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}

@Composable
private fun SettingSwitch(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp).toggleable(value = checked, role = Role.Switch, onValueChange = onChange),
    ) {
        Text(label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = null)
    }
}

@Composable
private fun SettingsButton(onClick: () -> Unit) {
    Button(
        onClick = onClick,
        modifier = Modifier.size(56.dp).semantics { contentDescription = "Settings" },
        shape = RoundedCornerShape(20.dp),
        contentPadding = PaddingValues(0.dp),
        colors = ButtonDefaults.buttonColors(containerColor = Color(BACKDROP_BUTTON)),
    ) {
        Canvas(Modifier.size(30.dp)) {
            val center = Offset(size.width / 2f, size.height / 2f)
            val outer = size.minDimension * 0.42f
            val tooth = size.minDimension * 0.16f
            for (index in 0 until 8) {
                rotate(index * 45f, center) {
                    drawRoundRect(
                        Color.White,
                        topLeft = Offset(center.x - tooth / 2f, center.y - outer - tooth * 0.15f),
                        size = Size(tooth, tooth),
                        cornerRadius = CornerRadius(tooth * 0.25f),
                    )
                }
            }
            drawCircle(Color.White, outer * 0.82f, center)
            drawCircle(Color(BACKDROP_BUTTON), outer * 0.36f, center)
        }
    }
}

@Composable
private fun SheetAction(label: String, paint: Int, ink: Color, modifier: Modifier, onClick: () -> Unit) {
    Button(
        onClick = onClick,
        modifier = modifier.height(56.dp),
        shape = RoundedCornerShape(20.dp),
        colors = ButtonDefaults.buttonColors(containerColor = Color(paint), contentColor = ink),
    ) { Text(label, style = MaterialTheme.typography.titleMedium) }
}

private const val COLOUR_STEPS = 4
private val SHEET_MARGIN = 24.dp
private const val PIE_BLEND = 0.09f
private const val BACKDROP_BUTTON = 0xFF6B3FA0.toInt()
private const val SWIPE_THRESHOLD = 0.35f
private const val SWIPE_AUTO_COMPLETE = 0.65f
