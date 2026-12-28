package app.fediscrobble.android.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.fediscrobble.android.ui.theme.FediColors

@Composable
fun FeedbackBanner(
    message: String,
    isError: Boolean,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    dismissLabel: String = "OK",
    verticalPadding: Dp = 8.dp,
    infoBackgroundAlpha: Float = 0.12f,
    infoBorderAlpha: Float = 0.4f,
) {
    Surface(
        modifier = modifier,
        shape = FediColors.ControlShape,
        color = if (isError) {
            FediColors.Danger.copy(alpha = 0.14f)
        } else {
            FediColors.Accent.copy(alpha = infoBackgroundAlpha)
        },
        border = BorderStroke(
            1.dp,
            if (isError) {
                FediColors.Danger.copy(alpha = 0.5f)
            } else {
                FediColors.Accent.copy(alpha = infoBorderAlpha)
            },
        ),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = verticalPadding),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = message,
                style = MaterialTheme.typography.bodySmall,
                color = if (isError) FediColors.Danger else FediColors.Accent,
                modifier = Modifier.weight(1f),
            )
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.heightIn(min = 48.dp),
            ) {
                Text(dismissLabel)
            }
        }
    }
}
