package app.fediscrobble.android.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.fediscrobble.android.ui.FeedbackEvent
import app.fediscrobble.android.ui.theme.FediColors
import app.fediscrobble.android.ui.theme.LocalFediColors

internal const val FEEDBACK_AUTO_DISMISS_MS = 4_000L

@Composable
fun FeedbackBanner(
    message: String,
    isError: Boolean,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    dismissLabel: String = "OK",
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
    elevated: Boolean = false,
    verticalPadding: Dp = 8.dp,
    infoBackgroundAlpha: Float = 0.12f,
    infoBorderAlpha: Float = 0.4f,
) {
    val palette = LocalFediColors.current
    val containerColor = if (elevated) {
        if (isError) {
            palette.dangerContainer.copy(alpha = 0.98f)
        } else if (palette.isLight) {
            palette.surface.copy(alpha = 0.98f)
        } else {
            palette.surfaceRaised.copy(alpha = 0.96f)
        }
    } else {
        if (isError) {
            palette.danger.copy(alpha = 0.14f)
        } else {
            palette.accent.copy(alpha = infoBackgroundAlpha)
        }
    }
    val borderColor = if (elevated) {
        if (isError) palette.danger else palette.accent
    } else {
        if (isError) {
            palette.danger.copy(alpha = 0.5f)
        } else {
            palette.accent.copy(alpha = infoBorderAlpha)
        }
    }
    val contentColor = if (isError) {
        if (elevated) palette.onDangerContainer else palette.danger
    } else {
        palette.accent
    }

    Surface(
        modifier = modifier.semantics {
            liveRegion = if (isError) LiveRegionMode.Assertive else LiveRegionMode.Polite
        },
        shape = if (elevated) RoundedCornerShape(12.dp) else FediColors.ControlShape,
        color = containerColor,
        border = BorderStroke(1.dp, borderColor),
        shadowElevation = if (elevated) 8.dp else 0.dp,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 8.dp, top = verticalPadding, bottom = verticalPadding),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                text = message,
                style = if (elevated) MaterialTheme.typography.bodyMedium else MaterialTheme.typography.bodySmall,
                color = contentColor,
                modifier = Modifier.weight(1f),
            )
            if (!actionLabel.isNullOrBlank() && onAction != null) {
                TextButton(
                    onClick = {
                        onDismiss()
                        onAction()
                    },
                    colors = ButtonDefaults.textButtonColors(contentColor = contentColor),
                    modifier = Modifier.heightIn(min = 48.dp),
                ) {
                    Text(actionLabel)
                }
            }
            TextButton(
                onClick = onDismiss,
                colors = ButtonDefaults.textButtonColors(contentColor = contentColor),
                modifier = Modifier.heightIn(min = 48.dp),
            ) {
                Text(dismissLabel)
            }
        }
    }
}

@Composable
fun FloatingFeedbackOverlay(
    event: FeedbackEvent?,
    onDismiss: () -> Unit,
    bottomOffset: Dp = 16.dp,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val reduceMotion = remember(context) { isReducedMotionEnabled(context) }
    var renderedEvent by remember { mutableStateOf(event) }
    if (event != null) {
        renderedEvent = event
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .windowInsetsPadding(
                WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal)
            )
            .padding(start = 16.dp, end = 16.dp, bottom = bottomOffset),
        contentAlignment = Alignment.BottomCenter,
    ) {
        AnimatedVisibility(
            visible = event != null,
            enter = if (reduceMotion) EnterTransition.None else fadeIn() + slideInVertically { it / 2 },
            exit = if (reduceMotion) ExitTransition.None else fadeOut() + slideOutVertically { it / 2 },
        ) {
            val active = renderedEvent ?: return@AnimatedVisibility
            FeedbackBanner(
                message = active.message,
                isError = active.isError,
                onDismiss = onDismiss,
                dismissLabel = active.dismissLabel,
                actionLabel = active.actionLabel,
                onAction = active.onAction,
                elevated = true,
                verticalPadding = 6.dp,
                modifier = Modifier.widthIn(max = 560.dp),
            )
        }
    }
}
