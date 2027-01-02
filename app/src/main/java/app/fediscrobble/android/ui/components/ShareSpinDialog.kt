package app.fediscrobble.android.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import app.fediscrobble.android.ui.screens.fediTextFieldColors
import app.fediscrobble.android.ui.theme.FediColors

const val MASTODON_MODE_BOOST = "boost"
const val MASTODON_MODE_NATIVE = "native"

@Composable
fun MastodonCrossPostModeSelector(
    selectedMode: String,
    onSelectMode: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        shape = FediColors.ControlShape,
        color = FediColors.SurfaceRaised,
        border = FediColors.PanelBorder,
        modifier = modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .selectableGroup()
                .padding(horizontal = 8.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            CrossPostModeOption(
                title = "Boost FediScrobble post",
                explanation = "Boosts your FediScrobble post on Mastodon so followers of both accounts only see it once.",
                selected = selectedMode == MASTODON_MODE_BOOST,
                onSelect = { onSelectMode(MASTODON_MODE_BOOST) },
            )
            CrossPostModeOption(
                title = "Post natively to Mastodon",
                explanation = "Publishes a separate native post from your Mastodon account with cover art attached.",
                selected = selectedMode == MASTODON_MODE_NATIVE,
                onSelect = { onSelectMode(MASTODON_MODE_NATIVE) },
            )
        }
    }
}

@Composable
private fun CrossPostModeOption(
    title: String,
    explanation: String,
    selected: Boolean,
    onSelect: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .selectable(
                selected = selected,
                role = Role.RadioButton,
                onClick = onSelect,
            )
            .padding(horizontal = 6.dp, vertical = 6.dp),
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        RadioButton(
            selected = selected,
            onClick = null,
            colors = RadioButtonDefaults.colors(
                selectedColor = FediColors.Accent,
                unselectedColor = FediColors.Muted,
            ),
            modifier = Modifier.padding(top = 2.dp),
        )
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium,
                color = FediColors.Ink,
            )
            Text(
                text = explanation,
                style = MaterialTheme.typography.bodySmall,
                color = FediColors.Muted,
            )
        }
    }
}

@Composable
fun ShareSpinDialog(
    artist: String,
    track: String,
    instanceDomain: String,
    onDismiss: () -> Unit,
    onConfirm: (comment: String, postToMastodon: Boolean, mastodonMode: String) -> Unit,
    onSystemShare: (() -> Unit)? = null,
) {
    var comment by remember { mutableStateOf("") }
    var postToMastodon by remember { mutableStateOf(false) }
    var mastodonMode by remember { mutableStateOf(MASTODON_MODE_BOOST) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = FediColors.Surface,
        title = { Text("Share spin") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    text = "$artist — $track",
                    style = MaterialTheme.typography.titleMedium,
                    color = FediColors.Accent,
                )
                OutlinedTextField(
                    value = comment,
                    onValueChange = { comment = it.take(280) },
                    label = { Text("Optional note") },
                    placeholder = { Text("Loving this pressing...") },
                    maxLines = 3,
                    colors = fediTextFieldColors(),
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .clickable(
                            role = Role.Switch,
                            onClick = { postToMastodon = !postToMastodon },
                        ),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = if (instanceDomain.isNotBlank()) "Also cross-post to $instanceDomain" else "Also cross-post to Mastodon",
                        style = MaterialTheme.typography.bodySmall,
                        color = FediColors.Ink,
                        modifier = Modifier
                            .weight(1f)
                            .padding(end = 8.dp),
                    )
                    Switch(
                        checked = postToMastodon,
                        onCheckedChange = null,
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = FediColors.AccentInk,
                            checkedTrackColor = FediColors.Accent,
                        ),
                    )
                }
                if (postToMastodon) {
                    MastodonCrossPostModeSelector(
                        selectedMode = mastodonMode,
                        onSelectMode = { mastodonMode = it },
                    )
                }
                if (onSystemShare != null) {
                    OutlinedButton(
                        onClick = onSystemShare,
                        border = BorderStroke(1.dp, FediColors.ControlBorder),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp),
                    ) {
                        Text("Share link with another app")
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(comment, postToMastodon, mastodonMode) },
                colors = ButtonDefaults.buttonColors(
                    containerColor = FediColors.Accent,
                    contentColor = FediColors.AccentInk,
                ),
                modifier = Modifier.heightIn(min = 48.dp),
            ) {
                Text("Share spin")
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.heightIn(min = 48.dp),
            ) {
                Text("Cancel")
            }
        },
    )
}
