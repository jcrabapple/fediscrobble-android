package app.fediscrobble.android.scrobble

import android.app.SearchManager
import android.content.Context
import android.content.Intent
import android.provider.MediaStore

object PlayerLauncher {

    fun buildPlayFromSearchIntent(
        artist: String,
        track: String? = null,
        album: String? = null,
        preferredPackage: String? = null,
    ): Intent {
        val cleanArtist = artist.trim()
        val cleanTrack = track?.trim()?.takeIf { it.isNotEmpty() }
        val cleanAlbum = album?.trim()?.takeIf { it.isNotEmpty() }

        val query = listOfNotNull(cleanArtist.takeIf { it.isNotEmpty() }, cleanTrack ?: cleanAlbum)
            .joinToString(" ")
            .ifEmpty { cleanArtist }

        val focus = when {
            cleanTrack != null -> MediaStore.Audio.Media.ENTRY_CONTENT_TYPE
            cleanAlbum != null -> MediaStore.Audio.Albums.ENTRY_CONTENT_TYPE
            else -> MediaStore.Audio.Artists.ENTRY_CONTENT_TYPE
        }

        return Intent(MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH).apply {
            putExtra(SearchManager.QUERY, query)
            putExtra(MediaStore.EXTRA_MEDIA_FOCUS, focus)
            if (cleanArtist.isNotEmpty()) putExtra(MediaStore.EXTRA_MEDIA_ARTIST, cleanArtist)
            if (cleanAlbum != null) putExtra(MediaStore.EXTRA_MEDIA_ALBUM, cleanAlbum)
            if (cleanTrack != null) putExtra(MediaStore.EXTRA_MEDIA_TITLE, cleanTrack)
            if (!preferredPackage.isNullOrBlank()) {
                setPackage(preferredPackage.trim())
            }
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }

    fun openInPlayer(
        context: Context,
        artist: String,
        track: String? = null,
        album: String? = null,
        preferredPackage: String? = null,
    ): Boolean {
        val pm = context.packageManager
        if (!preferredPackage.isNullOrBlank()) {
            val targeted = buildPlayFromSearchIntent(artist, track, album, preferredPackage)
            if (targeted.resolveActivity(pm) != null) {
                return runCatching {
                    context.startActivity(targeted)
                    true
                }.getOrDefault(false)
            }
        }

        val fallback = buildPlayFromSearchIntent(artist, track, album, preferredPackage = null)
        if (fallback.resolveActivity(pm) == null) {
            return false
        }
        val chooser = Intent.createChooser(fallback, "Open in music player").apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return runCatching {
            context.startActivity(chooser)
            true
        }.getOrDefault(false)
    }

    fun resolvePreferredAppLabel(context: Context, packageName: String?): String? {
        if (packageName.isNullOrBlank()) return null
        return runCatching {
            @Suppress("DEPRECATION")
            val info = context.packageManager.getApplicationInfo(packageName, 0)
            context.packageManager.getApplicationLabel(info).toString()
        }.getOrNull()
    }
}
