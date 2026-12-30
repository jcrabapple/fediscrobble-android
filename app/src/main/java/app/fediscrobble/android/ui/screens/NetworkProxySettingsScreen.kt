package app.fediscrobble.android.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import app.fediscrobble.android.data.AppSettings
import app.fediscrobble.android.ui.theme.FediColors

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NetworkProxySettingsScreen(
    settings: AppSettings,
    proxyUsernamePreview: String = "",
    proxyHasPassword: Boolean = false,
    proxyTestStatus: String? = null,
    onBack: () -> Unit,
    onSaveProxySettings: (type: String, host: String, port: Int, username: String, password: String) -> Unit,
    onClearProxyCredentials: () -> Unit = {},
    onTestProxyConnection: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    var proxyTypeInput by remember(settings.proxyType) { mutableStateOf(settings.proxyType) }
    var proxyHostInput by remember(settings.proxyHost) { mutableStateOf(settings.proxyHost) }
    var proxyPortInput by remember(settings.proxyPort) {
        mutableStateOf(if (settings.proxyPort > 0) settings.proxyPort.toString() else "")
    }
    var proxyUserInput by remember(proxyUsernamePreview) { mutableStateOf(proxyUsernamePreview) }
    var proxyPassInput by remember { mutableStateOf("") }

    Scaffold(
        containerColor = Color.Transparent,
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = {
            TopAppBar(
                title = { Text("Network proxy", style = MaterialTheme.typography.titleLarge) },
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
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            listOf(
                                AppSettings.PROXY_NONE to "Direct (None)",
                                AppSettings.PROXY_HTTP to "HTTP",
                                AppSettings.PROXY_SOCKS to "SOCKS5",
                            ).forEach { (type, label) ->
                                FilterChip(
                                    selected = proxyTypeInput == type,
                                    onClick = {
                                        proxyTypeInput = type
                                        if (type == AppSettings.PROXY_NONE) {
                                            onSaveProxySettings(AppSettings.PROXY_NONE, "", 0, "", "")
                                        }
                                    },
                                    label = { Text(label) },
                                    modifier = Modifier.heightIn(min = 48.dp),
                                )
                            }
                        }
                        if (proxyTypeInput != AppSettings.PROXY_NONE) {
                            OutlinedTextField(
                                value = proxyHostInput,
                                onValueChange = { proxyHostInput = it },
                                label = { Text("Proxy host (e.g. 127.0.0.1)") },
                                singleLine = true,
                                colors = fediTextFieldColors(),
                                modifier = Modifier.fillMaxWidth(),
                            )
                            OutlinedTextField(
                                value = proxyPortInput,
                                onValueChange = { proxyPortInput = it.filter { ch -> ch.isDigit() }.take(5) },
                                label = { Text("Port (1–65535)") },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                colors = fediTextFieldColors(),
                                modifier = Modifier.fillMaxWidth(),
                            )
                            if (proxyTypeInput == AppSettings.PROXY_HTTP) {
                                OutlinedTextField(
                                    value = proxyUserInput,
                                    onValueChange = { proxyUserInput = it },
                                    label = { Text("Username (optional)") },
                                    singleLine = true,
                                    colors = fediTextFieldColors(),
                                    modifier = Modifier.fillMaxWidth(),
                                )
                                OutlinedTextField(
                                    value = proxyPassInput,
                                    onValueChange = { proxyPassInput = it },
                                    label = {
                                        Text(
                                            if (proxyHasPassword) {
                                                "Password (saved — enter to replace)"
                                            } else {
                                                "Password (optional)"
                                            }
                                        )
                                    },
                                    singleLine = true,
                                    visualTransformation = PasswordVisualTransformation(),
                                    colors = fediTextFieldColors(),
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            } else {
                                Text(
                                    text = "SOCKS5 authentication is not supported by OkHttp; only unauthenticated SOCKS5 proxies can be used.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = FediColors.Muted,
                                )
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Button(
                                    onClick = {
                                        val isHttp = proxyTypeInput == AppSettings.PROXY_HTTP
                                        onSaveProxySettings(
                                            proxyTypeInput,
                                            proxyHostInput,
                                            proxyPortInput.toIntOrNull() ?: 0,
                                            if (isHttp) proxyUserInput else "",
                                            if (isHttp) proxyPassInput else "",
                                        )
                                        proxyPassInput = ""
                                    },
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = FediColors.Accent,
                                        contentColor = FediColors.AccentInk,
                                    ),
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 48.dp),
                                ) { Text("Save proxy") }
                                OutlinedButton(
                                    onClick = onTestProxyConnection,
                                    border = BorderStroke(1.dp, FediColors.ControlBorder),
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 48.dp),
                                ) { Text("Test") }
                            }
                            if (proxyUserInput.isNotBlank() || proxyHasPassword) {
                                OutlinedButton(
                                    onClick = {
                                        proxyUserInput = ""
                                        proxyPassInput = ""
                                        onClearProxyCredentials()
                                    },
                                    border = BorderStroke(1.dp, FediColors.Danger.copy(alpha = 0.6f)),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 48.dp),
                                ) {
                                    Text("Clear proxy credentials", color = FediColors.Danger)
                                }
                            }
                        }
                        if (!proxyTestStatus.isNullOrBlank()) {
                            Text(
                                text = proxyTestStatus,
                                style = MaterialTheme.typography.bodySmall,
                                color = FediColors.Accent,
                            )
                        }
                    }
                }

                Spacer(Modifier.height(16.dp))
            }
        }
    }
}
