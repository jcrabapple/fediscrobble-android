package app.fediscrobble.android.scrobble

import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import app.fediscrobble.android.FediScrobbleApplication
import app.fediscrobble.android.data.AppSettings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

class ScrobbleTileService : TileService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    override fun onStartListening() {
        super.onStartListening()
        scope.launch {
            val app = application as FediScrobbleApplication
            updateTile(app.container.settingsRepository.current())
        }
    }

    override fun onClick() {
        super.onClick()
        scope.launch {
            val repo = (application as FediScrobbleApplication).container.settingsRepository
            repo.cycleQuickTileState()
            updateTile(repo.current())
        }
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    private fun updateTile(settings: AppSettings) {
        val tile = qsTile ?: return
        tile.label = "FediScrobble"
        when {
            settings.scrobblingPaused -> {
                tile.state = Tile.STATE_INACTIVE
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    tile.subtitle = "Paused"
                }
            }
            settings.privateSession -> {
                tile.state = Tile.STATE_ACTIVE
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    tile.subtitle = "Private"
                }
            }
            else -> {
                tile.state = Tile.STATE_ACTIVE
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    tile.subtitle = "Scrobbling"
                }
            }
        }
        tile.updateTile()
    }
}
