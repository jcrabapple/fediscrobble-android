package app.fediscrobble.android.ui.components

import android.os.Build
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.fediscrobble.android.scrobble.ListenerDiagnostics
import app.fediscrobble.android.scrobble.ListenerRecoveryHelper
import app.fediscrobble.android.ui.FeedbackEvent
import app.fediscrobble.android.ui.screens.openAppDetailsSettings
import app.fediscrobble.android.ui.screens.openBatteryOptimizationSettings
import app.fediscrobble.android.ui.theme.FediColors

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ListenerFixItSheet(
    listenerGranted: Boolean,
    diagnostics: ListenerDiagnostics,
    batteryUnrestricted: Boolean,
    onDismiss: () -> Unit,
    onRequestRebind: () -> Unit,
    onOpenUrl: (String) -> Unit,
    lastSystemStopReason: String? = null,
    feedback: FeedbackEvent? = null,
    onDismissFeedback: () -> Unit = {},
) {
    val context = LocalContext.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val resolvedExitReason = remember(context, lastSystemStopReason) {
        lastSystemStopReason ?: ListenerRecoveryHelper.readLastProcessExitReason(context)
    }
    val guideUrl = remember { ListenerRecoveryHelper.dontKillMyAppUrl(Build.MANUFACTURER) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = FediColors.Surface,
        contentColor = FediColors.Ink,
        scrimColor = FediColors.Bg.copy(alpha = 0.65f),
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
        dragHandle = {
            BottomSheetDefaults.DragHandle(color = FediColors.ControlBorder)
        },
    ) {
        ListenerFixItSheetContent(
            listenerGranted = listenerGranted,
            listenerBound = diagnostics.listenerBound,
            batteryUnrestricted = batteryUnrestricted,
            lastSystemStopReason = resolvedExitReason,
            onRequestRebind = onRequestRebind,
            onOpenBatterySettings = { openBatteryOptimizationSettings(context) },
            onOpenAppInfo = { openAppDetailsSettings(context) },
            onOpenManufacturerGuide = { onOpenUrl(guideUrl) },
            feedback = feedback,
            onDismissFeedback = onDismissFeedback,
        )
    }
}

@Composable
internal fun ListenerFixItSheetContent(
    listenerGranted: Boolean,
    listenerBound: Boolean,
    batteryUnrestricted: Boolean,
    lastSystemStopReason: String?,
    onRequestRebind: () -> Unit,
    onOpenBatterySettings: () -> Unit,
    onOpenAppInfo: () -> Unit,
    onOpenManufacturerGuide: () -> Unit,
    modifier: Modifier = Modifier,
    feedback: FeedbackEvent? = null,
    onDismissFeedback: () -> Unit = {},
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .navigationBarsPadding()
            .padding(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                text = "Fix playback listener",
                style = MaterialTheme.typography.titleLarge,
                color = FediColors.Ink,
            )
            Text(
                text = "Android stopped background scrobbling. Complete the checks below to keep plays syncing.",
                style = MaterialTheme.typography.bodyMedium,
                color = FediColors.Muted,
            )
        }

        if (feedback != null) {
            FeedbackBanner(
                message = feedback.message,
                isError = feedback.isError,
                onDismiss = onDismissFeedback,
                dismissLabel = feedback.dismissLabel,
                actionLabel = feedback.actionLabel,
                onAction = feedback.onAction,
                elevated = true,
                verticalPadding = 6.dp,
                modifier = Modifier.fillMaxWidth(),
            )
        }

        Surface(
            shape = RoundedCornerShape(12.dp),
            color = FediColors.SurfaceRaised,
            border = FediColors.PanelBorder,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                FixItStatusRow(
                    label = "Notification Access",
                    statusText = if (listenerGranted) "Granted" else "Missing",
                    healthy = listenerGranted,
                )
                HorizontalDivider(color = FediColors.Line)
                FixItStatusRow(
                    label = "Playback listener",
                    statusText = if (listenerBound) "Connected" else "Disconnected",
                    healthy = listenerBound,
                )
                HorizontalDivider(color = FediColors.Line)
                FixItStatusRow(
                    label = "Battery optimization",
                    statusText = if (batteryUnrestricted) "Unrestricted" else "Restricted",
                    healthy = batteryUnrestricted,
                )
                if (!lastSystemStopReason.isNullOrBlank()) {
                    HorizontalDivider(color = FediColors.Line)
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(FediColors.SurfaceInput.copy(alpha = 0.7f))
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                    ) {
                        Text(
                            text = "Last system stop: $lastSystemStopReason",
                            style = MaterialTheme.typography.bodySmall,
                            color = FediColors.Muted,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Button(
                onClick = onRequestRebind,
                colors = ButtonDefaults.buttonColors(
                    containerColor = FediColors.Accent,
                    contentColor = FediColors.AccentInk,
                ),
                shape = FediColors.ControlShape,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp),
            ) {
                Text(
                    text = "Reconnect listener",
                    style = MaterialTheme.typography.labelLarge,
                )
            }

            OutlinedButton(
                onClick = onOpenBatterySettings,
                shape = FediColors.ControlShape,
                border = BorderStroke(1.dp, FediColors.ControlBorder),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp),
            ) {
                Text(
                    text = "Battery settings (set to Unrestricted)",
                    style = MaterialTheme.typography.labelLarge,
                    color = FediColors.Ink,
                )
            }

            OutlinedButton(
                onClick = onOpenAppInfo,
                shape = FediColors.ControlShape,
                border = BorderStroke(1.dp, FediColors.ControlBorder),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp),
            ) {
                Text(
                    text = "Android 13+ Restricted Settings (Open App info)",
                    style = MaterialTheme.typography.labelLarge,
                    color = FediColors.Ink,
                )
            }

            OutlinedButton(
                onClick = onOpenManufacturerGuide,
                shape = FediColors.ControlShape,
                border = BorderStroke(1.dp, FediColors.ControlBorder),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp),
            ) {
                Text(
                    text = "Manufacturer battery guide (dontkillmyapp.com)",
                    style = MaterialTheme.typography.labelLarge,
                    color = FediColors.Ink,
                )
            }
        }
    }
}

@Composable
private fun FixItStatusRow(
    label: String,
    statusText: String,
    healthy: Boolean,
) {
    val statusColor = if (healthy) FediColors.Accent else FediColors.Warm
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = FediColors.Ink,
            modifier = Modifier.weight(1f),
        )
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Icon(
                imageVector = if (healthy) Icons.Rounded.CheckCircle else Icons.Rounded.WarningAmber,
                contentDescription = null,
                tint = statusColor,
                modifier = Modifier.size(18.dp),
            )
            Text(
                text = statusText,
                style = MaterialTheme.typography.labelLarge,
                color = statusColor,
            )
        }
    }
}
