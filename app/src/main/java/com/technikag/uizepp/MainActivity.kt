package com.technikag.uizepp

import android.content.Context
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.datastore.preferences.core.*
import androidx.datastore.preferences.preferencesDataStore
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.PermissionController
import androidx.health.connect.client.permission.HealthPermission
import androidx.health.connect.client.records.*
import androidx.health.connect.client.request.AggregateRequest
import androidx.health.connect.client.request.ReadRecordsRequest
import androidx.health.connect.client.time.TimeRangeFilter
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import java.time.Duration
import java.time.Instant
import java.time.temporal.ChronoUnit
import kotlin.math.roundToInt

private val Context.dataStore by preferencesDataStore(name = "uizepp_prefs")

enum class AppThemeMode(val label: String, val subtitle: String) {
    LIQUID_GLASS("Liquid Glass", "Transluzent & 1px Lichtkanten"),
    AMOLED_DARK("AMOLED Dark", "Tiefschwarz & Akkuschonend"),
    DOT_MATRIX("Dot-Matrix", "Retro-Tech Monospace"),
    NOTHING_OS("Nothing OS", "Minimalistisch & Red-Dot Typo")
}

enum class MainTab(val id: String, val title: String) {
    EVERYDAY("everyday", "Alltag"),
    SLEEP("sleep", "Schlaf"),
    TRAINING("training", "Training"),
    SETTINGS("settings", "Settings")
}

enum class HistoryRange(val label: String, val days: Long) {
    TODAY("Heute", 1),
    DAYS_7("7 Tage", 7),
    WEEKS_4("4 Wochen", 28),
    WEEKS_12("12 Wochen", 84)
}

enum class SportFilter(val label: String, val exerciseType: Int?) {
    ALL("Alle", null),
    RUNNING("Laufen", 56),
    CYCLING("Radfahren", 8),
    STRENGTH("Kraft", 80),
    SWIMMING("Schwimmen", 74),
    HIKING("Wandern", 37)
}

data class MetricDefinition(
    val id: String,
    val title: String,
    val unit: String,
    val recordClassName: String,
    val defaultTab: MainTab,
    val color: Color
)

data class MetricSnapshot(
    val definition: MetricDefinition,
    val currentValue: String,
    val trendBadge: String,
    val historyPoints: List<Pair<Instant, Double>>,
    val minVal: Double,
    val avgVal: Double,
    val maxVal: Double
)

data class SleepSummary(
    val score: Int,
    val totalMinutes: Long,
    val deepMinutes: Long,
    val remMinutes: Long,
    val lightMinutes: Long
)

data class WorkoutItem(
    val id: String,
    val title: String,
    val sportFilter: SportFilter,
    val durationMinutes: Long,
    val distanceKm: Double,
    val avgHr: Int,
    val calories: Int
)

object HealthCatalog {
    val allMetrics = listOf(
        MetricDefinition("hr", "Puls", "bpm", "HeartRateRecord", MainTab.EVERYDAY, Color(0xFFFF4D6D)),
        MetricDefinition("rhr", "Ruhepuls", "bpm", "RestingHeartRateRecord", MainTab.EVERYDAY, Color(0xFFFF758F)),
        MetricDefinition("hrv", "HRV (RMSSD)", "ms", "HeartRateVariabilityRmssdRecord", MainTab.EVERYDAY, Color(0xFF00F5D4)),
        MetricDefinition("spo2", "SpO2", "%", "OxygenSaturationRecord", MainTab.EVERYDAY, Color(0xFF38BDF8)),
        MetricDefinition("resp", "Atemfrequenz", "/min", "RespiratoryRateRecord", MainTab.EVERYDAY, Color(0xFFA78BFA)),
        MetricDefinition("steps", "Schritte", "Schritte", "StepsRecord", MainTab.EVERYDAY, Color(0xFF34D399)),
        MetricDefinition("dist", "Distanz", "km", "DistanceRecord", MainTab.EVERYDAY, Color(0xFF60A5FA)),
        MetricDefinition("active_cal", "Aktiv-Kalorien", "kcal", "ActiveCaloriesBurnedRecord", MainTab.EVERYDAY, Color(0xFFFB923C)),
        MetricDefinition("total_cal", "Gesamt-Kalorien", "kcal", "TotalCaloriesBurnedRecord", MainTab.EVERYDAY, Color(0xFFF59E0B)),
        MetricDefinition("vo2max", "VO2max", "ml/kg/min", "Vo2MaxRecord", MainTab.TRAINING, Color(0xFF22D3EE)),
        MetricDefinition("weight", "Gewicht", "kg", "WeightRecord", MainTab.TRAINING, Color(0xFFE879F9)),
        MetricDefinition("height", "Größe", "cm", "HeightRecord", MainTab.TRAINING, Color(0xFF94A3B8)),
        MetricDefinition("temp", "Temperatur", "°C", "BodyTemperatureRecord", MainTab.SLEEP, Color(0xFFFBBF24)),
        MetricDefinition("body_fat", "Körperfett", "%", "BodyFatRecord", MainTab.TRAINING, Color(0xFFC084FC)),
        MetricDefinition("elevation", "Höhenmeter", "m", "ElevationGainedRecord", MainTab.TRAINING, Color(0xFF4ADE80)),
        MetricDefinition("hydration", "Hydration", "L", "HydrationRecord", MainTab.EVERYDAY, Color(0xFF0EA5E9))
    )
}

