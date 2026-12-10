package dev.jonnybel.bloops

import android.Manifest
import android.app.AppOpsManager
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.content.pm.ResolveInfo
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.Drawable
import android.os.Process
import androidx.core.content.edit
import androidx.core.graphics.drawable.toBitmap
import org.json.JSONObject
import java.util.concurrent.ConcurrentHashMap
import kotlin.concurrent.thread
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.sqrt

const val PAINT_YELLOW = 0xFFF5C518.toInt()
const val PAINT_BLUE = 0xFF0A5BC4.toInt()
const val PAINT_RED = 0xFFB0193A.toInt()
const val PAINT_BLACK = 0xFF000000.toInt()
const val PAINT_WHITE = 0xFFFFFFFF.toInt()
const val PAINT_PURPLE = 0xFF8A4FE8.toInt()
const val PAINT_ORANGE = 0xFFF08A2C.toInt()
const val PAINT_GREEN = 0xFF3FB45A.toInt()

const val USAGE_CHECK_MILLIS = 30L * 60 * 1000

private const val SINKING_MINUTES_PER_WEEK = 30f
private const val SINKING_WEIGHT = 0.3f
private const val ABSOLUTE_CURVE = 0.3f
private const val BELOW_SINKING_CURVE = 1.5f
private const val JITTER = 0.08f
private const val NAVY = 0.14f
private const val LIGHT = 0.12f
private const val MIN_VALID_TIMESTAMP_MILLIS = 1_420_070_400_000L // 2015-01-01T00:00:00Z
private val WORD_SPLIT_REGEX = Regex("[^a-z0-9]+")

data class Blend(val yellow: Float, val blue: Float, val red: Float, val shade: Float = 0f) {
    fun primaries(): List<Pair<Int, Float>> = listOf(PAINT_YELLOW to yellow, PAINT_BLUE to blue, PAINT_RED to red)
}

data class LaunchableApp(
    val component: ComponentName,
    val label: String,
    val icon: Bitmap,
    val listIcon: Bitmap,
    val foregroundMillis: Long,
    val iconIsMonochrome: Boolean,
    val blend: Blend,
    val customMix: Blend?,
    val weight: Float,
    val launches: Int,
    val hidden: Boolean,
    val rarelyUsed: Boolean,
)

fun mixPaints(from: Int, to: Int, share: Float): Int {
    val middle = when (setOf(from, to)) {
        setOf(PAINT_BLUE, PAINT_RED) -> PAINT_PURPLE
        setOf(PAINT_RED, PAINT_YELLOW) -> PAINT_ORANGE
        setOf(PAINT_YELLOW, PAINT_BLUE) -> PAINT_GREEN
        else -> return SpectralPaint.mix(from to 1f - share, to to share)
    }
    return if (share < 0.5f) SpectralPaint.mix(from to 1f - 2f * share, middle to 2f * share)
    else SpectralPaint.mix(middle to 2f - 2f * share, to to 2f * share - 1f)
}

internal fun targetsFrom(times: Map<String, Long>, weeks: Float, unmeasured: Set<String>): Map<String, Float> {
    val most = times.filterKeys { it !in unmeasured }.values.maxOrNull()?.takeIf { it > 0L }?.toFloat() ?: return emptyMap()
    val safeWeeks = weeks.coerceAtLeast(1f / 7f)
    val sinkingMillis = SINKING_MINUTES_PER_WEEK * 60_000f * safeWeeks
    return times.mapValues { (_, rawMillis) ->
        val millis = rawMillis.coerceAtLeast(0L)
        val relative = sqrt(millis / most)
        val share = millis / sinkingMillis
        val absolute = SINKING_WEIGHT * share.pow(if (share < 1f) BELOW_SINKING_CURVE else ABSOLUTE_CURVE)
        max(relative, absolute).coerceIn(0f, 1f)
    }
}

