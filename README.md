# FediScrobble for Android

A simple, lightweight, FOSS Android music scrobbler built exclusively for **FediScrobble** (`https://fediscrobble.app` or any self-hosted FediScrobble node).

- **1-tap Sign in with Fediverse** via Chrome Custom Tabs + OAuth PKCE (`fediscrobble://auth/callback`), or connect with a personal ListenBrainz scrobble token.
- **Nocturnal hi-fi vinyl club aesthetic** matching the FediScrobble web app (`#0B0E13` canvas, mint & coral accents, Inter tabular numerals, procedural vinyl sleeve fallback).
- **Reliable playback detection** via `NotificationListenerService` + `MediaSessionManager`, active-time scrobble timer (pauses don't count, seeks don't cheat), YouTube Music metadata cleanup, and Room + WorkManager offline scrobble queue.
- **Lean 2-tab layout**: **Turntable** (live Now Playing hero + Recent Spins with Love/Share/Delete) and **Players** (simple per-app switches + listener diagnostics), plus **Settings** and an Android **Quick Settings Tile** (`Scrobbling` / `Private` / `Paused`).

## Building from Source

```bash
./gradlew :app:testDebugUnitTest :app:assembleDebug
```

The debug APK is written to `app/build/outputs/apk/debug/app-debug.apk`.
