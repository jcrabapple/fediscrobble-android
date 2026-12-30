package app.fediscrobble.android.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.fediscrobble.android.data.AppSettings
import app.fediscrobble.android.scrobble.RecognitionCatalog
import app.fediscrobble.android.ui.theme.FediColors
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MusicRecognitionSettingsScreen(
    settings: AppSettings,
    onBack: () -> Unit,
    onToggleRecognitionScrobbling: (Boolean) -> Unit,
    onToggleRecognitionPackage: (String, Boolean) -> Unit,
    onRecognitionCooldownChanged: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    var recognitionCooldownVal by remember(settings.recognitionCooldownMinutes) {
        mutableFloatStateOf(settings.recognitionCooldownMinutes.toFloat())
    }

    Scaffold(
        containerColor = Color.Transparent,
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = {
            TopAppBar(
                title = { Text("Music recognition", style = MaterialTheme.typography.titleLarge) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "Back",
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = FediColors.Bg.copy(alpha = 0.92f),
                    titleContentColor = FediColors.Ink,
                    navigationIconContentColor = FediColors.Ink,
                ),
            )
        },
        modifier = modifier,
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 14.dp),
            contentAlignment = Alignment.TopCenter,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 720.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Surface(
                    shape = FediColors.PanelShape,
                    color = FediColors.Surface,
                    border = FediColors.PanelBorder,
                ) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        SettingsSwitchRow(
                            title = "Scrobble recognized songs",
                            subtitle = "Log songs identified by Shazam, Audile, Ambient Music Mod, or Now Playing notifications",
                            checked = settings.recognitionScrobblingEnabled,
                            onCheckedChange = {
                                onToggleRecognitionScrobbling(!settings.recognitionScrobblingEnabled)
                            },
                        )
                        if (settings.recognitionScrobblingEnabled) {
                            HorizontalDivider(color = FediColors.Line)
                            for (spec in RecognitionCatalog.SUPPORTED_APPS) {
                                SettingsSwitchRow(
                                    title = spec.displayName,
                                    subtitle = spec.note ?: spec.packageName,
                                    checked = spec.packageName in settings.recognitionEnabledPackages,
                                    onCheckedChange = {
                                        onToggleRecognitionPackage(
                                            spec.packageName,
                                            spec.packageName !in settings.recognitionEnabledPackages,
                                        )
                                    },
                                )
                            }
                            HorizontalDivider(color = FediColors.Line)
                            Column(modifier = Modifier.fillMaxWidth()) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Text(
                                        text = "Duplicate cooldown",
                                        style = MaterialTheme.typography.bodyLarge,
                                        fontWeight = FontWeight.Medium,
                                    )
                                    Text(
                                        text = "${recognitionCooldownVal.roundToInt()} min",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = FediColors.Accent,
                                    )
                                }
                                Slider(
                                    value = recognitionCooldownVal,
                                    onValueChange = { recognitionCooldownVal = it },
                                    onValueChangeFinished = {
                                        onRecognitionCooldownChanged(recognitionCooldownVal.roundToInt())
                                    },
                                    valueRange = 5f..120f,
                                    steps = 22,
                                    colors = SliderDefaults.colors(
                                        thumbColor = FediColors.Accent,
                                        activeTrackColor = FediColors.Accent,
                                        inactiveTrackColor = FediColors.SurfaceRaised,
                                    ),
                                    modifier = Modifier.semantics {
                                        contentDescription = "Duplicate cooldown"
                                        stateDescription = "${recognitionCooldownVal.roundToInt()} minutes"
                                    },
                                )
                            }
                        }
                    }
                }

                Spacer(Modifier.height(16.dp))
            }
        }
    }
}
