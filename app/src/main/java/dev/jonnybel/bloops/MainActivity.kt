package dev.jonnybel.bloops

import android.content.ActivityNotFoundException
import android.content.Intent
import android.graphics.RectF
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.view.RoundedCorner
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.max
import kotlin.math.min

class MainActivity : ComponentActivity() {
    private val catalog by lazy { AppCatalog(this) }
    private val settingsStore by lazy { AppSettingsStore(this) }
    private var appSettings by mutableStateOf(AppSettings())
    private var hasUsageAccess by mutableStateOf(false)
    private var apps by mutableStateOf<List<LaunchableApp>>(emptyList())
    private val visibleApps by derivedStateOf {
        if (appSettings.dustyCorner) apps.filterNot { it.hidden }
        else apps.filterNot { it.hidden || it.rarelyUsed }
    }
    private var showingList by mutableStateOf(false)
    private var freshStart by mutableIntStateOf(0)
    private var loading by mutableStateOf(false)
    private var reloadJob: Job? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        CrashLog.install(this)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
        )
        window.isNavigationBarContrastEnforced = false
        appSettings = settingsStore.load()
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.RESUMED) {
                while (true) {
                    delay(USAGE_CHECK_MILLIS)
                    if (hasUsageAccess) reload(freshUsage = true)
                }
            }
        }
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() = Unit
        })
        setContent {
            MaterialTheme(colorScheme = darkColorScheme(background = Color.Black, surface = Color(0xFF111111))) {
                Box(Modifier.fillMaxSize().background(Color.Black)) {
                    if (hasUsageAccess) Home() else UsageAccessOnboarding(
                        onOpenUsageAccess = ::openUsageAccessSettings,
                        onOpenAppInfo = ::openAppInfoSettings,
                    )
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        hasUsageAccess = catalog.hasUsageAccess()
        if (hasUsageAccess) reload()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        showingList = false
    }

    private fun openUsageAccessSettings() {
        val packageUri = Uri.fromParts("package", packageName, null)
        val intents = listOf(
            Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS, packageUri),
            Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS),
            Intent(Settings.ACTION_SETTINGS),
        )
        for (intent in intents) {
            if (runCatching { startActivity(intent) }.isSuccess) return
        }
    }

    private fun openAppInfoSettings() {
        val packageUri = Uri.fromParts("package", packageName, null)
        val intents = listOf(
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, packageUri),
            Intent(Settings.ACTION_SETTINGS),
        )
        for (intent in intents) {
            if (runCatching { startActivity(intent) }.isSuccess) return
        }
    }

    private fun updateSettings(
        save: Boolean = true,
        reloadApps: Boolean = false,
        transform: (AppSettings) -> AppSettings,
    ) {
        val updated = transform(appSettings)
        appSettings = updated
        if (save) settingsStore.save(updated)
        if (reloadApps) reload()
    }

    private fun reload(freshUsage: Boolean = false, startFresh: Boolean = false) {
        val settings = appSettings
        reloadJob?.cancel()
        reloadJob = lifecycleScope.launch {
            val self = coroutineContext[Job]
            loading = true
            try {
                val loaded = withContext(Dispatchers.Default) {
                    catalog.load(settings, freshUsage = freshUsage || startFresh)
                }
                if (startFresh || loaded != apps) {
                    apps = loaded
                }
                if (startFresh) freshStart++
            } finally {
                if (reloadJob === self) loading = false
            }
            if (catalog.usageIsStale(settings.range)) {
                reload(freshUsage = true)
                return@launch
            }
            withContext(Dispatchers.Default) { catalog.prefetch() }
        }
    }

    private fun open(app: LaunchableApp) {
        try {
            startActivity(
                Intent(Intent.ACTION_MAIN)
                    .addCategory(Intent.CATEGORY_LAUNCHER)
                    .setComponent(app.component)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED),
            )
        } catch (_: ActivityNotFoundException) {
            reload(freshUsage = true)
        } catch (_: SecurityException) {
            reload(freshUsage = true)
        }
    }

    @Composable
    private fun Home() {
        val density = LocalDensity.current
        val settings = appSettings
        val dark = when (settings.theme) {
            Theme.DARK -> true
            Theme.LIGHT -> false
            Theme.DEVICE -> isSystemInDarkTheme()
        }
        LaunchedEffect(dark) {
            val transparent = android.graphics.Color.TRANSPARENT
            val bars = if (dark) SystemBarStyle.dark(transparent) else SystemBarStyle.light(transparent, transparent)
            enableEdgeToEdge(statusBarStyle = bars, navigationBarStyle = bars)
            window.isNavigationBarContrastEnforced = false
        }
        Field(
            apps = visibleApps,
            freshStart = freshStart,
            settings = settings,
            insetTop = if (settings.topSpace) WindowInsets.statusBars.getTop(density).toFloat() else 0f,
            insetBottom = if (settings.bottomSpace) WindowInsets.navigationBars.getBottom(density).toFloat() else 0f,
            corners = screenCorners(),
            cutouts = cameraCutouts(),
            dark = dark,
            onOpen = ::open,
            onLongPress = { showingList = true },
        )
        if (!loading && apps.isNotEmpty() && visibleApps.isEmpty()) {
            val message = if (apps.all { it.hidden }) {
                "Every app is hidden right now. Long-press to change that."
            } else {
                "No apps meet the minimum usage threshold yet. Long-press to lower it or turn on Dusty corner."
            }
            Box(Modifier.fillMaxSize().padding(40.dp), contentAlignment = Alignment.Center) {
                Text(
                    message,
                    style = MaterialTheme.typography.bodyLarge,
                    textAlign = TextAlign.Center,
                    color = if (dark) Color.White else Color.Black,
                )
            }
        }
        if (showingList) {
            AppList(
                apps = apps,
                settings = settings,
                loading = loading,
                onDismiss = { showingList = false },
                onRefresh = {
                    showingList = false
                    reload(startFresh = true)
                },
                onOpen = { app ->
                    showingList = false
                    open(app)
                },
                onSetHidden = { packageName, hidden ->
                    catalog.setHidden(packageName, hidden)
                    reload()
                },
                onSetColour = { packageName, blend ->
                    if (blend == null) catalog.clearCustomBlend(packageName)
                    else catalog.setCustomBlend(packageName, blend)
                    reload()
                },
                onUpdateSettings = ::updateSettings,
            )
        }
    }

    private fun cameraCutouts(): FloatArray {
        val cutout = window.decorView.rootWindowInsets?.displayCutout ?: return FloatArray(0)
        val margin = 4f * resources.displayMetrics.density
        val hole = RectF()
        cutout.cutoutPath?.takeIf { !it.isEmpty }?.let {
            it.computeBounds(hole, true)
            return floatArrayOf(hole.centerX(), hole.centerY(), max(hole.width(), hole.height()) / 2f + margin)
        }
        return cutout.boundingRects.flatMap {
            listOf(it.exactCenterX(), it.exactCenterY(), min(it.width(), it.height()) / 2f + margin)
        }.toFloatArray()
    }

    private fun screenCorners(): FloatArray {
        val insets = window.decorView.rootWindowInsets ?: return FloatArray(0)
        return listOf(
            RoundedCorner.POSITION_TOP_LEFT, RoundedCorner.POSITION_TOP_RIGHT,
            RoundedCorner.POSITION_BOTTOM_LEFT, RoundedCorner.POSITION_BOTTOM_RIGHT,
        ).mapNotNull { insets.getRoundedCorner(it) }
            .flatMap { listOf(it.center.x.toFloat(), it.center.y.toFloat(), it.radius.toFloat()) }
            .toFloatArray()
    }
}