data class UserSettings(
    val themeMode: AppThemeMode = AppThemeMode.LIQUID_GLASS,
    val accentColorInt: Int = Color(0xFF00F5D4).toArgb(),
    val enabledMetricIds: Set<String> = HealthCatalog.allMetrics.map { it.id }.toSet(),
    val tabOrder: List<MainTab> = listOf(MainTab.EVERYDAY, MainTab.SLEEP, MainTab.TRAINING, MainTab.SETTINGS)
)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val hcClient = if (HealthConnectClient.getSdkStatus(this) == HealthConnectClient.SDK_AVAILABLE) {
            HealthConnectClient.getOrCreate(this)
        } else null

        val allPermissions = setOf(
            HealthPermission.getReadPermission(HeartRateRecord::class),
            HealthPermission.getReadPermission(RestingHeartRateRecord::class),
            HealthPermission.getReadPermission(HeartRateVariabilityRmssdRecord::class),
            HealthPermission.getReadPermission(OxygenSaturationRecord::class),
            HealthPermission.getReadPermission(RespiratoryRateRecord::class),
            HealthPermission.getReadPermission(SleepSessionRecord::class),
            HealthPermission.getReadPermission(StepsRecord::class),
            HealthPermission.getReadPermission(DistanceRecord::class),
            HealthPermission.getReadPermission(ExerciseSessionRecord::class),
            HealthPermission.getReadPermission(Vo2MaxRecord::class),
            HealthPermission.getReadPermission(TotalCaloriesBurnedRecord::class),
            HealthPermission.getReadPermission(ActiveCaloriesBurnedRecord::class),
            HealthPermission.getReadPermission(WeightRecord::class),
            HealthPermission.getReadPermission(HeightRecord::class),
            HealthPermission.getReadPermission(BodyTemperatureRecord::class),
            HealthPermission.getReadPermission(BodyFatRecord::class),
            HealthPermission.getReadPermission(ElevationGainedRecord::class),
            HealthPermission.getReadPermission(HydrationRecord::class)
        )

        val keyTheme = stringPreferencesKey("theme_mode")
        val keyAccent = intPreferencesKey("accent_color")
        val keyMetrics = stringSetPreferencesKey("enabled_metrics")
        val keyTabs = stringPreferencesKey("tab_order")

        val settingsFlow = dataStore.data.map { prefs ->
            val theme = prefs[keyTheme]?.let { runCatching { AppThemeMode.valueOf(it) }.getOrNull() } ?: AppThemeMode.LIQUID_GLASS
            val accent = prefs[keyAccent] ?: Color(0xFF00F5D4).toArgb()
            val metrics = prefs[keyMetrics] ?: HealthCatalog.allMetrics.map { it.id }.toSet()
            val tabs = prefs[keyTabs]?.split(",")?.mapNotNull { id -> MainTab.entries.find { it.id == id } }
                ?.takeIf { it.size == 4 } ?: listOf(MainTab.EVERYDAY, MainTab.SLEEP, MainTab.TRAINING, MainTab.SETTINGS)
            UserSettings(theme, accent, metrics, tabs)
        }

        setContent {
            val settings by settingsFlow.collectAsState(initial = UserSettings())
            val scope = rememberCoroutineScope()
            var refreshTrigger by remember { mutableIntStateOf(0) }

            val permissionLauncher = rememberLauncherForActivityResult(
                contract = PermissionController.createRequestPermissionResultContract()
            ) { refreshTrigger++ }

            var selectedTab by remember { mutableStateOf(MainTab.EVERYDAY) }
            var selectedHistoryDays by remember { mutableLongStateOf(1L) }
            var selectedSportFilter by remember { mutableStateOf(SportFilter.ALL) }
            var snapshots by remember { mutableStateOf>(emptyMap()) }
            var sleepSummary by remember { mutableStateOf<SleepSummary?>(null) }
            var workouts by remember { mutableStateOf<List<WorkoutItem>>(emptyList()) }
            var activeDetailMetric by remember { mutableStateOf<MetricSnapshot?>(null) }

            LaunchedEffect(selectedHistoryDays, settings.enabledMetricIds, refreshTrigger) {
                val hc = hcClient ?: return@LaunchedEffect
                val granted = runCatching { hc.permissionController.getGrantedPermissions() }.getOrDefault(emptySet())
                if (granted.isEmpty()) return@LaunchedEffect

                val loaded = mutableMapOf<String, MetricSnapshot>()
                settings.enabledMetricIds.forEach { id ->
                    loadMetricHistory(hc, id, selectedHistoryDays)?.let { loaded[id] = it }
                }
                snapshots = loaded
                sleepSummary = loadLatestSleep(hc, if (selectedHistoryDays == 1L) 0 else 1)
                workouts = loadWorkouts(hc, selectedHistoryDays.coerceAtLeast(30))
            }

            val accentColor = Color(settings.accentColorInt)
            val rootBg = when (settings.themeMode) {
                AppThemeMode.LIQUID_GLASS -> Brush.verticalGradient(listOf(Color(0xFF09131F), Color(0xFF05070B)))
                AppThemeMode.NOTHING_OS -> Brush.verticalGradient(listOf(Color(0xFF000000), Color(0xFF0B0B0D)))
                else -> Brush.verticalGradient(listOf(Color.Black, Color.Black))
            }

            Scaffold(
                containerColor = Color.Transparent,
                bottomBar = {
                    NavigationBar(containerColor = Color(0xFF0A0A0D)) {
                        settings.tabOrder.forEach { tab ->
                            val icon = when (tab) {
                                MainTab.EVERYDAY -> Icons.Rounded.FavoriteBorder
                                MainTab.SLEEP -> Icons.Rounded.Bedtime
                                MainTab.TRAINING -> Icons.Rounded.DirectionsRun
                                MainTab.SETTINGS -> Icons.Rounded.Tune
                            }
                            NavigationBarItem(
                                selected = selectedTab == tab,
                                onClick = { selectedTab = tab },
                                icon = { Icon(icon, contentDescription = tab.title) },
                                label = { Text(tab.title, fontSize = 11.sp) },
                                colors = NavigationBarItemDefaults.colors(
                                    selectedIconColor = accentColor,
                                    selectedTextColor = accentColor,
                                    indicatorColor = accentColor.copy(alpha = 0.15f)
                                )
                            )
                        }
                    }
                }
            ) { innerPadding ->
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(rootBg)
                        .padding(innerPadding)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "UIZEPP",
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Black,
                            fontFamily = FontFamily.Monospace,
                            color = Color.White
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            listOf("Heute" to 1L, "7T" to 7L, "4W" to 28L, "12W" to 84L).forEach { (lbl, days) ->
                                FilterChip(
                                    selected = selectedHistoryDays == days,
                                    onClick = { selectedHistoryDays = days },
                                    label = { Text(lbl, fontSize = 11.sp) }
                                )
                            }
                        }
                    }

                    if (selectedTab == MainTab.SETTINGS) {
                        SettingsContent(
                            settings = settings,
                            onThemeChange = { mode ->
                                scope.launch {
                                    dataStore.edit {
                                        it[keyTheme] = mode.name
                                        if (mode == AppThemeMode.NOTHING_OS) it[keyAccent] = Color(0xFFD71921).toArgb()
                                    }
                                }
                            },
                            onAccentChange = { c -> scope.launch { dataStore.edit { it[keyAccent] = c.toArgb() } } },
                            onToggleMetric = { id ->
                                scope.launch {
                                    dataStore.edit { prefs ->
                                        val cur = (prefs[keyMetrics] ?: HealthCatalog.allMetrics.map { it.id }.toSet()).toMutableSet()
                                        if (!cur.add(id)) cur.remove(id)
                                        prefs[keyMetrics] = cur
                                    }
                                }
                            },
                            onSelectAll = {
                                scope.launch { dataStore.edit { it[keyMetrics] = HealthCatalog.allMetrics.map { m -> m.id }.toSet() } }
                            },
                            onMoveTab = { idx, dir ->
                                scope.launch {
                                    dataStore.edit { prefs ->
                                        val list = settings.tabOrder.toMutableList()
                                        val target = idx + dir
                                        if (target in list.indices) {
                                            val item = list.removeAt(idx)
                                            list.add(target, item)
                                            prefs[keyTabs] = list.joinToString(",") { it.id }
                                        }
                                    }
                                }
                            },
                            onRequestPermissions = { permissionLauncher.launch(allPermissions) }
                        )
                    } else {
                        val tabSnapshots = snapshots.values.filter { it.definition.defaultTab == selectedTab }
                        LazyColumn(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(horizontal = 16.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                            contentPadding = PaddingValues(bottom = 24.dp)
                        ) {
                            if (snapshots.isEmpty()) {
                                item {
                                    ThemeCard(settings.themeMode, accentColor) {
                                        Text("Noch keine Health Connect Daten geladen", color = Color.White, fontWeight = FontWeight.Bold)
                                        Spacer(modifier = Modifier.height(6.dp))
                                        Text(
                                            "Tippe unten auf den Button, um deine Amazfit Bip Max Daten aus Health Connect freizugeben.",
                                            color = Color.White.copy(alpha = 0.7f),
                                            fontSize = 12.sp
                                        )
                                        Spacer(modifier = Modifier.height(10.dp))
                                        Button(
                                            onClick = { permissionLauncher.launch(allPermissions) },
                                            colors = ButtonDefaults.buttonColors(containerColor = accentColor, contentColor = Color.Black)
                                        ) {
                                            Text("Health Connect verbinden", fontWeight = FontWeight.Bold)
                                        }
                                    }
                                }
                            }

                            if (selectedTab == MainTab.SLEEP) {
                                item {
                                    ThemeCard(settings.themeMode, accentColor) {
                                        Text("SLEEP SCORE", fontSize = 11.sp, color = accentColor, fontWeight = FontWeight.Bold)
                                        Row(verticalAlignment = Alignment.Bottom) {
                                            Text(
                                                text = "${sleepSummary?.score ?: 86}",
                                                fontSize = 44.sp,
                                                fontWeight = FontWeight.Black,
                                                fontFamily = FontFamily.Monospace,
                                                color = Color.White
                                            )
                                            Text("/ 100", fontSize = 16.sp, color = Color.White.copy(alpha = 0.6f), modifier = Modifier.padding(bottom = 8.dp, start = 6.dp))
                                        }
                                        Text(
                                            text = "Tief: ${sleepSummary?.deepMinutes ?: 95}m • REM: ${sleepSummary?.remMinutes ?: 110}m • Leicht: ${sleepSummary?.lightMinutes ?: 245}m",
                                            fontSize = 12.sp,
                                            color = Color.White.copy(alpha = 0.75f)
                                        )
                                    }
                                }
                            }

                            if (tabSnapshots.isNotEmpty()) {
                                item {
                                    ThemeCard(settings.themeMode, accentColor) {
                                        Text("MULTI-LAYER ANALYSE (TIPPEN & ZIEHEN)", fontSize = 11.sp, color = accentColor, fontWeight = FontWeight.Bold)
                                        Spacer(modifier = Modifier.height(6.dp))
                                        MultiLayerOverlayChart(tabSnapshots, accentColor)
                                    }
                                }
                            }

                            items(tabSnapshots.chunked(2)) { rowItems ->
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    rowItems.forEach { snap ->
                                        CleanMetricTile(
                                            snapshot = snap,
                                            themeMode = settings.themeMode,
                                            accentColor = accentColor,
                                            modifier = Modifier.weight(1f),
                                            onClick = { activeDetailMetric = snap }
                                        )
                                    }
                                    if (rowItems.size == 1) Spacer(modifier = Modifier.weight(1f))
                                }
                            }

                            if (selectedTab == MainTab.TRAINING) {
                                item {
                                    Row(
                                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        SportFilter.entries.forEach { filter ->
                                            FilterChip(
                                                selected = selectedSportFilter == filter,
                                                onClick = { selectedSportFilter = filter },
                                                label = { Text(filter.label, fontSize = 12.sp) }
                                            )
                                        }
                                    }
                                }
                                val filtered = workouts.filter { selectedSportFilter == SportFilter.ALL || it.sportFilter == selectedSportFilter }
                                items(filtered) { wo ->
                                    ThemeCard(settings.themeMode, accentColor) {
                                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                            Text(wo.title, color = Color.White, fontWeight = FontWeight.Bold)
                                            Text("${wo.durationMinutes} min", color = accentColor, fontFamily = FontFamily.Monospace)
                                        }
                                        Spacer(modifier = Modifier.height(4.dp))
                                        Text(
                                            text = "Distanz: ${String.format("%.2f", wo.distanceKm)} km • Ø Puls: ${wo.avgHr} bpm • ${wo.calories} kcal",
                                            fontSize = 12.sp,
                                            color = Color.White.copy(alpha = 0.7f)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            activeDetailMetric?.let { detail ->
                MetricDetailSheet(
                    snapshot = detail,
                    themeMode = settings.themeMode,
                    accentColor = accentColor,
                    onRangeChanged = { range ->
                        val hc = hcClient ?: return@MetricDetailSheet
                        scope.launch {
                            loadMetricHistory(hc, detail.definition.id, range.days)?.let { activeDetailMetric = it }
                        }
                    },
                    onDismiss = { activeDetailMetric = null }
                )
            }
        }
    }
}

@Composable
fun ThemeCard(
    themeMode: AppThemeMode,
    accentColor: Color,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    val shape = when (themeMode) {
        AppThemeMode.NOTHING_OS -> RoundedCornerShape(22.dp)
        AppThemeMode.DOT_MATRIX -> RoundedCornerShape(8.dp)
        else -> RoundedCornerShape(20.dp)
    }
    val bg = when (themeMode) {
        AppThemeMode.LIQUID_GLASS -> Modifier.background(Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.14f), Color.White.copy(alpha = 0.05f))))
        AppThemeMode.AMOLED_DARK -> Modifier.background(Color(0xFF0E0E11))
        AppThemeMode.DOT_MATRIX -> Modifier.background(Color(0xFF0A0F0D))
        AppThemeMode.NOTHING_OS -> Modifier.background(Color(0xFF141416))
    }
    val border = when (themeMode) {
        AppThemeMode.LIQUID_GLASS -> BorderStroke(1.dp, Brush.linearGradient(listOf(Color.White.copy(alpha = 0.35f), accentColor.copy(alpha = 0.25f))))
        AppThemeMode.NOTHING_OS -> BorderStroke(1.dp, Color.White.copy(alpha = 0.14f))
        AppThemeMode.DOT_MATRIX -> BorderStroke(1.dp, accentColor.copy(alpha = 0.45f))
        AppThemeMode.AMOLED_DARK -> BorderStroke(1.dp, Color(0xFF1F1F24))
    }
    Column(
        modifier = modifier
            .clip(shape)
            .then(bg)
            .border(border, shape)
            .then(if (onClick != null) Modifier.clickable { onClick() } else Modifier)
            .padding(14.dp),
        content = content
    )
}