internal fun blendForHue(hue: Float): Blend {
    val anchors = listOf(
        0f to Blend(0f, 0f, 1f),
        30f to Blend(0.5f, 0f, 0.5f),
        60f to Blend(1f, 0f, 0f),
        120f to Blend(0.5f, 0.5f, 0f),
        230f to Blend(0f, 1f, 0f),
        290f to Blend(0f, 0.5f, 0.5f),
        360f to Blend(0f, 0f, 1f),
    )
    val upper = anchors.indexOfFirst { it.first >= hue }.coerceAtLeast(1)
    val (startHue, start) = anchors[upper - 1]
    val (endHue, end) = anchors[upper]
    val t = (hue - startHue) / (endHue - startHue)
    return Blend(
        start.yellow + (end.yellow - start.yellow) * t,
        start.blue + (end.blue - start.blue) * t,
        start.red + (end.red - start.red) * t,
    )
}

internal fun jitter(blend: Blend, packageName: String): Blend {
    val hash = packageName.hashCode()
    fun shift(bits: Int) = (((hash ushr bits) and 0xFF) / 255f - 0.5f) * 2 * JITTER
    val yellow = max(0f, blend.yellow + shift(0))
    val blue = max(0f, blend.blue + shift(8))
    val red = max(0f, blend.red + shift(16))
    val total = (yellow + blue + red).takeIf { abs(it) > 0f } ?: 1f
    return Blend(yellow / total, blue / total, red / total, blend.shade)
}

internal fun blendForMeaning(packageName: String, label: String): Blend? {
    val words = "$packageName $label".lowercase().split(WORD_SPLIT_REGEX).filter { it.isNotEmpty() }
    return MEANINGS.firstOrNull { (keywords, _) ->
        keywords.any { keyword ->
            if (keyword.endsWith("*")) words.any { it.startsWith(keyword.dropLast(1)) } else keyword in words
        }
    }?.second
}

internal val MEANINGS = listOf(
    listOf("claude", "chatgpt", "gemini", "kimi", "perplexity") to Blend(0.14f, 0.60f, 0.26f, NAVY * 0.4f),
    listOf("chess", "lichess") to Blend(0.65f, 0.15f, 0.20f),
    listOf("playercompanion", "dndbeyond") to Blend(0.68f, 0.02f, 0.30f),
    listOf("maps") to Blend(0.30f, 0.70f, 0.00f),
    listOf("meditat*", "pause", "screentime", "focus", "weather", "nature", "animal*", "plant*") to Blend(0.50f, 0.50f, 0.00f),
    listOf("letterboxd") to Blend(0.45f, 0.35f, 0.20f, NAVY * 0.4f),
    listOf("swarm", "foursquare", "goodreads") to Blend(0.10f, 0.80f, 0.10f, NAVY),
    listOf("slack") to Blend(0.05f, 0.75f, 0.20f, NAVY * 0.7f),
    listOf("messag*", "chat", "signal", "telegram", "whatsapp", "discord", "sms", "beeper", "element") to Blend(0.05f, 0.45f, 0.50f, NAVY * 0.4f),
    listOf("bank*", "pay", "paypal", "finance", "wallet", "dkb", "n26", "revolut", "invest*", "trade", "tax", "scalable", "getsafe", "insurance", "klarna") to Blend(0.05f, 0.90f, 0.05f, NAVY),
    listOf("brave") to Blend(0.35f, 0.45f, 0.20f),
    listOf("browser", "chrome", "firefox", "vanadium", "duckduckgo") to Blend(0.35f, 0.60f, 0.05f),
    listOf("fitbit", "health", "sleep") to Blend(0.10f, 0.90f, 0.00f, -LIGHT),
    listOf("fitness", "workout*", "running", "strava", "yoga", "gym", "sport*", "urbansportsclub") to Blend(0.60f, 0.00f, 0.40f),
    listOf("uber", "bolt", "bvg", "bahn", "hafas", "flight*", "booking", "airbnb", "transit", "taxi") to Blend(0.05f, 0.85f, 0.10f, NAVY * 0.85f),
    listOf("wolt", "lieferando", "food") to Blend(0.20f, 0.75f, 0.05f, NAVY * 0.7f),
    listOf("shop*", "amazon", "ebay", "zalando", "vinted", "kleinanzeigen") to Blend(0.50f, 0.00f, 0.50f),
    listOf("tinder", "bumble", "hinge", "dating", "feeld") to Blend(0.30f, 0.00f, 0.70f),
    listOf("spotify", "music", "podcast*", "tidal", "radio") to Blend(0.80f, 0.15f, 0.05f),
    listOf("steam", "game*", "games") to Blend(0.85f, 0.05f, 0.10f),
    listOf("camera", "photo*", "gallery") to Blend(0.00f, 0.50f, 0.50f),
    listOf("phone", "dialer", "calls") to Blend(0.05f, 0.05f, 0.90f, NAVY),
    listOf("contacts") to Blend(0.15f, 0.35f, 0.50f, -LIGHT),
    listOf("calculator", "translat*", "ocr") to Blend(0.05f, 0.95f, 0.00f, -LIGHT),
    listOf("mail", "gmail", "calendar", "authenticator", "password*", "pass", "bitwarden", "keyboard") to Blend(0.05f, 0.88f, 0.07f, NAVY * 0.75f),
    listOf("clock", "settings", "files", "notes", "simplenote", "drive", "docs", "office", "termux", "vpn", "whip") to Blend(0.10f, 0.85f, 0.05f),
)

