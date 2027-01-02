package app.fediscrobble.android.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import app.fediscrobble.android.data.AppSettings
import app.fediscrobble.android.ui.FeedbackEvent
import app.fediscrobble.android.ui.TurntableUiState
import app.fediscrobble.android.ui.screens.fediTextFieldColors
import app.fediscrobble.android.ui.theme.FediColors

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReauthSheet(
    settings: AppSettings,
    uiState: TurntableUiState,
    pendingCount: Int,
    onDismiss: () -> Unit,
    onSignInWithFediverse: (serverOrigin: String, handle: String) -> Unit,
    onConnectToken: (serverOrigin: String, token: String) -> Unit,
    feedback: FeedbackEvent? = null,
    onDismissFeedback: () -> Unit = {},
    pendingLoveCount: Int = 0,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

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
        ReauthSheetContent(
            settings = settings,
            uiState = uiState,
            pendingCount = pendingCount,
            onDismiss = onDismiss,
            onSignInWithFediverse = onSignInWithFediverse,
            onConnectToken = onConnectToken,
            feedback = feedback,
            onDismissFeedback = onDismissFeedback,
            pendingLoveCount = pendingLoveCount,
        )
    }
}

@Composable
internal fun ReauthSheetContent(
    settings: AppSettings,
    uiState: TurntableUiState,
    pendingCount: Int,
    onDismiss: () -> Unit,
    onSignInWithFediverse: (serverOrigin: String, handle: String) -> Unit,
    onConnectToken: (serverOrigin: String, token: String) -> Unit,
    feedback: FeedbackEvent? = null,
    onDismissFeedback: () -> Unit = {},
    modifier: Modifier = Modifier,
    pendingLoveCount: Int = 0,
) {
    var serverOrigin by rememberSaveable(settings.serverOrigin) {
        mutableStateOf(settings.serverOrigin.ifBlank { AppSettings.DEFAULT_ORIGIN })
    }
    var fediverseHandle by rememberSaveable(settings.handle) {
        mutableStateOf(settings.handle)
    }
    var manualExpanded by rememberSaveable { mutableStateOf(false) }
    var manualToken by remember { mutableStateOf("") }
    val reducedMotion = rememberReducedMotion()

    Column(
        modifier = modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .imePadding()
            .navigationBarsPadding()
            .padding(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "Reconnect your session",
                style = MaterialTheme.typography.titleLarge,
                color = FediColors.Ink,
                modifier = Modifier.weight(1f),
            )
            IconButton(
                onClick = onDismiss,
                modifier = Modifier.size(48.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = "Close",
                    tint = FediColors.Muted,
                )
            }
        }

        // Queue-safety notice
        Surface(
            shape = FediColors.ControlShape,
            color = FediColors.Accent.copy(alpha = 0.12f),
            border = BorderStroke(1.dp, FediColors.Accent.copy(alpha = 0.30f)),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.Top,
            ) {
                Icon(
                    imageVector = Icons.Rounded.VerifiedUser,
                    contentDescription = null,
                    tint = FediColors.Accent,
                    modifier = Modifier.size(20.dp),
                )
                Text(
                    text = when {
                        pendingCount > 0 && pendingLoveCount > 0 ->
                            "$pendingCount offline scrobble${if (pendingCount == 1) "" else "s"} and $pendingLoveCount love${if (pendingLoveCount == 1) "" else "s"} are safely queued and will sync automatically once you sign in."
                        pendingCount > 0 ->
                            "$pendingCount offline scrobble${if (pendingCount == 1) "" else "s"} " +
                                "${if (pendingCount == 1) "is" else "are"} safely queued and will sync automatically once you sign in."
                        pendingLoveCount > 0 ->
                            "$pendingLoveCount offline love${if (pendingLoveCount == 1) "" else "s"} " +
                                "${if (pendingLoveCount == 1) "is" else "are"} safely queued and will sync automatically once you sign in."
                        else ->
                            "Your local settings and listening history stay intact. Sign in to resume syncing your plays."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = FediColors.Ink,
                    modifier = Modifier.weight(1f),
                )
            }
        }

        if (feedback != null) {
            FeedbackBanner(
                message = feedback.message,
                isError = feedback.isError,
                onDismiss = onDismissFeedback,
                dismissLabel = feedback.dismissLabel,
                actionLabel = feedback.actionLabel,
                onAction = feedback.onAction,
                verticalPadding = 10.dp,
            )
        }

        OutlinedTextField(
            value = serverOrigin,
            onValueChange = { serverOrigin = it },
            label = { Text("FediScrobble server") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(
                keyboardType = KeyboardType.Uri,
                imeAction = ImeAction.Next,
                capitalization = KeyboardCapitalization.None,
                autoCorrectEnabled = false,
            ),
            colors = fediTextFieldColors(),
            modifier = Modifier.fillMaxWidth(),
        )

        OutlinedTextField(
            value = fediverseHandle,
            onValueChange = { fediverseHandle = it },
            label = { Text("Fediverse handle") },
            placeholder = { Text("@you@mastodon.social") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(
                keyboardType = KeyboardType.Email,
                imeAction = ImeAction.Go,
                capitalization = KeyboardCapitalization.None,
                autoCorrectEnabled = false,
            ),
            keyboardActions = KeyboardActions(
                onGo = { if (!uiState.authBusy) onSignInWithFediverse(serverOrigin, fediverseHandle) },
            ),
            colors = fediTextFieldColors(),
            modifier = Modifier.fillMaxWidth(),
        )

        Button(
            onClick = { onSignInWithFediverse(serverOrigin, fediverseHandle) },
            enabled = !uiState.authBusy,
            colors = ButtonDefaults.buttonColors(
                containerColor = FediColors.Accent,
                contentColor = FediColors.AccentInk,
            ),
            shape = RoundedCornerShape(999.dp),
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp),
        ) {
            if (uiState.authBusy) {
                CircularProgressIndicator(
                    modifier = Modifier.size(18.dp),
                    color = FediColors.AccentInk,
                    strokeWidth = 2.dp,
                )
            } else {
                Text(
                    text = "Sign in with Fediverse",
                    style = MaterialTheme.typography.labelLarge,
                )
            }
        }

        // Expandable personal scrobble token fallback
        Surface(
            shape = FediColors.ControlShape,
            color = FediColors.SurfaceRaised,
            border = BorderStroke(1.dp, FediColors.Line),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                TextButton(
                    onClick = { manualExpanded = !manualExpanded },
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .padding(horizontal = 6.dp)
                        .semantics {
                            stateDescription = if (manualExpanded) "Expanded" else "Collapsed"
                        },
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "Paste a personal scrobble token instead",
                            style = MaterialTheme.typography.bodyMedium,
                            color = FediColors.Muted,
                            modifier = Modifier.weight(1f),
                        )
                        Icon(
                            imageVector = if (manualExpanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                            contentDescription = null,
                            tint = FediColors.Muted,
                        )
                    }
                }

                AnimatedVisibility(
                    visible = manualExpanded,
                    enter = if (reducedMotion) EnterTransition.None else expandVertically() + fadeIn(),
                    exit = if (reducedMotion) ExitTransition.None else shrinkVertically() + fadeOut(),
                ) {
                    Column(
                        modifier = Modifier.padding(start = 14.dp, end = 14.dp, bottom = 14.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        OutlinedTextField(
                            value = manualToken,
                            onValueChange = { manualToken = it },
                            label = { Text("Personal scrobble token") },
                            placeholder = { Text("Paste token here") },
                            singleLine = true,
                            visualTransformation = PasswordVisualTransformation(),
                            keyboardOptions = KeyboardOptions(
                                keyboardType = KeyboardType.Password,
                                imeAction = ImeAction.Done,
                                autoCorrectEnabled = false,
                            ),
                            keyboardActions = KeyboardActions(
                                onDone = {
                                    if (!uiState.authBusy && manualToken.isNotBlank()) {
                                        onConnectToken(serverOrigin, manualToken)
                                    }
                                },
                            ),
                            colors = fediTextFieldColors(),
                            modifier = Modifier.fillMaxWidth(),
                        )
                        OutlinedButton(
                            onClick = { onConnectToken(serverOrigin, manualToken) },
                            enabled = !uiState.authBusy && manualToken.isNotBlank(),
                            shape = FediColors.ControlShape,
                            border = BorderStroke(1.dp, FediColors.ControlBorder),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp),
                        ) {
                            Text(
                                text = "Connect token",
                                style = MaterialTheme.typography.labelLarge,
                                color = FediColors.Ink,
                            )
                        }
                    }
                }
            }
        }
    }
}