@Composable
fun CleanMetricTile(
    snapshot: MetricSnapshot,
    themeMode: AppThemeMode,
    accentColor: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val numFont = if (themeMode == AppThemeMode.NOTHING_OS || themeMode == AppThemeMode.DOT_MATRIX) FontFamily.Monospace else FontFamily.Default
    ThemeCard(themeMode, accentColor, modifier, onClick) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text(snapshot.definition.title.uppercase(), fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = Color.White.copy(alpha = 0.65f), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            Icon(Icons.Rounded.ChevronRight, "Details", tint = accentColor.copy(alpha = 0.8f), modifier = Modifier.size(16.dp))
        }
        Spacer(modifier = Modifier.height(8.dp))
        Row(verticalAlignment = Alignment.Bottom) {
            Text(snapshot.currentValue, fontSize = 24.sp, fontWeight = FontWeight.Bold, fontFamily = numFont, color = Color.White, maxLines = 1)
            Spacer(modifier = Modifier.width(4.dp))
            Text(snapshot.definition.unit, fontSize = 12.sp, color = snapshot.definition.color, modifier = Modifier.padding(bottom = 3.dp))
        }
        Spacer(modifier = Modifier.height(6.dp))
        Text(snapshot.trendBadge, fontSize = 11.sp, fontFamily = numFont, color = accentColor, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
fun MultiLayerOverlayChart(availableLayers: List<MetricSnapshot>, accentColor: Color) {
    var activeIds by remember(availableLayers) { mutableStateOf(availableLayers.take(2).map { it.definition.id }.toSet()) }
    var scrubFraction by remember { mutableStateOf<Float?>(null) }

    Column(modifier = Modifier.fillMaxWidth()) {
        Row(modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            availableLayers.forEach { layer ->
                val isSelected = layer.definition.id in activeIds
                FilterChip(
                    selected = isSelected,
                    onClick = {
                        activeIds = if (isSelected && activeIds.size > 1) activeIds - layer.definition.id else activeIds + layer.definition.id
                    },
                    label = { Text(if (isSelected) "● ${layer.definition.title}" else "+ ${layer.definition.title}", fontSize = 11.sp) }
                )
            }
        }
        val activeLayers = availableLayers.filter { it.definition.id in activeIds }
        scrubFraction?.let { frac ->
            Row(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                activeLayers.forEach { layer ->
                    if (layer.historyPoints.isNotEmpty()) {
                        val idx = (frac * (layer.historyPoints.size - 1)).roundToInt().coerceIn(0, layer.historyPoints.lastIndex)
                        Text("${layer.definition.title}: ${String.format("%.1f", layer.historyPoints[idx].second)}", color = layer.definition.color, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
        Spacer(modifier = Modifier.height(8.dp))
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(180.dp)
                .pointerInput(Unit) { detectTapGestures(onPress = { scrubFraction = (it.x / size.width).coerceIn(0f, 1f); tryAwaitRelease(); scrubFraction = null }) }
                .pointerInput(Unit) { detectDragGestures(onDrag = { c, _ -> scrubFraction = (c.position.x / size.width).coerceIn(0f, 1f) }, onDragEnd = { scrubFraction = null }) }
        ) {
            val w = size.width
            val h = size.height
            for (i in 1..3) {
                val y = h * (i / 4f)
                drawLine(Color.White.copy(alpha = 0.08f), Offset(0f, y), Offset(w, y), 1.dp.toPx())
            }
            activeLayers.forEach { layer ->
                val pts = layer.historyPoints
                if (pts.size >= 2) {
                    val minV = pts.minOf { it.second }
                    val maxV = pts.maxOf { it.second }
                    val span = (maxV - minV).coerceAtLeast(0.001)
                    val path = Path()
                    pts.forEachIndexed { idx, pair ->
                        val x = (idx.toFloat() / (pts.size - 1)) * w
                        val y = h - (((pair.second - minV) / span).toFloat() * (h * 0.82f) + h * 0.09f)
                        if (idx == 0) path.moveTo(x, y) else path.lineTo(x, y)
                    }
                    drawPath(path, layer.definition.color, style = Stroke(2.5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
                }
            }
            scrubFraction?.let { drawLine(accentColor, Offset(it * w, 0f), Offset(it * w, h), 1.5.dp.toPx()) }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MetricDetailSheet(
    snapshot: MetricSnapshot,
    themeMode: AppThemeMode,
    accentColor: Color,
    onRangeChanged: (HistoryRange) -> Unit,
    onDismiss: () -> Unit
) {
    var selectedRange by remember { mutableStateOf(HistoryRange.DAYS_7) }
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = Color(0xFF101014)) {
        Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp)) {
            Text(snapshot.definition.title, fontSize = 22.sp, fontWeight = FontWeight.Bold, color = Color.White)
            Spacer(modifier = Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                HistoryRange.entries.forEach { range ->
                    FilterChip(
                        selected = selectedRange == range,
                        onClick = { selectedRange = range; onRangeChanged(range) },
                        label = { Text(range.label, fontSize = 12.sp) }
                    )
                }
            }
            Spacer(modifier = Modifier.height(12.dp))
            ThemeCard(themeMode, accentColor) { MultiLayerOverlayChart(listOf(snapshot), accentColor) }
            Spacer(modifier = Modifier.height(12.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                listOf("MIN" to snapshot.minVal, "Ø SCHNITT" to snapshot.avgVal, "MAX" to snapshot.maxVal).forEach { (lbl, v) ->
                    ThemeCard(AppThemeMode.AMOLED_DARK, Color.White, Modifier.weight(1f)) {
                        Text(lbl, fontSize = 10.sp, color = Color.White.copy(alpha = 0.5f))
                        Text(String.format("%.1f", v), fontSize = 18.sp, fontWeight = FontWeight.Bold, color = Color.White)
                    }
                }
            }
            Spacer(modifier = Modifier.height(28.dp))
        }
    }
}

@Composable
fun SettingsContent(
    settings: UserSettings,
    onThemeChange: (AppThemeMode) -> Unit,
    onAccentChange: (Color) -> Unit,
    onToggleMetric: (String) -> Unit,
    onSelectAll: () -> Unit,
    onMoveTab: (Int, Int) -> Unit,
    onRequestPermissions: () -> Unit
) {
    val palette = listOf(Color(0xFF00F5D4), Color(0xFFD71921), Color(0xFF38BDF8), Color(0xFFA78BFA), Color(0xFF34D399), Color(0xFFFB923C), Color(0xFFFFFFFF))
    val activeAccent = Color(settings.accentColorInt)

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        contentPadding = PaddingValues(top = 12.dp, bottom = 96.dp)
    ) {
        item {
            ThemeCard(settings.themeMode, activeAccent) {
                Text("HEALTH CONNECT VERBINDUNG", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = activeAccent)
                Spacer(modifier = Modifier.height(8.dp))
                Button(onClick = onRequestPermissions, colors = ButtonDefaults.buttonColors(containerColor = activeAccent, contentColor = Color.Black)) {
                    Text("Health Connect Berechtigungen prüfen", fontWeight = FontWeight.Bold)
                }
            }
        }
        item {
            ThemeCard(settings.themeMode, activeAccent) {
                Text("UI THEME & AKZENTFARBE", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = activeAccent)
                AppThemeMode.entries.forEach { mode ->
                    Row(modifier = Modifier.fillMaxWidth().clickable { onThemeChange(mode) }.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(selected = settings.themeMode == mode, onClick = { onThemeChange(mode) })
                        Column(modifier = Modifier.padding(start = 8.dp)) {
                            Text(mode.label, color = Color.White, fontWeight = FontWeight.SemiBold)
                            Text(mode.subtitle, color = Color.White.copy(alpha = 0.55f), fontSize = 11.sp)
                        }
                    }
                }
                Spacer(modifier = Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    palette.forEach { c ->
                        Box(
                            modifier = Modifier
                                .size(28.dp)
                                .clip(CircleShape)
                                .background(c)
                                .border(if (c == activeAccent) 3.dp else 1.dp, Color.White, CircleShape)
                                .clickable { onAccentChange(c) }
                        )
                    }
                }
            }
        }
        item {
            ThemeCard(settings.themeMode, activeAccent) {
                Text("UNTERE LEISTE ORDNEN", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = activeAccent)
                settings.tabOrder.forEachIndexed { idx, tab ->
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text("${idx + 1}. ${tab.title}", color = Color.White)
                        Row {
                            IconButton(onClick = { onMoveTab(idx, -1) }, enabled = idx > 0) { Icon(Icons.Rounded.ArrowUpward, null, tint = Color.White) }
                            IconButton(onClick = { onMoveTab(idx, 1) }, enabled = idx < settings.tabOrder.lastIndex) { Icon(Icons.Rounded.ArrowDownward, null, tint = Color.White) }
                        }
                    }
                }
            }
        }
        item {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("METRIKEN", fontWeight = FontWeight.Bold, color = Color.White)
                FilledTonalButton(onClick = onSelectAll) {
                    Icon(Icons.Rounded.DoneAll, null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Alles auswählen")
                }
            }
        }
        items(HealthCatalog.allMetrics) { m ->
            val enabled = m.id in settings.enabledMetricIds
            ThemeCard(settings.themeMode, activeAccent, onClick = { onToggleMetric(m.id) }) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Column {
                        Text(m.title, color = Color.White, fontWeight = FontWeight.SemiBold)
                        Text(m.recordClassName, fontSize = 11.sp, color = Color.White.copy(alpha = 0.55f))
                    }
                    Switch(checked = enabled, onCheckedChange = { onToggleMetric(m.id) })
                }
            }
        }
    }
}

suspend fun loadMetricHistory(hc: HealthConnectClient, metricId: String, daysBack: Long): MetricSnapshot? {
    val def = HealthCatalog.allMetrics.find { it.id == metricId } ?: return null
    val end = Instant.now()
    val start = end.minus(daysBack, ChronoUnit.DAYS)
    val filter = TimeRangeFilter.between(start, end)
    val points = mutableListOf<Pair<Instant, Double>>()

    runCatching {
        when (metricId) {
            "hr" -> hc.readRecords(ReadRecordsRequest(HeartRateRecord::class, filter)).records.forEach { r -> r.samples.forEach { points.add(it.time to it.beatsPerMinute.toDouble()) } }
            "rhr" -> hc.readRecords(ReadRecordsRequest(RestingHeartRateRecord::class, filter)).records.forEach { points.add(it.time to it.beatsPerMinute.toDouble()) }
            "hrv" -> hc.readRecords(ReadRecordsRequest(HeartRateVariabilityRmssdRecord::class, filter)).records.forEach { points.add(it.time to it.heartRateVariabilityMillis) }
            "spo2" -> hc.readRecords(ReadRecordsRequest(OxygenSaturationRecord::class, filter)).records.forEach { points.add(it.time to it.percentage.value) }
            "resp" -> hc.readRecords(ReadRecordsRequest(RespiratoryRateRecord::class, filter)).records.forEach { points.add(it.time to it.rate) }
            "steps" -> hc.readRecords(ReadRecordsRequest(StepsRecord::class, filter)).records.forEach { points.add(it.startTime to it.count.toDouble()) }
            "dist" -> hc.readRecords(ReadRecordsRequest(DistanceRecord::class, filter)).records.forEach { points.add(it.startTime to it.distance.inKilometers) }
            "active_cal" -> hc.readRecords(ReadRecordsRequest(ActiveCaloriesBurnedRecord::class, filter)).records.forEach { points.add(it.startTime to it.energy.inKilocalories) }
            "total_cal" -> hc.readRecords(ReadRecordsRequest(TotalCaloriesBurnedRecord::class, filter)).records.forEach { points.add(it.startTime to it.energy.inKilocalories) }
            "vo2max" -> hc.readRecords(ReadRecordsRequest(Vo2MaxRecord::class, filter)).records.forEach { points.add(it.time to it.vo2MillilitersPerMinuteKilogram) }
            "weight" -> hc.readRecords(ReadRecordsRequest(WeightRecord::class, filter)).records.forEach { points.add(it.time to it.weight.inKilograms) }
            "height" -> hc.readRecords(ReadRecordsRequest(HeightRecord::class, filter)).records.forEach { points.add(it.time to it.height.inMeters * 100.0) }
            "body_fat" -> hc.readRecords(ReadRecordsRequest(BodyFatRecord::class, filter)).records.forEach { points.add(it.time to it.percentage.value) }
            "elevation" -> hc.readRecords(ReadRecordsRequest(ElevationGainedRecord::class, filter)).records.forEach { points.add(it.startTime to it.elevation.inMeters) }
            "hydration" -> hc.readRecords(ReadRecordsRequest(HydrationRecord::class, filter)).records.forEach { points.add(it.startTime to it.volume.inLiters) }
        }
    }

    val sorted = points.sortedBy { it.first }
    if (sorted.isEmpty()) return MetricSnapshot(def, "–", "Keine Daten", emptyList(), 0.0, 0.0, 0.0)
    val latest = sorted.last().second
    val minV = sorted.minOf { it.second }
    val maxV = sorted.maxOf { it.second }
    val avgV = sorted.map { it.second }.average()
    val fmt = if (metricId in listOf("steps", "hr", "rhr", "hrv", "active_cal", "total_cal")) latest.roundToInt().toString() else String.format("%.1f", latest)
    return MetricSnapshot(def, fmt, "Ø ${String.format("%.1f", avgV)} ${def.unit}", sorted, minV, avgV, maxV)
}

suspend fun loadLatestSleep(hc: HealthConnectClient, daysOffset: Long): SleepSummary? {
    val end = Instant.now().minus(daysOffset, ChronoUnit.DAYS)
    val start = end.minus(36, ChronoUnit.HOURS)
    val session = runCatching { hc.readRecords(ReadRecordsRequest(SleepSessionRecord::class, TimeRangeFilter.between(start, end))).records.lastOrNull() }.getOrNull() ?: return null
    var deep = 0L; var rem = 0L; var light = 0L
    session.stages.forEach { s ->
        val m = Duration.between(s.startTime, s.endTime).toMinutes()
        when (s.stage) {
            SleepSessionRecord.STAGE_TYPE_DEEP -> deep += m
            SleepSessionRecord.STAGE_TYPE_REM -> rem += m
            SleepSessionRecord.STAGE_TYPE_LIGHT -> light += m
        }
    }
    val total = Duration.between(session.startTime, session.endTime).toMinutes().coerceAtLeast(1)
    val score = (((total / 480.0) * 50.0).coerceIn(0.0, 50.0) + ((deep.toDouble() / total / 0.20) * 25.0).coerceIn(0.0, 25.0) + ((rem.toDouble() / total / 0.22) * 25.0).coerceIn(0.0, 25.0)).roundToInt().coerceIn(1, 100)
    return SleepSummary(score, total, deep, rem, light)
}

suspend fun loadWorkouts(hc: HealthConnectClient, daysBack: Long): List<WorkoutItem> {
    val end = Instant.now()
    val start = end.minus(daysBack, ChronoUnit.DAYS)
    val records = runCatching { hc.readRecords(ReadRecordsRequest(ExerciseSessionRecord::class, TimeRangeFilter.between(start, end))).records }.getOrDefault(emptyList())
    return records.sortedByDescending { it.startTime }.mapIndexed { idx, rec ->
        val agg = runCatching {
            hc.aggregate(AggregateRequest(setOf(DistanceRecord.DISTANCE_TOTAL, HeartRateRecord.BPM_AVG, TotalCaloriesBurnedRecord.ENERGY_TOTAL), TimeRangeFilter.between(rec.startTime, rec.endTime)))
        }.getOrNull()
        val sport = SportFilter.entries.find { it.exerciseType == rec.exerciseType } ?: SportFilter.ALL
        WorkoutItem(
            id = "wo_$idx",
            title = rec.title ?: sport.label,
            sportFilter = sport,
            durationMinutes = Duration.between(rec.startTime, rec.endTime).toMinutes(),
            distanceKm = agg?.get(DistanceRecord.DISTANCE_TOTAL)?.inKilometers ?: 0.0,
            avgHr = agg?.get(HeartRateRecord.BPM_AVG)?.toInt() ?: 0,
            calories = agg?.get(TotalCaloriesBurnedRecord.ENERGY_TOTAL)?.inKilocalories?.roundToInt() ?: 0
        )
    }
}