class AppCatalog(private val context: Context) {
    private val packageManager = context.packageManager

    private val hiddenApps = context.getSharedPreferences("hidden", Context.MODE_PRIVATE)
    private val colours = context.getSharedPreferences("colours", Context.MODE_PRIVATE)
    private val savedUsage = context.getSharedPreferences("usage", Context.MODE_PRIVATE)

    fun setCustomBlend(packageName: String, blend: Blend) = colours.edit {
        putString(packageName, "${blend.yellow},${blend.blue},${blend.red}")
    }

    fun clearCustomBlend(packageName: String) = colours.edit {
        remove(packageName)
    }

    fun setColour(packageName: String, blend: Blend?) {
        if (blend == null) clearCustomBlend(packageName) else setCustomBlend(packageName, blend)
    }

    fun hasUsageAccess(): Boolean {
        val appOps = context.getSystemService(AppOpsManager::class.java)
        val mode = appOps.unsafeCheckOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), context.packageName)
        return mode == AppOpsManager.MODE_ALLOWED ||
            (mode == AppOpsManager.MODE_DEFAULT && context.checkSelfPermission(Manifest.permission.PACKAGE_USAGE_STATS) == PackageManager.PERMISSION_GRANTED)
    }

    fun load(settings: AppSettings, freshUsage: Boolean): List<LaunchableApp> = synchronized(drawnApps) {
        val launcherIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val activities = packageManager.queryIntentActivities(launcherIntent, PackageManager.ResolveInfoFlags.of(0))
            .filter { it.activityInfo.packageName != context.packageName }
        val activeKeys = activities.mapTo(HashSet(activities.size)) { componentKey(it) }
        drawnApps.keys.retainAll(activeKeys)

        val usage = usageFor(settings.range, freshUsage)
        val hidden = hiddenApps.getStringSet(HIDDEN_KEY, emptySet()).orEmpty()
        val targets = targetsFrom(usage.times, usage.weeks, homeScreens() + hidden)
        val customColours = colours.all.mapNotNull { (packageName, saved) ->
            val parts = (saved as? String)?.split(",")?.mapNotNull { it.toFloatOrNull() }
            if (parts?.size == 3 && parts.sum() > 0f) packageName to Blend(parts[0], parts[1], parts[2]) else null
        }.toMap()
        val minimumMillis = settings.minimumMinutes * 60_000L
        val now = System.currentTimeMillis()
        drawMissing(activities)
        return activities.mapNotNull { info ->
            val packageName = info.activityInfo.packageName
            val component = ComponentName(packageName, info.activityInfo.name)
            val key = component.flattenToString()
            val drawn = drawnApps[key] ?: runCatching { draw(info) }.getOrNull()?.also { drawnApps[key] = it } ?: return@mapNotNull null
            val rawWeight = targets[packageName] ?: 0f
            val effectiveWeight = applyNoveltyScale(rawWeight, drawn.firstInstallTime, now, settings.range.days)
            val iconPixels = if (effectiveWeight > LARGE_ICON_WEIGHT) LARGE_ICON_PIXELS else ICON_PIXELS
            val time = usage.times[packageName] ?: 0L
            val inNovelty = isInNoveltyWindow(drawn.firstInstallTime, now, settings.range.days)
            val rarelyUsed = settings.minimumMinutes > 0 && time < minimumMillis && !inNovelty
            LaunchableApp(
                component = component,
                label = drawn.label,
                icon = drawn.icon(iconPixels),
                listIcon = drawn.listIcon,
                foregroundMillis = time,
                iconIsMonochrome = drawn.monochrome != null,
                blend = customColours[packageName]?.let { mix ->
                    val total = mix.yellow + mix.blue + mix.red
                    Blend(mix.yellow / total, mix.blue / total, mix.red / total, drawn.blend.shade)
                } ?: drawn.blend,
                customMix = customColours[packageName],
                weight = effectiveWeight,
                launches = usage.launches[packageName] ?: 0,
                hidden = packageName in hidden,
                rarelyUsed = rarelyUsed,
            )
        }
    }

    private fun firstInstallTime(packageName: String): Long =
        runCatching { packageManager.getPackageInfo(packageName, PackageManager.PackageInfoFlags.of(0)).firstInstallTime }.getOrDefault(0L)

    fun usageIsStale(range: UsageRange): Boolean =
        usageByRange[range]?.let { System.currentTimeMillis() - it.fetchedAt >= USAGE_CHECK_MILLIS } ?: true

    fun prefetch() {
        UsageRange.entries.forEach { usageFor(it, fresh = false) }
    }

    private class Usage(val times: Map<String, Long>, val weeks: Float, val launches: Map<String, Int>, val fetchedAt: Long)

    private val usageByRange = ConcurrentHashMap<UsageRange, Usage>()

    @Synchronized
    private fun usageFor(range: UsageRange, fresh: Boolean): Usage {
        val now = System.currentTimeMillis()
        if (!fresh) (usageByRange[range] ?: savedUsage(range)?.also { usageByRange[range] = it })?.let { return it }
        val start = range.days?.let { now - it * 24 * 60 * 60 * 1000 } ?: 0L
        val launches = launchCounts(start, now)
        val stats = context.getSystemService(UsageStatsManager::class.java).queryAndAggregateUsageStats(start, now)
        val earliestValidStamp = stats.values
            .asSequence()
            .map { it.firstTimeStamp }
            .filter { it > MIN_VALID_TIMESTAMP_MILLIS }
            .minOrNull()
        val fallbackStart = if (start > MIN_VALID_TIMESTAMP_MILLIS) start else now
        val coveredFrom = (earliestValidStamp ?: fallbackStart).coerceAtLeast(start)
        val weeks = ((now - coveredFrom) / WEEK_MILLIS).coerceAtLeast(1f / 7f)
        val times = stats.mapValues { it.value.totalTimeInForeground }
        return Usage(times, weeks, launches, now).also {
            usageByRange[range] = it
            saveUsage(range, it)
        }
    }

    private fun saveUsage(range: UsageRange, usage: Usage) {
        val json = JSONObject()
            .put("fetchedAt", usage.fetchedAt)
            .put("weeks", usage.weeks.toDouble())
            .put("times", JSONObject(usage.times as Map<*, *>))
            .put("launches", JSONObject(usage.launches as Map<*, *>))
        savedUsage.edit { putString(range.name, json.toString()) }
    }

    private fun savedUsage(range: UsageRange): Usage? = runCatching {
        val json = JSONObject(savedUsage.getString(range.name, null) ?: return null)
        val times = json.getJSONObject("times")
        val launches = json.getJSONObject("launches")
        Usage(
            times.keys().asSequence().associateWith { times.getLong(it) },
            json.getDouble("weeks").toFloat(),
            launches.keys().asSequence().associateWith { launches.getInt(it) },
            json.getLong("fetchedAt"),
        )
    }.getOrNull()

    private inner class DrawnApp(
        val label: String,
        private val drawable: Drawable,
        val monochrome: Drawable?,
        info: ApplicationInfo,
        packageName: String,
        val firstInstallTime: Long,
    ) {
        private val icons = HashMap<Int, Bitmap>()
        val listIcon: Bitmap = drawable.toBitmap(LIST_ICON_PIXELS, LIST_ICON_PIXELS)
        private val fullIcon = drawable.toBitmap(ICON_PIXELS, ICON_PIXELS)
        val blend = blendFor(info, fullIcon, packageName, label)

        fun icon(pixels: Int): Bitmap = icons.getOrPut(pixels) {
            monochrome?.let { renderMonochrome(it, pixels) }
                ?: if (pixels == ICON_PIXELS) fullIcon else drawable.toBitmap(pixels, pixels)
        }
    }

    private val drawnApps = HashMap<String, DrawnApp>()

    private fun drawMissing(activities: List<ResolveInfo>) {
        val missing = activities.filter { componentKey(it) !in drawnApps }
        if (missing.isEmpty()) return
        val drawn = arrayOfNulls<DrawnApp>(missing.size)
        val workers = Runtime.getRuntime().availableProcessors().coerceIn(1, missing.size)
        (0 until workers).map { worker ->
            thread(name = "icons-$worker") {
                for (index in worker until missing.size step workers) {
                    val info = missing[index]
                    drawn[index] = runCatching { draw(info).also { it.icon(ICON_PIXELS) } }.getOrNull()
                }
            }
        }.forEach { it.join() }
        missing.forEachIndexed { index, info ->
            val item = drawn[index] ?: runCatching { drawFallback(info).also { it.icon(ICON_PIXELS) } }.getOrNull()
            if (item != null) drawnApps[componentKey(info)] = item
        }
    }

    private fun componentKey(info: ResolveInfo) =
        ComponentName(info.activityInfo.packageName, info.activityInfo.name).flattenToString()

    private fun draw(info: ResolveInfo): DrawnApp {
        val packageName = info.activityInfo.packageName
        val installTime = firstInstallTime(packageName)
        val label = runCatching { info.loadLabel(packageManager).toString() }
            .getOrNull()
            ?.takeIf { it.isNotBlank() }
            ?: packageName
        val drawable = runCatching { info.loadIcon(packageManager) }
            .getOrElse { packageManager.defaultActivityIcon }
        return runCatching {
            DrawnApp(
                label = label,
                drawable = drawable,
                monochrome = (drawable as? AdaptiveIconDrawable)?.monochrome,
                info = info.activityInfo.applicationInfo,
                packageName = packageName,
                firstInstallTime = installTime,
            )
        }.getOrElse {
            drawFallback(info, label, installTime)
        }
    }

    private fun drawFallback(
        info: ResolveInfo,
        label: String = info.activityInfo.packageName,
        installTime: Long = firstInstallTime(info.activityInfo.packageName),
    ): DrawnApp = DrawnApp(
        label = label,
        drawable = packageManager.defaultActivityIcon,
        monochrome = null,
        info = info.activityInfo.applicationInfo,
        packageName = info.activityInfo.packageName,
        firstInstallTime = installTime,
    )

    private fun homeScreens(): Set<String> =
        packageManager.queryIntentActivities(
            Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME),
            PackageManager.ResolveInfoFlags.of(0),
        ).map { it.activityInfo.packageName }.toSet() + context.packageName

    fun setHidden(packageName: String, hidden: Boolean) {
        val current = hiddenApps.getStringSet(HIDDEN_KEY, emptySet()).orEmpty()
        hiddenApps.edit { putStringSet(HIDDEN_KEY, if (hidden) current + packageName else current - packageName) }
    }

    private fun launchCounts(start: Long, now: Long): Map<String, Int> {
        val usageStats = context.getSystemService(UsageStatsManager::class.java)
        val events = usageStats.queryEvents(start, now)
        val event = UsageEvents.Event()
        val counts = HashMap<String, Int>()
        var foreground: String? = null
        while (events.hasNextEvent()) {
            events.getNextEvent(event)
            if (event.eventType != UsageEvents.Event.ACTIVITY_RESUMED) continue
            if (event.packageName != foreground) counts.merge(event.packageName, 1, Int::plus)
            foreground = event.packageName
        }
        return counts
    }

    private fun renderMonochrome(monochrome: Drawable, pixels: Int): Bitmap {
        val bitmap = Bitmap.createBitmap(pixels, pixels, Bitmap.Config.ARGB_8888)
        val bleed = (pixels * ADAPTIVE_BLEED).toInt()
        monochrome.setBounds(-bleed, -bleed, pixels + bleed, pixels + bleed)
        monochrome.draw(Canvas(bitmap))
        return bitmap
    }

    private fun blendFor(applicationInfo: ApplicationInfo, icon: Bitmap, packageName: String, label: String): Blend {
        val meaning = blendForMeaning(packageName, label)
            ?: when (applicationInfo.category) {
                ApplicationInfo.CATEGORY_GAME -> Blend(0.85f, 0.05f, 0.10f)
                ApplicationInfo.CATEGORY_AUDIO -> Blend(0.75f, 0.20f, 0.05f)
                ApplicationInfo.CATEGORY_VIDEO -> Blend(0.70f, 0.05f, 0.25f)
                ApplicationInfo.CATEGORY_IMAGE -> Blend(0.05f, 0.50f, 0.45f)
                ApplicationInfo.CATEGORY_SOCIAL -> Blend(0.15f, 0.05f, 0.80f)
                ApplicationInfo.CATEGORY_NEWS -> Blend(0.05f, 0.30f, 0.65f)
                ApplicationInfo.CATEGORY_MAPS -> Blend(0.20f, 0.75f, 0.05f)
                ApplicationInfo.CATEGORY_PRODUCTIVITY -> Blend(0.10f, 0.85f, 0.05f)
                ApplicationInfo.CATEGORY_ACCESSIBILITY -> Blend(0.40f, 0.60f, 0.00f)
                else -> null
            }
        return jitter(meaning ?: blendFromIcon(icon), packageName)
    }

    private fun blendFromIcon(icon: Bitmap): Blend {
        val small = Bitmap.createScaledBitmap(icon, 16, 16, true)
        var weightedHueX = 0.0
        var weightedHueY = 0.0
        val hsv = FloatArray(3)
        for (x in 0 until 16) for (y in 0 until 16) {
            val pixel = small.getPixel(x, y)
            if ((pixel ushr 24) < 128) continue
            android.graphics.Color.colorToHSV(pixel, hsv)
            val vividness = hsv[1] * hsv[2]
            if (vividness < 0.2f) continue
            val radians = Math.toRadians(hsv[0].toDouble())
            weightedHueX += kotlin.math.cos(radians) * vividness
            weightedHueY += kotlin.math.sin(radians) * vividness
        }
        if (weightedHueX == 0.0 && weightedHueY == 0.0) return Blend(0.34f, 0.33f, 0.33f)
        val hue = ((Math.toDegrees(kotlin.math.atan2(weightedHueY, weightedHueX)) + 360) % 360).toFloat()
        return blendForHue(hue)
    }

    private companion object {
        const val ICON_PIXELS = 192
        const val LARGE_ICON_PIXELS = 288
        const val LARGE_ICON_WEIGHT = 0.5f
        const val ADAPTIVE_BLEED = 0.25f
        const val LIST_ICON_PIXELS = 96
        const val WEEK_MILLIS = 7f * 24 * 60 * 60 * 1000
        const val HIDDEN_KEY = "packages"
    }
}
