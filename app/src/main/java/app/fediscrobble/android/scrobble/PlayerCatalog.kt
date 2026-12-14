package app.fediscrobble.android.scrobble

object PlayerCatalog {
    val KNOWN_MUSIC_PACKAGES: Set<String> = setOf(
        "com.spotify.music",
        "com.spotify.lite",
        "com.google.android.apps.youtube.music",
        "app.revanced.android.apps.youtube.music",
        "tv.plex.labs.plexamp",
        "app.symfonik.music.player",
        "org.moire.ultrasonic",
        "com.bandcamp.android",
        "com.aspiro.tidal",
        "com.apple.android.music",
        "deezer.android.app",
        "com.qobuz.music",
        "com.soundcloud.android",
        "in.krosbits.musicolet",
        "com.foobar2000.foobar2000",
        "org.lineageos.eleven",
        "com.maxmpz.audioplayer",
        "gonemad.gmmp",
        "ch.blinkenlights.android.vanilla",
        "code.name.monkey.retromusic",
        "io.github.muntashirakon.Music",
        "com.metrolist.music",
        "com.zionhuang.music",
        "it.fast4x.rimusic",
        "com.unicornsonlsd.finamp",
        "org.jellyfin.mobile",
        "com.amazon.mp3",
        "com.sec.android.app.music",
        "com.miui.player",
    )

    val IGNORED_NON_MUSIC_PACKAGES: Set<String> = setOf(
        "com.google.android.youtube",
        "com.netflix.mediaclient",
        "com.amazon.avod.thirdpartyclient",
        "com.disney.disneyplus",
        "tv.twitch.android.app",
        "de.danoeh.antennapod",
        "au.com.shiftyjelly.pocketcasts",
        "com.bambuna.podcastaddict",
        "com.google.android.apps.podcasts",
        "com.zhiliaoapp.musically",
        "com.instagram.android",
        "com.reddit.frontpage",
        "com.android.chrome",
        "org.mozilla.firefox",
        "org.mozilla.fenix",
    )

    fun isAutoEnabledByDefault(packageName: String): Boolean =
        packageName in KNOWN_MUSIC_PACKAGES && packageName !in IGNORED_NON_MUSIC_PACKAGES
}
