package app.fediscrobble.android.ui.widget

import android.appwidget.AppWidgetManager
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.fediscrobble.android.FediScrobbleApplication
import app.fediscrobble.android.data.local.WidgetConfigEntity
import app.fediscrobble.android.ui.components.ProceduralVinylDisc
import app.fediscrobble.android.ui.theme.AmbientVinylBackdrop
import app.fediscrobble.android.ui.theme.FediColors
import app.fediscrobble.android.ui.theme.FediScrobbleTheme
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

class WidgetConfigActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setResult(RESULT_CANCELED)

        val appWidgetId = intent?.extras?.getInt(
            AppWidgetManager.EXTRA_APPWIDGET_ID,
            AppWidgetManager.INVALID_APPWIDGET_ID,
        ) ?: AppWidgetManager.INVALID_APPWIDGET_ID

        if (appWidgetId == AppWidgetManager.INVALID_APPWIDGET_ID) {
            finish()
            return
        }

        val container = (application as FediScrobbleApplication).container

        setContent {
            val settings by container.settingsRepository.settingsFlow.collectAsState(
                initial = app.fediscrobble.android.data.AppSettings()
            )
            FediScrobbleTheme(
                themeMode = settings.themeMode,
                dynamicColorEnabled = settings.dynamicColorEnabled,
            ) {
                AmbientVinylBackdrop(surfaceBlurEnabled = settings.surfaceBlurEnabled) {
                    WidgetConfigScreen(
                        appWidgetId = appWidgetId,
                        container = container,
                        onCancel = { finish() },
                        onSaved = {
                            val resultValue = Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId)
                            setResult(RESULT_OK, resultValue)
                            WidgetRefreshWorker.enqueueImmediate(this@WidgetConfigActivity)
                            WidgetRefreshWorker.ensurePeriodicScheduled(this@WidgetConfigActivity)
                            finish()
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun WidgetConfigScreen(
    appWidgetId: Int,
    container: app.fediscrobble.android.AppContainer,
    onCancel: () -> Unit,
    onSaved: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    var mode by remember { mutableStateOf(WidgetConfigEntity.MODE_NOW_PLAYING_RECENT) }
    var period by remember { mutableStateOf("7d") }
    var showAlbumArt by remember { mutableStateOf(true) }
    var showPlayCounts by remember { mutableStateOf(true) }
    var bgOpacity by remember { mutableFloatStateOf(92f) }
    var themeOverride by remember { mutableStateOf(WidgetConfigEntity.THEME_FOLLOW_APP) }

    LaunchedEffect(appWidgetId) {
        container.database.widgetConfigDao().getById(appWidgetId)?.let { existing ->
            mode = existing.mode
            period = existing.period
            showAlbumArt = existing.showAlbumArt
            showPlayCounts = existing.showPlayCounts
            bgOpacity = existing.bgOpacityPercent.toFloat()
            themeOverride = existing.themeOverride
        }
    }

    val previewConfig = WidgetConfigEntity(
        appWidgetId = appWidgetId,
        mode = mode,
        period = period,
        showAlbumArt = showAlbumArt,
        showPlayCounts = showPlayCounts,
        bgOpacityPercent = bgOpacity.roundToInt(),
        themeOverride = themeOverride,
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .safeDrawingPadding()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Text(
            text = "Customize FediScrobble widget",
            style = MaterialTheme.typography.titleLarge,
        )

        // Live preview (PC-4 safe opaque surface plate)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    FediColors.Bg.copy(alpha = (bgOpacity / 100f).coerceIn(0f, 1f)),
                    FediColors.PanelShape,
                )
                .padding(8.dp),
        ) {
            Surface(
                shape = FediColors.PanelShape,
                color = FediColors.Surface,
                border = FediColors.PanelBorder,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier.padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    if (showAlbumArt) {
                        ProceduralVinylDisc(modifier = Modifier.size(52.dp))
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = WidgetRenderer.formatModeLabel(previewConfig),
                            style = MaterialTheme.typography.labelMedium,
                            color = FediColors.Warm,
                        )
                        Text(
                            text = if (mode == WidgetConfigEntity.MODE_NOW_PLAYING_RECENT) "Roygbiv" else "Boards of Canada",
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = if (mode == WidgetConfigEntity.MODE_NOW_PLAYING_RECENT) {
                                "Boards of Canada"
                            } else if (showPlayCounts) {
                                "42 plays · ${WidgetRenderer.formatPeriodShort(period)}"
                            } else {
                                WidgetRenderer.formatPeriodShort(period)
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = FediColors.Muted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }

        Text("Widget mode", style = MaterialTheme.typography.titleMedium)
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            listOf(
                WidgetConfigEntity.MODE_NOW_PLAYING_RECENT to "Now Playing",
                WidgetConfigEntity.MODE_TOP_ARTISTS to "Top Artists",
                WidgetConfigEntity.MODE_TOP_ALBUMS to "Top Albums",
                WidgetConfigEntity.MODE_TOP_TRACKS to "Top Tracks",
            ).forEach { (key, label) ->
                FilterChip(
                    selected = mode == key,
                    onClick = { mode = key },
                    label = { Text(label) },
                    modifier = Modifier.heightIn(min = 48.dp),
                )
            }
        }

        if (mode != WidgetConfigEntity.MODE_NOW_PLAYING_RECENT) {
            Text("Chart period", style = MaterialTheme.typography.titleMedium)
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                listOf("7d" to "7 days", "30d" to "30 days", "90d" to "90 days", "180d" to "6 months", "1y" to "This year", "all" to "All time").forEach { (key, label) ->
                    FilterChip(
                        selected = period == key,
                        onClick = { period = key },
                        label = { Text(label) },
                        modifier = Modifier.heightIn(min = 48.dp),
                    )
                }
            }
        }

        Text("Theme override", style = MaterialTheme.typography.titleMedium)
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            listOf(
                WidgetConfigEntity.THEME_FOLLOW_APP to "Follow app",
                WidgetConfigEntity.THEME_NOCTURNAL to "Nocturnal",
                WidgetConfigEntity.THEME_DARK to "OLED",
                WidgetConfigEntity.THEME_LIGHT to "Light",
            ).forEach { (key, label) ->
                FilterChip(
                    selected = themeOverride == key,
                    onClick = { themeOverride = key },
                    label = { Text(label) },
                    modifier = Modifier.heightIn(min = 48.dp),
                )
            }
        }

        Surface(
            shape = FediColors.PanelShape,
            color = FediColors.Surface,
            border = FediColors.PanelBorder,
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 52.dp)
                        .toggleable(value = showAlbumArt, role = Role.Switch, onValueChange = { showAlbumArt = it }),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text("Show album artwork", style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
                    Switch(checked = showAlbumArt, onCheckedChange = null)
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 52.dp)
                        .toggleable(value = showPlayCounts, role = Role.Switch, onValueChange = { showPlayCounts = it }),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text("Show play counts", style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
                    Switch(checked = showPlayCounts, onCheckedChange = null)
                }
                Text("Backdrop opacity: ${bgOpacity.roundToInt()}%", style = MaterialTheme.typography.bodyMedium)
                Text(
                    text = "Text and buttons remain on an opaque surface plate for readability.",
                    style = MaterialTheme.typography.bodySmall,
                    color = FediColors.Muted,
                )
                Slider(
                    value = bgOpacity,
                    onValueChange = { bgOpacity = it },
                    valueRange = 0f..100f,
                    modifier = Modifier.semantics {
                        contentDescription = "Backdrop opacity"
                        stateDescription = "${bgOpacity.roundToInt()} percent"
                    },
                )
            }
        }

        Spacer(Modifier.height(4.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            OutlinedButton(
                onClick = onCancel,
                border = BorderStroke(1.dp, FediColors.ControlBorder),
                modifier = Modifier.weight(1f).heightIn(min = 48.dp),
            ) {
                Text("Cancel")
            }
            Button(
                onClick = {
                    scope.launch {
                        container.database.widgetConfigDao().upsert(previewConfig)
                        onSaved()
                    }
                },
                colors = ButtonDefaults.buttonColors(
                    containerColor = FediColors.Accent,
                    contentColor = FediColors.AccentInk,
                ),
                modifier = Modifier.weight(1f).heightIn(min = 48.dp),
            ) {
                Text("Save widget")
            }
        }
    }
}
