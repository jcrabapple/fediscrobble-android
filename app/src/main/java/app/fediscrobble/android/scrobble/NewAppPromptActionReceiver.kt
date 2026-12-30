package app.fediscrobble.android.scrobble

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import app.fediscrobble.android.AppContainer
import app.fediscrobble.android.FediScrobbleApplication
import app.fediscrobble.android.data.local.PlayerRuleEntity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class NewAppPromptActionReceiver : BroadcastReceiver() {
    internal var containerOverride: AppContainer? = null

    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        val container = containerOverride
            ?: (context.applicationContext as? FediScrobbleApplication)?.container
            ?: return

        val pendingResult = goAsync()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        scope.launch {
            try {
                handleIntent(container, intent, action)
            } finally {
                pendingResult.finish()
            }
        }
    }

    internal suspend fun handleIntent(
        container: AppContainer,
        intent: Intent,
        action: String,
    ) {
        val packageName = intent.getStringExtra(NewAppPromptNotificationManager.EXTRA_PACKAGE_NAME)
            ?.trim()
            .orEmpty()
        if (packageName.isEmpty()) return

        val existing = container.database.playerRuleDao().getByPackage(packageName)
        val appName = intent.getStringExtra(NewAppPromptNotificationManager.EXTRA_APP_NAME)
            ?.takeIf { it.isNotBlank() }
            ?: existing?.appName?.takeIf { it.isNotBlank() }
            ?: packageName
        val lastSeenAtMs = existing?.lastSeenAtMs ?: System.currentTimeMillis()

        when (action) {
            ACTION_SCROBBLE -> {
                container.database.playerRuleDao().upsert(
                    PlayerRuleEntity(
                        packageName = packageName,
                        appName = appName,
                        enabled = true,
                        autoDetected = false,
                        lastSeenAtMs = lastSeenAtMs,
                        reviewed = true,
                        prompted = true,
                    )
                )
                container.newAppPromptNotificationManager.cancel(packageName)
                ListenerStateBus.requestSessionEvaluation()
            }

            ACTION_IGNORE -> {
                container.database.playerRuleDao().upsert(
                    PlayerRuleEntity(
                        packageName = packageName,
                        appName = appName,
                        enabled = false,
                        autoDetected = false,
                        lastSeenAtMs = lastSeenAtMs,
                        reviewed = true,
                        prompted = true,
                    )
                )
                container.newAppPromptNotificationManager.cancel(packageName)
            }
        }
    }

    companion object {
        const val ACTION_SCROBBLE = "app.fediscrobble.android.internal.NEW_APP_SCROBBLE"
        const val ACTION_IGNORE = "app.fediscrobble.android.internal.NEW_APP_IGNORE"
    }
}
