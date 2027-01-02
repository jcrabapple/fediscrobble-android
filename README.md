# FediScrobble for Android

A lightweight, FOSS Android music scrobbler and listening companion built for **FediScrobble** (`https://fediscrobble.app` or any self-hosted FediScrobble node).

- **1-tap Sign in with Fediverse** via Chrome Custom Tabs + OAuth PKCE (`fediscrobble://auth/callback`), or connect with a personal ListenBrainz scrobble token.
- **Nocturnal hi-fi vinyl club aesthetic** matching the FediScrobble web app (`#0B0E13` canvas, mint & coral accents, Inter tabular numerals, procedural vinyl sleeve fallback).
- **Reliable playback detection** via `NotificationListenerService` + `MediaSessionManager`, Repeat-One loop tracking, listener disconnect/restart checkpoints, active-time scrobble timer (pauses don't count, seeks don't cheat), player catalog filtering, YouTube Music metadata cleanup, and Room v11 + WorkManager offline scrobble/love queues.
- **Full 4-tab layout** (**Turntable**, **Charts**, **Friends**, **Players**) with tablet `>= 840.dp` two-pane Friends view, preserved per-tab scroll state, **History** browser (server date/month jump + full-library search), **Collage generator** (1-tap Fediverse posting, Boost vs Native Mastodon cross-posting, Copy alt text), **Entity info & tags**, **Current obsession**, **Tag & regex rules**, **Home-screen widgets**, **Ongoing notification**, **HTTP/SOCKS5 proxy** (including Coil image loader routing), and an Android **Quick Settings Tile** (`Scrobbling` / `Private` / `Paused`).

## Download

Signed release APKs and SHA-256 checksums are published on [GitHub Releases](https://github.com/jcrabapple/fediscrobble-android/releases) (and can be tracked automatically with [Obtainium](https://obtainium.imranr.dev/)).

> **Upgrading from a debug build?** Signed release APKs use a release signing key, so Android requires uninstalling any earlier `debug` APK once before installing the signed release APK.

## Building from Source

### Debug APK

```bash
./gradlew :app:testDebugUnitTest :app:assembleDebug
```

The debug APK is written to `app/build/outputs/apk/debug/app-debug.apk`.

### Signed Release APK

Configure signing either with `~/.config/fediscrobble-signing/key.properties` (`storeFile`, `storePassword`, `keyAlias`, `keyPassword`) or via environment variables (`FEDISCROBBLE_KEYSTORE_PATH`, `FEDISCROBBLE_KEYSTORE_PASSWORD`, `FEDISCROBBLE_KEY_ALIAS`, `FEDISCROBBLE_KEY_PASSWORD`), then run:

```bash
./gradlew :app:testDebugUnitTest :app:assembleRelease
```

The signed APK is written to `app/build/outputs/apk/release/app-release.apk`.

## License

MIT — see [LICENSE](LICENSE).
