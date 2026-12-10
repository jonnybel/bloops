package dev.jonnybel.bloops

import android.content.Context
import androidx.core.content.edit

enum class Theme(val label: String) { LIGHT("Light"), DARK("Dark"), DEVICE("Device") }

enum class UsageRange(val label: String, val days: Long?) {
    WEEK("Week", 7),
    MONTH("Month", 30),
    YEAR("Year", 365),
    ALL("All time", null),
}

enum class Shine(val label: String, val level: Float) {
    CHROME("Chrome", 3f),
    HOLO("Holo", 2f),
    GLOSS("Gloss", 1f),
    OFF("Off", 0f),
}

const val DEFAULT_FILL = 0.65f
const val DEFAULT_GRAVITY = 0.58f
const val SMALLEST_DIAMETER_DP = 16f
const val DEFAULT_SMALLEST_DIAMETER_DP = 22f
const val LARGEST_DIAMETER_DP = 400f
val MINIMUM_MINUTE_STEPS = listOf(0, 1, 2, 5, 10, 15, 30, 60)

data class AppSettings(
    val range: UsageRange = UsageRange.MONTH,
    val shine: Shine = Shine.CHROME,
    val theme: Theme = Theme.DEVICE,
    val stars: Boolean = true,
    val smallestDiameter: Float = DEFAULT_SMALLEST_DIAMETER_DP,
    val largestDiameter: Float = LARGEST_DIAMETER_DP,
    val topSpace: Boolean = false,
    val bottomSpace: Boolean = true,
    val fill: Float = DEFAULT_FILL,
    val gravity: Float = DEFAULT_GRAVITY,
    val minimumMinutes: Int = 1,
    val dustyCorner: Boolean = false,
)

class AppSettingsStore(context: Context) {
    private val prefs = context.getSharedPreferences("settings", Context.MODE_PRIVATE)

    fun load(): AppSettings = AppSettings(
        range = prefs.getString(RANGE_KEY, null)?.let { saved -> UsageRange.entries.firstOrNull { it.name == saved } } ?: UsageRange.MONTH,
        shine = prefs.getString(SHINE_KEY, null)?.let { saved -> Shine.entries.firstOrNull { it.name == saved } } ?: Shine.CHROME,
        theme = prefs.getString(THEME_KEY, null)?.let { saved -> Theme.entries.firstOrNull { it.name == saved } } ?: Theme.DEVICE,
        stars = prefs.getBoolean(STARS_KEY, true),
        smallestDiameter = prefs.getFloat(SMALLEST_DIAMETER_KEY, DEFAULT_SMALLEST_DIAMETER_DP),
        largestDiameter = prefs.getFloat(LARGEST_DIAMETER_KEY, LARGEST_DIAMETER_DP),
        topSpace = prefs.getBoolean(TOP_SPACE_KEY, false),
        bottomSpace = prefs.getBoolean(BOTTOM_SPACE_KEY, true),
        fill = prefs.getFloat(FILL_KEY, DEFAULT_FILL),
        gravity = prefs.getFloat(GRAVITY_KEY, DEFAULT_GRAVITY),
        minimumMinutes = prefs.getInt(MINIMUM_MINUTES_KEY, 1),
        dustyCorner = prefs.getBoolean(DUSTY_CORNER_KEY, false),
    )

    fun save(settings: AppSettings) {
        prefs.edit {
            putString(RANGE_KEY, settings.range.name)
            putString(SHINE_KEY, settings.shine.name)
            putString(THEME_KEY, settings.theme.name)
            putBoolean(STARS_KEY, settings.stars)
            putFloat(SMALLEST_DIAMETER_KEY, settings.smallestDiameter)
            putFloat(LARGEST_DIAMETER_KEY, settings.largestDiameter)
            putBoolean(TOP_SPACE_KEY, settings.topSpace)
            putBoolean(BOTTOM_SPACE_KEY, settings.bottomSpace)
            putFloat(FILL_KEY, settings.fill)
            putFloat(GRAVITY_KEY, settings.gravity)
            putInt(MINIMUM_MINUTES_KEY, settings.minimumMinutes)
            putBoolean(DUSTY_CORNER_KEY, settings.dustyCorner)
        }
    }

    private companion object {
        const val RANGE_KEY = "bloops.range"
        const val SHINE_KEY = "bloops.shine"
        const val THEME_KEY = "bloops.theme"
        const val STARS_KEY = "bloops.stars"
        const val SMALLEST_DIAMETER_KEY = "bloops.smallestDiameter"
        const val LARGEST_DIAMETER_KEY = "bloops.largestDiameter"
        const val TOP_SPACE_KEY = "bloops.topSpace"
        const val BOTTOM_SPACE_KEY = "bloops.bottomSpace"
        const val FILL_KEY = "bloops.fill"
        const val GRAVITY_KEY = "bloops.gravity"
        const val MINIMUM_MINUTES_KEY = "bloops.minimumMinutes"
        const val DUSTY_CORNER_KEY = "bloops.dustyCorner"
    }
}
