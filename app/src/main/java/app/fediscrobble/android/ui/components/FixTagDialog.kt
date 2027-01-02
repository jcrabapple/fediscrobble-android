package app.fediscrobble.android.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import app.fediscrobble.android.ui.screens.fediTextFieldColors
import app.fediscrobble.android.ui.theme.FediColors

@Composable
fun FixTagDialog(
    initialArtist: String,
    initialTrack: String,
    initialAlbum: String,
    onDismiss: () -> Unit,
    onSave: (artist: String, track: String, album: String) -> Unit,
    title: String = "Fix track tags",
    subtitle: String = "Applies before this spin commits to FediScrobble.",
    confirmLabel: String = "Save",
    maxFieldLength: Int? = null,
) {
    FixTagDialog(
        initialArtist = initialArtist,
        initialTrack = initialTrack,
        initialAlbum = initialAlbum,
        onDismiss = onDismiss,
        onSave = { artist, track, album, _ -> onSave(artist, track, album) },
        title = title,
        subtitle = subtitle,
        confirmLabel = confirmLabel,
        maxFieldLength = maxFieldLength,
        showRememberOption = false,
        defaultRemember = false,
    )
}

@Composable
fun FixTagDialog(
    initialArtist: String,
    initialTrack: String,
    initialAlbum: String,
    onDismiss: () -> Unit,
    onSave: (artist: String, track: String, album: String, rememberRule: Boolean) -> Unit,
    title: String = "Fix track tags",
    subtitle: String = "Applies before this spin commits to FediScrobble.",
    confirmLabel: String = "Save",
    maxFieldLength: Int? = null,
    showRememberOption: Boolean = false,
    defaultRemember: Boolean = false,
    initialAlbumArtist: String? = null,
    showApplyToMatchingOption: Boolean = false,
    onSaveExtended: ((artist: String, track: String, album: String, albumArtist: String, rememberRule: Boolean, applyToMatching: Boolean) -> Unit)? = null,
) {
    var artist by rememberSaveable { mutableStateOf(initialArtist) }
    var track by rememberSaveable { mutableStateOf(initialTrack) }
    var album by rememberSaveable { mutableStateOf(initialAlbum) }
    var albumArtist by rememberSaveable { mutableStateOf(initialAlbumArtist.orEmpty()) }
    var rememberRule by rememberSaveable { mutableStateOf(defaultRemember) }
    var applyToMatching by rememberSaveable { mutableStateOf(false) }

    val withinLengthLimit = maxFieldLength == null || (
        artist.trim().length <= maxFieldLength &&
            track.trim().length <= maxFieldLength &&
            album.trim().length <= maxFieldLength &&
            albumArtist.trim().length <= maxFieldLength
        )
    val canSave = artist.isNotBlank() && track.isNotBlank() && withinLengthLimit

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = FediColors.Surface,
        title = { Text(title) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = FediColors.Muted,
                )
                OutlinedTextField(
                    value = track,
                    onValueChange = { value -> track = maxFieldLength?.let(value::take) ?: value },
                    label = { Text("Track") },
                    singleLine = true,
                    colors = fediTextFieldColors(),
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = artist,
                    onValueChange = { value -> artist = maxFieldLength?.let(value::take) ?: value },
                    label = { Text("Artist") },
                    singleLine = true,
                    colors = fediTextFieldColors(),
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = album,
                    onValueChange = { value -> album = maxFieldLength?.let(value::take) ?: value },
                    label = { Text("Album (optional)") },
                    singleLine = true,
                    colors = fediTextFieldColors(),
                    modifier = Modifier.fillMaxWidth(),
                )
                if (initialAlbumArtist != null) {
                    OutlinedTextField(
                        value = albumArtist,
                        onValueChange = { value -> albumArtist = maxFieldLength?.let(value::take) ?: value },
                        label = { Text("Album artist (optional)") },
                        singleLine = true,
                        colors = fediTextFieldColors(),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                if (showRememberOption) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .toggleable(
                                value = rememberRule,
                                role = Role.Checkbox,
                                onValueChange = { rememberRule = it },
                            ),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Checkbox(
                            checked = rememberRule,
                            onCheckedChange = null,
                            colors = CheckboxDefaults.colors(
                                checkedColor = FediColors.Accent,
                                checkmarkColor = FediColors.AccentInk,
                                uncheckedColor = FediColors.ControlBorder,
                            ),
                        )
                        Text(
                            text = "Remember this edit for future plays",
                            style = MaterialTheme.typography.bodySmall,
                            color = FediColors.Ink,
                        )
                    }
                }
                if (showApplyToMatchingOption) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .toggleable(
                                value = applyToMatching,
                                role = Role.Checkbox,
                                onValueChange = { applyToMatching = it },
                            ),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Checkbox(
                            checked = applyToMatching,
                            onCheckedChange = null,
                            colors = CheckboxDefaults.colors(
                                checkedColor = FediColors.Accent,
                                checkmarkColor = FediColors.AccentInk,
                                uncheckedColor = FediColors.ControlBorder,
                            ),
                        )
                        Text(
                            text = "Apply to matching plays in history",
                            style = MaterialTheme.typography.bodySmall,
                            color = FediColors.Ink,
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (onSaveExtended != null) {
                        onSaveExtended(artist, track, album, albumArtist, rememberRule, applyToMatching)
                    } else {
                        onSave(artist, track, album, rememberRule)
                    }
                },
                enabled = canSave,
                colors = ButtonDefaults.buttonColors(
                    containerColor = FediColors.Accent,
                    contentColor = FediColors.AccentInk,
                ),
                modifier = Modifier.heightIn(min = 48.dp),
            ) {
                Text(confirmLabel)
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
