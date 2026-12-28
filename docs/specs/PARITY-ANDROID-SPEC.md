# FediScrobble Android: Feature-Parity Audit & Implementation Spec (vs Pano Scrobbler)

- **Repository**: `/home/jason/projects/fediscrobble-android` (`jcrabapple/fediscrobble-android`)
- **Audited Commit**: `main` @ `1b81c02` (`v0.1.1`, `versionCode = 2`, 2026-12-27)
- **Open PRs Audited**:
  - **PR #1** (`stitch/batch-scrobble-import-and-index-queue-jm0-...`): Batch offline backlogs with `import` and index pending scrobble queue
  - **PR #2** (`stitch/tag-rules-and-mobile-scrobble-edit-jm1-...`): Local simple & regex tag rules and mobile post-scrobble tag editing
  - **PR #3** (`stitch/fix-queue-starvation-add-pending-sheet-jm1-...`): Queue starvation fix and in-feed `PendingQueueSheet` with edit & retry
- **Backend Contract Reference**: `/home/jason/projects/fediscrobble/docs/specs/PARITY-WEB-SPEC.md` (`master` @ `a9b10b6`)
- **Runtime Baseline**: Single-module Kotlin 2.0.21, AGP 8.7.0, KSP 2.0.21-1.0.28, Compose BOM `2024.12.01`, Material 3, Room `2.7.2`, DataStore Preferences `1.1.1`, WorkManager `2.10.0`, OkHttp `4.12.0`, Coil `2.5.0`, Kotlinx Serialization `1.7.3`, `minSdk = 26`, `targetSdk = 35`, `compileSdk = 35`, `-Werror`, manual DI (`AppContainer`).
- **Hard Constraints**: Zero Google Play Services, zero Firebase/analytics/telemetry SDKs, zero new Maven dependencies required for Wave 1 or Wave 2, WCAG `48.dp` minimum touch targets, `Icons.AutoMirrored.Rounded.*` directional icons, system reduced-motion (`ANIMATOR_DURATION_SCALE == 0f`) respected everywhere, every enabled capability has a reachable in-app disable/revoke control.

---

## 1. Open PR Coordination & Room Migration Sequencing

Three open Stitch Loop PRs target `main` (`865f041` / `1b81c02`). Each is individually `MERGEABLE`, **but merging them without coordination will break Room schema versioning and duplicate queue logic**:

| PR | Head Branch | Files Touched | Conflicts & Required Merge Order |
| :--- | :--- | :--- | :--- |
| **#1** | `stitch/batch-scrobble-import-and-index-queue-jm0-...` | `Entities.kt`, `Daos.kt`, `AppDatabase.kt`, `schemas/.../2.json`, `FediScrobbleApi.kt`, `Models.kt`, `ScrobbleSyncWorker.kt`, + 3 tests | **Merge 1st (Room v1 -> v2).** Adds composite index `index_pending_scrobbles_attempts_listenedAtEpochSec_id`, `listEligibleOldest`/`listEligibleOldestAfter`/`deleteByIds`/`recordFailureByIds`, `submitImportBatch()` (`listen_type = "import"`, cap 100), chunked drain loop, and HTTP 400 isolation. |
| **#3** | `stitch/fix-queue-starvation-add-pending-sheet-jm1-...` | `AppContainer.kt`, `SecureTokenStore.kt`, `MainActivity.kt`, `Daos.kt`, `ScrobbleSyncWorker.kt`, `MainViewModel.kt`, `PendingQueueSheet.kt` (NEW), `SettingsScreen.kt`, `TurntableScreen.kt`, + 3 tests | **Rebase & merge 2nd (stays Room v2).** Overlaps PR #1 on `Daos.kt` & `ScrobbleSyncWorker.kt`. Preserve PR #1's composite index, batch `import`, keyset pagination, and 400 isolation; graft PR #3's `observeAll`, `recordTransientError` (do not burn `attempts` on network/429/5xx), `resetAttempts`, `resetAllFailed`, `updateMetadataAndReset`, `PendingQueueSheet`, `AppContainer` constructor DI overrides, `open class SecureTokenStore`, and pull-to-refresh queue sync. |
| **#2** | `stitch/tag-rules-and-mobile-scrobble-edit-jm1-...` | `Entities.kt`, `Daos.kt`, `AppDatabase.kt`, `schemas/.../2.json`, `FediScrobbleApi.kt`, `Models.kt`, `FediScrobbleNotificationListener.kt`, `ScrobbleSyncWorker.kt`, `ScrobbleTracker.kt`, `TagRuleEngine.kt` (NEW), `TagRulesCodec.kt` (NEW), `MainActivity.kt`, `MainViewModel.kt`, `SettingsScreen.kt`, `TagRulesScreen.kt` (NEW), `TurntableScreen.kt`, + 5 tests | **Rebase & merge 3rd — RENUMBER Room `MIGRATION_1_2` -> `MIGRATION_2_3` (`version = 3`, export `3.json`).** Direct collision with PR #1's `2.json` and `MIGRATION_1_2`. Keep PR #1's `MIGRATION_1_2`, add PR #2's `simple_tag_rules` + `regex_tag_rules` in `MIGRATION_2_3`. Also overlaps PR #3 on `MainActivity.kt`, `MainViewModel.kt`, `SettingsScreen.kt`, `TurntableScreen.kt`, `Daos.kt`, `ScrobbleSyncWorker.kt`. |

**Binding Baseline Rule**:
- **Android Wave 1** starts after PR #1 + PR #3 + PR #2 are merged (Room **v3** baseline) and introduces **`MIGRATION_3_4` (Room v4)**.
- **Android Wave 2** builds on Wave 1 and introduces **`MIGRATION_4_5` (Room v5)**.
- If an orchestrator chooses to supersede any of PR #1/#2/#3 directly inside Wave 1 instead of merging them first, Wave 1 must absorb their non-duplicated tables/queries cleanly in a single sequential migration chain (`1 -> 2` or `1 -> 2 -> 3`) without leaving colliding schema JSON files.

---

## 2. Full Feature-Parity Gap Matrix (vs Pano Scrobbler)

Status values: `Shipped` | `In PR #1` | `In PR #2` | `In PR #3` | `Missing` | `Deferred/Won't-Do`.

### 2.1 Scrobbling Core

| Feature | Status | Evidence |
| :--- | :--- | :--- |
| `NotificationListenerService` + `MediaSessionManager` playback detection | **Shipped** | `app/src/main/java/app/fediscrobble/android/scrobble/FediScrobbleNotificationListener.kt:52-278`, `app/src/main/AndroidManifest.xml:65-73` |
| Active-time scrobble timer (pauses freeze, seeks don't cheat, >=30s min, 30-90% configurable capped at 4m, same-track repeat detection) | **Shipped** | `app/src/main/java/app/fediscrobble/android/scrobble/ScrobbleTracker.kt:59-337`, `app/src/test/java/app/fediscrobble/android/ScrobbleTrackerTest.kt:37-251` |
| Offline Room queue + WorkManager reconnect sync | **Shipped** | `app/src/main/java/app/fediscrobble/android/data/local/Entities.kt:6-19`, `app/src/main/java/app/fediscrobble/android/scrobble/ScrobbleSyncWorker.kt:10-123` |
| Batch offline backlog sync (`listen_type = "import"`, cap 100), SQL composite index & HTTP 400 isolation | **In PR #1** | PR #1: `Entities.kt`, `Daos.kt`, `AppDatabase.kt` (`MIGRATION_1_2`), `FediScrobbleApi.kt` (`submitImportBatch`), `ScrobbleSyncWorker.kt` |
| Queue starvation fix + in-feed `PendingQueueSheet` (inspect, edit & retry, delete, transient error handling) | **In PR #3** | PR #3: `ui/components/PendingQueueSheet.kt`, `Daos.kt`, `ScrobbleSyncWorker.kt`, `MainViewModel.kt`, `TurntableScreen.kt`, `SettingsScreen.kt` |
| Quick Settings tile (`Scrobbling` / `Private` / `Paused`) & Private Session (`followers` visibility override) | **Shipped** | `app/src/main/java/app/fediscrobble/android/scrobble/ScrobbleTileService.kt:14-64`, `app/src/main/java/app/fediscrobble/android/data/SettingsRepository.kt:188-207`, `AndroidManifest.xml:75-84` |
| Interactive ongoing notification (view track info, edit, love, cancel/ignore, block directly from notification) | **Missing** | `FediScrobbleNotificationListener.kt:110-112` posts no notifications; `AndroidManifest.xml:1-88` lacks `POST_NOTIFICATIONS` permission and notification action receiver. |
| YouTube Music basic metadata cleanup (`- Topic`, `(Official Audio/Video)`) | **Shipped** | `app/src/main/java/app/fediscrobble/android/scrobble/MediaMetadataCleaner.kt:9-49` |
| Pre-scrobble manual "Fix tag" dialog | **Shipped** | `app/src/main/java/app/fediscrobble/android/ui/screens/TurntableScreen.kt:878-948`, `ScrobbleTracker.kt:221-235` |
| Local remembered per-track exact edits ("simple rules"), ordered per-field regex replacements, ReDoS timeout guard, `TagRulesScreen`, & post-scrobble `PATCH /api/v1/mobile/scrobbles/{id}` | **In PR #2** | PR #2: `scrobble/TagRuleEngine.kt`, `scrobble/TagRulesCodec.kt`, `ui/screens/TagRulesScreen.kt`, `Entities.kt` (`SimpleTagRuleEntity`, `RegexTagRuleEntity`), `FediScrobbleApi.kt` (`updateScrobble`) |
| Regex metadata extraction across fields (named capture groups `(?<artist>...)`, `(?<track>...)`, `(?<album>...)`, `(?<albumArtist>...)`), built-in starter regex presets (strip Remastered, extract first artist), & optional server rule sync | **Missing** | PR #2 `TagRuleEngine.kt` applies replacement per field (`applyToTrack`/`Artist`/`Album`) only; no `extractMode`, no `albumArtist` field, no starter presets, no sync with `GET/POST /api/v1/mobile/edit-rules`. |
| App-level scrobble allow/ignore toggles (`PlayersScreen`) | **Shipped** | `Entities.kt:36-43`, `PlayerCatalog.kt:3-56`, `ui/screens/PlayersScreen.kt:51-347` |
| Content blocklists (artists, tracks, albums, album-artists, apps) with action mode: ignore scrobble, auto-skip playback, or auto-mute playback | **Missing** | No `blocklist_entries` table in `Entities.kt:1-43`; `FediScrobbleNotificationListener.kt:186-256` only checks `player_rules` by package name and never calls `transportControls.skipToNext()` or `AudioManager`. |
| Music recognition app scrobbling (Shazam, Audile, Ambient Music Mod, best-effort Pixel Now Playing notification) | **Missing** | `FediScrobbleNotificationListener.kt:110` is `override fun onNotificationPosted(sbn: StatusBarNotification?) = Unit`; no recognition packages in `AndroidManifest.xml:7-32`. |
| Media player `userRating` metadata sync (like/heart in player -> love on FediScrobble) | **Missing** | `FediScrobbleNotificationListener.kt:224-246` reads only `ARTIST`, `ALBUM_ARTIST` (fallback only), `TITLE`, `ALBUM`, `DURATION`; never reads `METADATA_KEY_USER_RATING`. |
| MusicBrainz IDs from media player metadata extras (`recording_mbid`, `release_mbid`, `artist_mbids`, `track_mbid`, `isrc`) + `albumArtist` + `media_player` name forwarded to server | **Missing** | `FediScrobbleNotificationListener.kt:224-246` does not inspect `MediaMetadata.description.extras` or `MediaController.extras`; `Models.kt:112-117` (`AdditionalInfoDto`) and `FediScrobbleApi.kt:184-188,219-223` omit `media_player` and all MBID/ISRC fields. |
| Local CSV / JSONL scrobble logging & export (SAF file export) | **Missing** | `ScrobbleSyncWorker.kt:44` deletes `pending_scrobbles` on sync; `cached_spins` retains only 30 server items; no local append-only log table or CSV/JSONL writer. |
| Import/export of full settings, regex edits, remembered edits, player rules, and blocklists (JSON) | **Missing** *(rules-only in PR #2)* | PR #2 `TagRulesCodec.kt` exports/imports `simple_rules` and `regex_rules` only; no full backup covering `AppSettings`, `player_rules`, `blocklist_entries`, or recognition toggles. |

### 2.2 Discovery, Info & Library

| Feature | Status | Evidence |
| :--- | :--- | :--- |
| Track / Album / Artist / Album-Artist info sheet/screen + personal tags (add/remove) + open directly in source music player | **Missing** | `TurntableScreen.kt:759-875` (`SpinRowCard`) has no row tap handler, no entity info UI, no tag API calls, and no `INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH` launcher. |
| Scrobble history browser with date / month / year jump | **Missing** | `TurntableScreen.kt:349-366` displays only the 30 `cached_spins` from `/api/v1/mobile/home?limit=30` (`FediScrobbleApi.kt:109`); no pagination or date/month/year selector. |
| Search (songs, artists, albums, tags, listeners) & random track/album/artist/loved picker | **Missing** | Only `PlayersScreen.kt:60-68` has a local app-name filter; `FediScrobbleApi.kt` has no search or random endpoints. |
| Charts with period-over-period change indicators (`↑N` / `↓N` / `NEW`), scrobble count graphs (timeline + scrobble clock), and tag clouds | **Missing** | No charts, activity, or tag cloud models, API methods, or screens exist in `app/src/`. |
| Following / friends live listening room & stats view (with taste compare) | **Missing** | No friends/following models, API calls, or screens exist in `app/src/`. |

### 2.3 Widgets, Digests, Sharing, Automation & Platform

| Feature | Status | Evidence |
| :--- | :--- | :--- |
| Share spin to Fediverse followers (+ opt-in Mastodon cross-post) | **Shipped** | `FediScrobbleApi.kt:290-310`, `TurntableScreen.kt:950-1032` |
| Customizable home-screen widgets (multiple unique instances, album art + vinyl fallback, AppWidget/`RemoteViews`) | **Missing** | No `AppWidgetProvider`, configuration Activity, or `res/xml/*widget*` exists (`AndroidManifest.xml:34-86`). |
| Collage generator & share sheet (PNG grid: 3×3, 4×4, 5×5; albums/artists; captions; `FileProvider` share) | **Missing** | No bitmap collage generator or `FileProvider` configured in `AndroidManifest.xml`. |
| Weekly / monthly / yearly top-scrobbles digest notifications | **Missing** | No digest WorkManager job, notification channel, or report API client exists in `app/src/`. |
| Automation Broadcast Intents (Tasker / MacroDroid: pause/resume/private/love/skip/edit/sync) | **Missing** | No `<receiver>` declared in `AndroidManifest.xml:34-86`. |
| Themes (Nocturnal, Dark/OLED, Light, System, Material You dynamic color on Android 12+, optional blur/transparency on Android 12+) | **Missing** | `ui/theme/Theme.kt:66-157` hardcodes `FediDarkColorScheme` (`#0B0E13`); `MainActivity.kt:76-77` hardcodes `SystemBarStyle.dark`. |
| Network proxy support (HTTP / SOCKS5 + optional credentials + Coil image loader parity) | **Missing** | `FediScrobbleApi.kt:358-369` creates a static unproxied `OkHttpClient`; `AppContainer.kt:23-25` has no proxy builder or custom Coil `ImageLoader`. |
| Multi-service scrobbling (Last.fm, Libre.fm, teal.fm, ListenBrainz directly from Android) | **Deferred/Won't-Do** | **Rationale**: `README.md:3` scopes the app exclusively to FediScrobble nodes. Server-side FediScrobble already mirrors outbound to **teal.fm ATProto (`fm.teal.feed.play`)** and **ActivityPub (`Listen`)**, and exposes `/1/` and `/2.0/` APIs. Client-side multi-destination scrobbling would duplicate server-side ATProto sync, multiply secret storage and per-service partial-failure states in the offline queue, and compromise the lean single-account UX. Users who want multi-service Android scrobbling can point Pano Scrobbler at their FediScrobble `/1/` or `/2.0/` endpoint; if forwarding to Last.fm/ListenBrainz is ever desired, it belongs server-side as a FediScrobble mirror worker. |
| Discord Rich Presence | **Deferred/Won't-Do** | **Rationale**: Discord does not offer an official Android Rich Presence SDK or local IPC socket. Existing FOSS Android RPC implementations (e.g. Pano Scrobbler / Kizzy) operate by extracting a user's personal Discord account token (embedded WebView or pasted token) and speaking to Discord's private Gateway WebSocket (`wss://gateway.discord.gg`) as a self-bot. This **violates Discord's Terms of Service** (risking permanent account bans), requires storing raw user session tokens with high blast radius, and breaks whenever Discord rotates anti-abuse client fingerprints. Deferred permanently unless Discord publishes an official OAuth2 Mobile Rich Presence API. |

---

## 3. Room Schema Migrations, DataStore Keys, Permissions & Manifest

### 3.1 Room Database Version Map (`AppDatabase.kt`)

| Version | Source | Changes |
| :--- | :--- | :--- |
| **v1** | `main` (`1b81c02`) | `pending_scrobbles`, `cached_spins`, `player_rules` (`schemas/.../1.json`) |
| **v2** | PR #1 (+ PR #3) | `MIGRATION_1_2`: adds `index_pending_scrobbles_attempts_listenedAtEpochSec_id` on `pending_scrobbles(attempts, listenedAtEpochSec, id)` |
| **v3** | PR #2 (renumbered) | `MIGRATION_2_3`: adds `simple_tag_rules` + `regex_tag_rules` (`schemas/.../3.json`) |
| **v4** | **Android Wave 1** | `MIGRATION_3_4`: extends `pending_scrobbles`, `cached_spins`, `regex_tag_rules`; adds `blocklist_entries` and `local_scrobble_log` (`schemas/.../4.json`) |
| **v5** | **Android Wave 2** | `MIGRATION_4_5`: adds `widget_configs` (`schemas/.../5.json`) |

All migrations are **strictly additive** with **zero** `fallbackToDestructiveMigration()` calls. Every migration must export its schema JSON under `app/schemas/app.fediscrobble.android.data.local.AppDatabase/{N}.json` and be covered by `MigrationTestHelper` tests.

### 3.2 Wave 1 Room Migration: `MIGRATION_3_4` (Room v3 -> v4)

#### A. Additive Columns on Existing Tables

1. **`pending_scrobbles`** (forward rich metadata + media player name through offline queue):
   - `albumArtist TEXT` (nullable, default `NULL`)
   - `mediaPlayer TEXT` (nullable, default `NULL` — display name, e.g. `"Spotify"`, `"Symfonium"`, `"Shazam"`)
   - `recordingMbid TEXT` (nullable, default `NULL`)
   - `releaseMbid TEXT` (nullable, default `NULL`)
   - `trackMbid TEXT` (nullable, default `NULL`)
   - `artistMbidsJson TEXT` (nullable, default `NULL` — JSON `List<String>` of artist UUIDs)
   - `isrc TEXT` (nullable, default `NULL`)
   - `originUrl TEXT` (nullable, default `NULL`)

2. **`cached_spins`** (preserve player info & album artist for Info sheet & "Open in player"):
   - `albumArtist TEXT` (nullable, default `NULL`)
   - `mediaPlayer TEXT` (nullable, default `NULL`)
   - `sourcePackage TEXT` (nullable, default `NULL`)

3. **`regex_tag_rules`** (extend PR #2's table for cross-field named-group extraction & `albumArtist`):
   - `applyToAlbumArtist INTEGER NOT NULL DEFAULT 0`
   - `extractMode INTEGER NOT NULL DEFAULT 0` (when `1`, pattern uses named capture groups `(?<artist>...)`, `(?<track>...)`, `(?<album>...)`, `(?<albumArtist>...)` matched against the selected source field(s), overwriting captured target fields; also supports `stopOnMatch` semantics)
   - `extractSourceField TEXT NOT NULL DEFAULT 'track'` (`'track' | 'artist' | 'album' | 'combined'` where `'combined'` formats `"$artist — $track"`)
   - `remoteRuleId TEXT` (nullable, default `NULL` — links to server `edit_rules.id` when synced)

4. **`simple_tag_rules`** (optional server rule sync linkage):
   - `remoteRuleId TEXT` (nullable, default `NULL`)

#### B. New Table: `blocklist_entries`

```kotlin
@Entity(
    tableName = "blocklist_entries",
    indices = [
        Index(value = ["kind", "normalizedArtist", "normalizedTrack", "normalizedAlbum"], unique = true),
        Index(value = ["enabled"]),
    ],
)
data class BlocklistEntryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val kind: String, // "artist" | "track" | "album" | "album_artist" | "app"
    val artist: String = "",
    val track: String = "",
    val album: String = "",
    val packageName: String = "",
    val normalizedArtist: String = "",
    val normalizedTrack: String = "",
    val normalizedAlbum: String = "",
    val action: String = "skip_scrobble", // "skip_scrobble" | "skip_track" | "mute_playback"
    val enabled: Boolean = true,
    val createdAtMs: Long = System.currentTimeMillis(),
)
```

*(Note: For `kind = "app"`, `normalizedArtist` stores `packageName.lowercase()` so the unique index covers all 5 kinds cleanly. For `kind = "artist"` / `"album_artist"`, `normalizedTrack = ""` and `normalizedAlbum = ""`.)*

#### C. New Table: `local_scrobble_log`

Append-only local scrobble ledger written on every `TrackerEffect.CommitScrobble` (including music recognition scrobbles) when `localLogEnabled == true`. Never pruned by `ScrobbleSyncWorker`.

```kotlin
@Entity(
    tableName = "local_scrobble_log",
    indices = [
        Index(value = ["listenedAtEpochSec"]),
        Index(value = ["normalizedArtist", "normalizedTrack"]),
    ],
)
data class LocalScrobbleLogEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val listenedAtEpochSec: Long,
    val artist: String,
    val track: String,
    val album: String,
    val albumArtist: String = "",
    val normalizedArtist: String,
    val normalizedTrack: String,
    val durationMs: Long? = null,
    val sourcePackage: String,
    val mediaPlayer: String,
    val visibility: String,
    val recordingMbid: String? = null,
    val releaseMbid: String? = null,
    val trackMbid: String? = null,
    val artistMbidsJson: String? = null,
    val isrc: String? = null,
    val originUrl: String? = null,
    val createdAtMs: Long = System.currentTimeMillis(),
)
```

#### D. Exact `MIGRATION_3_4` SQL

```sql
ALTER TABLE `pending_scrobbles` ADD COLUMN `albumArtist` TEXT;
ALTER TABLE `pending_scrobbles` ADD COLUMN `mediaPlayer` TEXT;
ALTER TABLE `pending_scrobbles` ADD COLUMN `recordingMbid` TEXT;
ALTER TABLE `pending_scrobbles` ADD COLUMN `releaseMbid` TEXT;
ALTER TABLE `pending_scrobbles` ADD COLUMN `trackMbid` TEXT;
ALTER TABLE `pending_scrobbles` ADD COLUMN `artistMbidsJson` TEXT;
ALTER TABLE `pending_scrobbles` ADD COLUMN `isrc` TEXT;
ALTER TABLE `pending_scrobbles` ADD COLUMN `originUrl` TEXT;

ALTER TABLE `cached_spins` ADD COLUMN `albumArtist` TEXT;
ALTER TABLE `cached_spins` ADD COLUMN `mediaPlayer` TEXT;
ALTER TABLE `cached_spins` ADD COLUMN `sourcePackage` TEXT;

ALTER TABLE `regex_tag_rules` ADD COLUMN `applyToAlbumArtist` INTEGER NOT NULL DEFAULT 0;
ALTER TABLE `regex_tag_rules` ADD COLUMN `extractMode` INTEGER NOT NULL DEFAULT 0;
ALTER TABLE `regex_tag_rules` ADD COLUMN `extractSourceField` TEXT NOT NULL DEFAULT 'track';
ALTER TABLE `regex_tag_rules` ADD COLUMN `remoteRuleId` TEXT;

ALTER TABLE `simple_tag_rules` ADD COLUMN `remoteRuleId` TEXT;

CREATE TABLE IF NOT EXISTS `blocklist_entries` (
    `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
    `kind` TEXT NOT NULL,
    `artist` TEXT NOT NULL,
    `track` TEXT NOT NULL,
    `album` TEXT NOT NULL,
    `packageName` TEXT NOT NULL,
    `normalizedArtist` TEXT NOT NULL,
    `normalizedTrack` TEXT NOT NULL,
    `normalizedAlbum` TEXT NOT NULL,
    `action` TEXT NOT NULL,
    `enabled` INTEGER NOT NULL,
    `createdAtMs` INTEGER NOT NULL
);
CREATE UNIQUE INDEX IF NOT EXISTS `index_blocklist_entries_kind_normalizedArtist_normalizedTrack_normalizedAlbum`
    ON `blocklist_entries` (`kind`, `normalizedArtist`, `normalizedTrack`, `normalizedAlbum`);
CREATE INDEX IF NOT EXISTS `index_blocklist_entries_enabled`
    ON `blocklist_entries` (`enabled`);

CREATE TABLE IF NOT EXISTS `local_scrobble_log` (
    `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
    `listenedAtEpochSec` INTEGER NOT NULL,
    `artist` TEXT NOT NULL,
    `track` TEXT NOT NULL,
    `album` TEXT NOT NULL,
    `albumArtist` TEXT NOT NULL,
    `normalizedArtist` TEXT NOT NULL,
    `normalizedTrack` TEXT NOT NULL,
    `durationMs` INTEGER,
    `sourcePackage` TEXT NOT NULL,
    `mediaPlayer` TEXT NOT NULL,
    `visibility` TEXT NOT NULL,
    `recordingMbid` TEXT,
    `releaseMbid` TEXT,
    `trackMbid` TEXT,
    `artistMbidsJson` TEXT,
    `isrc` TEXT,
    `originUrl` TEXT,
    `createdAtMs` INTEGER NOT NULL
);
CREATE INDEX IF NOT EXISTS `index_local_scrobble_log_listenedAtEpochSec`
    ON `local_scrobble_log` (`listenedAtEpochSec`);
CREATE INDEX IF NOT EXISTS `index_local_scrobble_log_normalizedArtist_normalizedTrack`
    ON `local_scrobble_log` (`normalizedArtist`, `normalizedTrack`);
```

### 3.3 Wave 2 Room Migration: `MIGRATION_4_5` (Room v4 -> v5)

Adds `widget_configs` so users can place multiple independent home-screen widgets with distinct modes, periods, opacity, and art toggles:

```kotlin
@Entity(tableName = "widget_configs")
data class WidgetConfigEntity(
    @PrimaryKey val appWidgetId: Int,
    val mode: String = "now_playing_recent", // "now_playing_recent" | "top_artists" | "top_albums" | "top_tracks"
    val period: String = "7d", // "7d" | "30d" | "90d" | "180d" | "1y" | "all"
    val showAlbumArt: Boolean = true,
    val showPlayCounts: Boolean = true,
    val bgOpacityPercent: Int = 92, // 0..100
    val themeOverride: String = "follow_app", // "follow_app" | "nocturnal" | "dark" | "light" | "dynamic"
    val updatedAtMs: Long = System.currentTimeMillis(),
)
```

```sql
CREATE TABLE IF NOT EXISTS `widget_configs` (
    `appWidgetId` INTEGER NOT NULL,
    `mode` TEXT NOT NULL,
    `period` TEXT NOT NULL,
    `showAlbumArt` INTEGER NOT NULL,
    `showPlayCounts` INTEGER NOT NULL,
    `bgOpacityPercent` INTEGER NOT NULL,
    `themeOverride` TEXT NOT NULL,
    `updatedAtMs` INTEGER NOT NULL,
    PRIMARY KEY(`appWidgetId`)
);
```

### 3.4 DataStore Preferences Keys (`SettingsRepository.kt` & `SecureTokenStore.kt`)

#### Plaintext Non-Secret Preferences (`fediscrobble_settings` DataStore)

| Wave | Key Name | Type | Default | In-App Control / Revoke Path |
| :--- | :--- | :--- | :--- | :--- |
| W1 | `show_ongoing_notification` | `Boolean` | `false` | Settings -> Notifications switch (also prompts `POST_NOTIFICATIONS` on API 33+; toggling off immediately cancels notification ID `1001`) |
| W1 | `notification_show_block_action` | `Boolean` | `false` | Settings -> Notifications: swap 3rd notification button between `Cancel` (default) and `Block` (respects Android's 3-action display cap) |
| W1 | `recognition_scrobbling_enabled` | `Boolean` | `false` | Settings -> Music recognition master switch |
| W1 | `recognition_enabled_packages` | `StringSet` | `emptySet()` | Settings -> Music recognition per-app switches (`com.shazam.android`, `com.shazam.encore.android`, `com.mrsep.musicrecognizer`, `com.kieronquinn.app.ambientmusicmod`, `com.google.android.as`) |
| W1 | `recognition_cooldown_minutes` | `Int` | `30` | Settings -> Music recognition dedup window (5..120 min) |
| W1 | `sync_player_rating_to_love` | `Boolean` | `false` | Settings -> Scrobbling switch (`userRating` -> love) |
| W1 | `sync_player_unlove` | `Boolean` | `false` | Settings -> Scrobbling sub-switch (only active when `sync_player_rating_to_love` is on) |
| W1 | `blocklist_default_action` | `String` | `"skip_scrobble"` | Settings -> Blocklist default action (`skip_scrobble` / `skip_track` / `mute_playback`) |
| W1 | `local_log_enabled` | `Boolean` | `false` | Settings -> Local log & backup switch + "Clear local log" confirmation |
| W2 | `theme_mode` | `String` | `"nocturnal"` | Settings -> Appearance radio (`nocturnal` / `dark` / `light` / `system`) |
| W2 | `dynamic_color_enabled` | `Boolean` | `false` | Settings -> Appearance switch (API 31+ only; hidden on API 26–30) |
| W2 | `surface_blur_enabled` | `Boolean` | `false` | Settings -> Appearance switch (API 31+ only; auto-disabled under reduced motion) |
| W2 | `digest_weekly_enabled` | `Boolean` | `false` | Settings -> Digest notifications switch |
| W2 | `digest_monthly_enabled` | `Boolean` | `false` | Settings -> Digest notifications switch |
| W2 | `digest_yearly_enabled` | `Boolean` | `false` | Settings -> Digest notifications switch |
| W2 | `digest_last_weekly_ref` | `String` | `""` | Internal dedup key (e.g. `2026-W52`) |
| W2 | `digest_last_monthly_ref` | `String` | `""` | Internal dedup key (e.g. `2026-12`) |
| W2 | `digest_last_yearly_ref` | `String` | `""` | Internal dedup key (e.g. `2026`) |
| W2 | `automation_intents_enabled` | `Boolean` | `false` | Settings -> Automation (Tasker / MacroDroid) master switch |
| W2 | `automation_require_secret` | `Boolean` | `false` | Settings -> Automation optional shared-secret guard toggle + Copy/Rotate/Revoke |
| W2 | `proxy_type` | `String` | `"none"` | Settings -> Network proxy (`none` / `http` / `socks`) |
| W2 | `proxy_host` | `String` | `""` | Settings -> Network proxy host (trimmed, validated) |
| W2 | `proxy_port` | `Int` | `0` | Settings -> Network proxy port (`1..65535`) |

#### Encrypted Secrets (`fediscrobble_secure_token` AES-256-GCM AndroidKeyStore in `SecureTokenStore.kt`)

Secrets are **never** written to `fediscrobble_settings` DataStore and **never** included in JSON backup exports:
- Existing: `encrypted_token_v1` (FediScrobble mobile / ListenBrainz token)
- Wave 2: `encrypted_proxy_username_v1`, `encrypted_proxy_password_v1` (proxy credentials, cleared immediately when `proxy_type` resets to `"none"` or user taps "Clear credentials")
- Wave 2: `encrypted_automation_secret_v1` (optional 32-char random hex secret for Tasker/MacroDroid `extra_secret`, cleared when user revokes)

### 3.5 Android Permissions, Services, Receivers, Providers & Manifest Changes

#### Permissions (`AndroidManifest.xml`)
- Existing: `android.permission.INTERNET`, `android.permission.ACCESS_NETWORK_STATE`
- **Wave 1**: `<uses-permission android:name="android.permission.POST_NOTIFICATIONS" />` (runtime-requested on Android 13+ API 33+ only when user enables Ongoing Notification or Digest Notifications; never requested during onboarding unconditionally).
- **Zero storage permissions**: CSV/JSONL export and JSON settings backup/restore use Android Storage Access Framework (`ActivityResultContracts.CreateDocument` / `OpenDocument`), which works across API 26–35 with zero `READ/WRITE_EXTERNAL_STORAGE` permissions.
- **Zero foreground-service permission needed**: `FediScrobbleNotificationListener` is system-bound via `BIND_NOTIFICATION_LISTENER_SERVICE`; posting an ongoing `IMPORTANCE_LOW` status notification does not require `FOREGROUND_SERVICE` or `FOREGROUND_SERVICE_MEDIA_PLAYBACK`.
- **No `MODIFY_AUDIO_SETTINGS` required**: `AudioManager.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_MUTE / ADJUST_UNMUTE, 0)` works on API 26+ without dangerous permissions (always wrapped in `runCatching` with graceful fallback to `skip_scrobble` if an OEM restricts it).

#### `<queries>` Additions (`AndroidManifest.xml`)
- **Wave 1**: Add recognition apps & popular FOSS players for package visibility on Android 11+:
  - `com.shazam.android`, `com.shazam.encore.android`
  - `com.mrsep.musicrecognizer` (Audile)
  - `com.kieronquinn.app.ambientmusicmod` (Ambient Music Mod)
  - `com.google.android.as` (Pixel Now Playing notification source)
- **Wave 2**: Add `<intent><action android:name="android.media.action.MEDIA_PLAY_FROM_SEARCH" /></intent>` so "Open in player" can resolve installed music apps cleanly.

#### Notification Channels (`NotificationChannels.kt`, created in `FediScrobbleApplication.onCreate()`)
1. `scrobble_ongoing` (`IMPORTANCE_LOW`, sound off, badge off): Interactive now-playing scrobble status notification (notification ID `1001`).
2. `scrobble_digests` (`IMPORTANCE_DEFAULT`, badge on): Weekly / Monthly / Yearly top-scrobbles digest notifications (IDs `2001`, `2002`, `2003`).

#### Manifest Components Added

1. **Wave 1 — `OngoingNotificationActionReceiver`** (`android:exported="false"` — internal `PendingIntent` actions only):
   - Handles `app.fediscrobble.android.internal.NOTIF_LOVE`, `NOTIF_CANCEL`, `NOTIF_BLOCK_ARTIST`, `NOTIF_BLOCK_TRACK`.
   - Edit action opens `MainActivity` with `PendingIntent.getActivity` + extra `extra_open_active_edit = true` (and `FLAG_IMMUTABLE | FLAG_UPDATE_CURRENT`).
2. **Wave 2 — `FileProvider`** (`androidx.core.content.FileProvider`, `android:authorities="${applicationId}.fileprovider"`, `android:exported="false"`, `android:grantUriPermissions="true"`):
   - Points to `res/xml/file_paths.xml` exposing `<cache-path name="collages" path="collages/" />` for sharing generated PNG collages via `Intent.ACTION_SEND`.
3. **Wave 2 — `FediScrobbleWidgetProvider`** (`AppWidgetProvider`, `android:exported="true"`):
   - Intent filter `android.appwidget.action.APPWIDGET_UPDATE` + internal refresh action `app.fediscrobble.android.internal.WIDGET_REFRESH`.
   - Metadata `android.appwidget.provider` -> `@xml/fediscrobble_widget_info` (resizable horizontal+vertical, `updatePeriodMillis="1800000"` [30 min], `configure="app.fediscrobble.android.ui.widget.WidgetConfigActivity"`, `widgetFeatures="reconfigurable"` on API 28+).
4. **Wave 2 — `WidgetConfigActivity`** (`ComponentActivity`, `android:exported="true"`):
   - Intent filter `android.appwidget.action.APPWIDGET_CONFIGURE` for per-instance widget customization.
5. **Wave 2 — `AutomationIntentReceiver`** (`BroadcastReceiver`, `android:exported="true"`):
   - Intent filter actions (all under `app.fediscrobble.android.action.*`):
     - `PAUSE`, `RESUME`, `TOGGLE_PAUSE`, `PRIVATE_ON`, `PRIVATE_OFF`, `LOVE_CURRENT`, `UNLOVE_CURRENT`, `SKIP_CURRENT`, `EDIT_CURRENT`, `SYNC_NOW`.
   - Hard-gated at top of `onReceive()`: drops immediately if `automation_intents_enabled == false`, validates `extra_secret` via `MessageDigest.isEqual` when `automation_require_secret == true`, and uses `goAsync()` for coroutine work.

#### ProGuard / R8 Rules (`app/proguard-rules.pro`)
Extend `app/proguard-rules.pro` to retain `@Serializable` backup & codec DTOs under `app.fediscrobble.android.data.backup.**` and `app.fediscrobble.android.scrobble.**` (including `$$serializer` classes) so signed release builds (`isMinifyEnabled = true`) do not strip serialization metadata.

---

## 4. Exact Backend Endpoints Consumed (from `PARITY-WEB-SPEC.md`) & Flagged Gaps

### 4.1 Endpoint Consumption Map

| Android Feature | Wave | HTTP Method & Path | Backend Availability | Auth & Fallback |
| :--- | :--- | :--- | :--- | :--- |
| Server discovery & capability detection | Shipped / W1 / W2 | `GET /.well-known/fediscrobble` | Shipped (extended Web W1/W2) | Public |
| Submit single / import / playing_now with `media_player`, `recording_mbid`, `release_mbid`, `artist_mbids`, `track_mbid`, `isrc`, `origin_url` | W1 | `POST /1/submit-listens` | Shipped; Web W2 persists new `additional_info` fields | `Authorization: Token <token>`. Older servers ignore unknown `additional_info` keys safely. |
| Post-scrobble edit + optional MBIDs & remember rule | PR #2 / W1 | `PATCH /api/v1/mobile/scrobbles/[id]` | Web PR #38 (extended Web W2) | `Authorization: Token <token>`. On `404`, surface clear server-upgrade hint while preserving local rule. |
| Sync player `userRating` -> love / unlove & notification Love button | W1 | `POST /1/feedback/recording-feedback` | Shipped | `Authorization: Token <token>` |
| Optional server edit-rule sync | W1 (opt-in) / W2 | `GET / POST /api/v1/mobile/edit-rules`, `PATCH / DELETE /api/v1/mobile/edit-rules/[id]` | Web W2 | `Authorization: Token <token>`. Gracefully local-only when server returns `404`. |
| Entity info sheet (Track / Album / Artist / Album-Artist) | W2 | `GET /api/v1/entities/artist/[artist]`, `/album/[artist]/[album]`, `/track/[artist]/[track]` | Web W1 | Optional `Authorization: Token <token>` (returns `viewer_plays`, `viewer_loved`, `viewer_tags` when authenticated) |
| Personal tags (view / add / remove on entity + user tag cloud) | W2 | `GET / POST / DELETE /api/v1/mobile/tags`, `GET /api/v1/actors/[handle]/tags?limit=50`, `GET /api/v1/tags/[tag]` | Web W2 | `Authorization: Token <token>` |
| Scrobble history pagination & date/month/year jump | W2 | `GET /1/user/[username]/listens?count=50&max_ts=&min_ts=` + `GET /api/v1/actors/[handle]/activity?period=all` (`calendar_months`) | `/1/user/.../listens` Shipped; `activity` Web W2 | `Authorization: Token <token>` (see Gap #1 below for artwork/loved enrichment) |
| Search (songs, artists, albums, tags, actors) | W2 | `GET /api/v1/search?q=&type=all&scope=me\|global&limit=15` | Web W1 (`tags` populated Web W2) | `Authorization: Token <token>` (required for `scope=me`) |
| Random track / album / artist / loved picker | W2 | `GET /api/v1/mobile/random?type=track\|album\|artist\|loved&period=&tag=` | Web W2 | `Authorization: Token <token>` |
| Charts with period-over-period rank deltas + Collage data source | W2 | `GET /api/v1/actors/[handle]/charts?category=artists\|albums\|tracks&period=&page=&limit=&include_deltas=1` | Web W2 | `Authorization: Token <token>` |
| Scrobble count graphs (timeline, hour-of-day, day-of-week, discovery) | W2 | `GET /api/v1/actors/[handle]/activity?period=&tz_offset=` | Web W2 | `Authorization: Token <token>` |
| Following / friends live listening room & stats + taste compare | W2 | `GET /api/v1/mobile/friends`, `GET /api/v1/taste/compare`, `GET /api/v1/actors/[handle]/neighbors` | `compare` Shipped; `friends` & `neighbors` Web W2 | `Authorization: Token <token>` |
| Weekly / Monthly / Yearly digest notifications | W2 | `GET /api/v1/actors/[handle]/report?period=week\|month\|year&ref=` | Web W2 | `Authorization: Token <token>` |
| Track obsession toggle (optional from Info sheet) | W2 | `GET / PUT / DELETE /api/v1/mobile/obsession` | Web W2 | `Authorization: Token <token>` |

### 4.2 Flagged Backend Gaps for the Orchestrator (Empirical Findings)

Three minor gaps were identified when verifying `PARITY-WEB-SPEC.md` against the actual FediScrobble web source (`/home/jason/projects/fediscrobble`):

1. **Gap #1 — Paginated Mobile History lacks `cover_url`, `loved`, and `visibility`**:
   - *Evidence*: `src/routes/api/v1/mobile/home/+server.ts:14-15` caps at `limit=50` with no `max_ts`/`min_ts` cursor. `src/lib/server/listenbrainz.ts:284-331` (`GET /1/user/[username]/listens`) supports `max_ts`/`min_ts` pagination, **but omits `cover_url`, `loved`, and `visibility`**.
   - *Recommendation*: Add `GET /api/v1/mobile/listens?limit=30&max_ts=&min_ts=&q=` (returning `{ items: MobileRecentSpinDto[], latest_listen_ts, oldest_listen_ts }`, `PRIVATE_NO_STORE`) in Web Wave 2.
   - *Android resilience*: Android Wave 2 calls `GET /api/v1/mobile/listens` first and falls back cleanly on `404` to `GET /1/user/[username]/listens`.
2. **Gap #2 — `GET /api/export` accepts cookie auth only**:
   - *Evidence*: `src/routes/api/export/+server.ts:6` checks `if (!locals.user) error(401)` and rejects `Authorization: Token <token>`.
   - *Impact*: Local on-device CSV/JSONL logging & export works 100% offline from Room `local_scrobble_log`. If full server-archive download inside Android Settings is desired, either add `GET /api/v1/mobile/export?format=csv|jsonl|listenbrainz` (`requireMobileAuth`, `PRIVATE_NO_STORE`) in Web Wave 2 or keep server archive export as a Custom Tab link to `${serverOrigin}/settings` (the Android spec uses local SAF export as primary + Custom Tab link for server archive unless the mobile endpoint is present).
3. **Gap #3 — `POST /1/submit-listens` `track_mbid` field persistence**:
   - *Evidence*: `PARITY-WEB-SPEC.md` §3.2 adds `scrobbles.trackMbId`, while §4.2E line 602 lists `artist_mbids`, `isrc`, `origin_url`, `media_player` on `POST /1/submit-listens` without explicitly naming `track_mbid`.
   - *Recommendation*: Ensure Web Wave 2 also reads `additional_info.track_mbid` in `src/routes/1/submit-listens/+server.ts` and persists it to `scrobbles.trackMbId`.
4. *(Non-gap note on Collages)*: `GET /api/v1/actors/[handle]/collage.png` already exists (`src/routes/api/v1/actors/[handle]/collage.png/+server.ts:9-58`) but hardcodes `includeFollowersOnly: false` and albums-only. Android Wave 2 renders collages **natively on-device** with `Canvas` + `Bitmap` from `GET /api/v1/actors/[handle]/charts` (supporting `followers`-only accounts, albums & artists, 3×3/4×4/5×5, optional captions/counts, and procedural vinyl sleeve fallback), so no backend collage change is needed.

---

## 5. Phased Wave Split, Exact File Ownership & Unit-Test Plan

> **Kanban Serialization Rule**: Because all Android cards operate in `workspace_kind="dir"` at `/home/jason/projects/fediscrobble-android`, execute **PR #1/#3/#2 consolidation -> Android Wave 1 -> Android Wave 2** strictly sequentially (`parents=[prior_id]`). Do not run two same-repo `coder` cards concurrently in the shared `dir` workspace.
> **Design Dependency**: **Android Wave 2** UI surfaces should consume `/home/jason/projects/fediscrobble/docs/creative/DIRECTION-parity.md` (produced by `t_11e35120`) for final bottom-bar IA, notification action ordering, widget layout, and Light/Dark/Nocturnal/Material You color tokens.

### 5.1 Android Wave 1: Scrobbling Power-User Core

**Scope**:
1. **Interactive Ongoing Notification**: `NotificationChannels` + `OngoingNotificationManager` + `OngoingNotificationActionReceiver` (`IMPORTANCE_LOW`, `setOngoing(true)` while active, artwork/track/artist/app/progress status, Love/Unlove, Edit deep-link into `MainActivity` -> `FixTagDialog`, Cancel/Skip, configurable Block action, runtime `POST_NOTIFICATIONS` request on API 33+, in-app disable toggle that cancels immediately).
2. **Regex Metadata Extraction & Edit Rules Enhancements** (building on PR #2): Extend `RegexTagRuleEntity` & `TagRuleEngine` with `extractMode` (named groups `(?<artist>...)`, `(?<track>...)`, `(?<album>...)`, `(?<albumArtist>...)`), `albumArtist` support, starter preset gallery ("Strip Remastered/Deluxe", "Extract first artist", "Split `Artist - Track` title"), and optional server rule pull/push when `GET /api/v1/mobile/edit-rules` is available.
3. **Blocklists (Artists, Tracks, Albums, Album-Artists, Apps) with Auto-Skip / Auto-Mute**: `BlocklistEngine` + `BlocklistScreen` + `PlaybackMuteGuard` (supports `skip_scrobble`, `skip_track` via `MediaController.transportControls.skipToNext()`, and `mute_playback` via `AudioManager.adjustStreamVolume(STREAM_MUSIC, ADJUST_MUTE, 0)` with ironclad auto-unmute on track change, session stop, listener disconnect, or feature disable).
4. **Music Recognition App Scrobbling**: `RecognitionNotificationParser` invoked from `FediScrobbleNotificationListener.onNotificationPosted(sbn)` supporting **Shazam** (`com.shazam.android`, `com.shazam.encore.android`), **Audile** (`com.mrsep.musicrecognizer`), **Ambient Music Mod** (`com.kieronquinn.app.ambientmusicmod`), and best-effort **Pixel Now Playing** (`com.google.android.as`, UI explicitly states lockscreen-only history requires root/Xposed and is unsupported). Includes per-app toggles, configurable cooldown dedup (default 30 min), and immediate scrobble commit (bypassing 30s playback timer).
5. **Media Player `userRating` Sync -> Love**: Read `MediaMetadata.METADATA_KEY_USER_RATING` (`RATING_HEART`, `RATING_THUMB_UP_DOWN`, 3/4/5-star >=4, percentage >=80%) in `FediScrobbleNotificationListener`; opt-in `syncPlayerRatingToLove` (and optional `syncPlayerUnlove`) debounced per track identity calling `/1/feedback/recording-feedback`.
6. **MusicBrainz IDs, `albumArtist` & `media_player` Forwarding**: Extract `METADATA_KEY_ALBUM_ARTIST` and known player bundle extras (`recording_mbid`/`musicbrainz_recording_id`, `release_mbid`/`musicbrainz_release_id`, `track_mbid`/`musicbrainz_track_id`, `artist_mbids`/`musicbrainz_artist_id`, `isrc`, `origin_url`) with strict UUID/ISRC/HTTPS sanitization; persist in `PendingScrobbleEntity` and forward in `AdditionalInfoDto` (`media_player` = resolved app label, MBIDs, ISRC) on `playing_now`, `single`, and `import`.
7. **Local CSV / JSONL Scrobble Logging & Export**: Append committed scrobbles to `local_scrobble_log` when `localLogEnabled == true`; export via SAF `CreateDocument` using `LocalLogExporter` (RFC 4180 CSV with spreadsheet formula-injection neutralization `=`, `+`, `-`, `@`, `\t`, `\r` prefixed by `'`, and ListenBrainz-compatible NDJSON `.jsonl`) + "Clear local log" action.
8. **Full JSON Backup / Restore (Settings + Rules + Blocklists + Players)**: `AppBackupCodec` (`version = 1` schema) exporting/importing non-secret `AppSettings`, `player_rules`, `simple_tag_rules`, `regex_tag_rules`, and `blocklist_entries` via SAF `CreateDocument`/`OpenDocument` with schema validation, ReDoS validation on imported regexes, merge-or-replace choice, and guaranteed exclusion of auth tokens / encrypted secrets.

**Owned Files (Android Wave 1)**:
- **Manifest & Build**:
  - `app/src/main/AndroidManifest.xml` (MODIFIED: `POST_NOTIFICATIONS`, recognition `<queries>`, `OngoingNotificationActionReceiver`)
  - `app/proguard-rules.pro` (MODIFIED: keep `data.backup.**` and `scrobble.**` serializers)
  - `app/src/main/res/values/strings.xml` (MODIFIED: notification channel/action strings)
- **Database & Data**:
  - `app/src/main/java/app/fediscrobble/android/data/local/Entities.kt` (MODIFIED: Wave 1 columns + `BlocklistEntryEntity`, `LocalScrobbleLogEntity`)
  - `app/src/main/java/app/fediscrobble/android/data/local/Daos.kt` (MODIFIED: `BlocklistDao`, `LocalScrobbleLogDao`, updated `PendingScrobbleDao`/`CachedSpinDao`)
  - `app/src/main/java/app/fediscrobble/android/data/local/AppDatabase.kt` (MODIFIED: `version = 4`, `MIGRATION_3_4`)
  - `app/schemas/app.fediscrobble.android.data.local.AppDatabase/4.json` (NEW, KSP-exported)
  - `app/src/main/java/app/fediscrobble/android/data/SettingsRepository.kt` (MODIFIED: Wave 1 DataStore keys)
  - `app/src/main/java/app/fediscrobble/android/data/remote/Models.kt` (MODIFIED: `AdditionalInfoDto` MBID/ISRC/`media_player`, edit-rule DTOs)
  - `app/src/main/java/app/fediscrobble/android/data/remote/FediScrobbleApi.kt` (MODIFIED: forward MBID/ISRC/`media_player` in `submitNowPlaying`/`submitSingleScrobble`/`submitImportBatch`; optional edit-rule sync methods)
  - `app/src/main/java/app/fediscrobble/android/data/backup/AppBackupCodec.kt` (NEW: full JSON settings/rules/blocklist/player import/export)
  - `app/src/main/java/app/fediscrobble/android/data/backup/LocalLogExporter.kt` (NEW: streaming RFC 4180 formula-safe CSV & NDJSON JSONL exporter)
- **Scrobbling Pipeline**:
  - `app/src/main/java/app/fediscrobble/android/scrobble/MetadataExtrasExtractor.kt` (NEW: extract `albumArtist`, `userRating` -> boolean, MBIDs, ISRC, `originUrl` with UUID/ISRC validation)
  - `app/src/main/java/app/fediscrobble/android/scrobble/BlocklistEngine.kt` (NEW: match artist/track/album/albumArtist/app + resolve action)
  - `app/src/main/java/app/fediscrobble/android/scrobble/PlaybackMuteGuard.kt` (NEW: safe `STREAM_MUSIC` mute/auto-unmute state machine)
  - `app/src/main/java/app/fediscrobble/android/scrobble/RecognitionNotificationParser.kt` (NEW: Shazam, Audile, Ambient Music Mod, best-effort Pixel Now Playing parser + cooldown dedup)
  - `app/src/main/java/app/fediscrobble/android/scrobble/NotificationChannels.kt` (NEW)
  - `app/src/main/java/app/fediscrobble/android/scrobble/OngoingNotificationManager.kt` (NEW)
  - `app/src/main/java/app/fediscrobble/android/scrobble/OngoingNotificationActionReceiver.kt` (NEW)
  - `app/src/main/java/app/fediscrobble/android/scrobble/TagRuleEngine.kt` (MODIFIED from PR #2: add `extractMode`, `albumArtist`, starter presets)
  - `app/src/main/java/app/fediscrobble/android/scrobble/ScrobbleTracker.kt` (MODIFIED: carry `albumArtist`, MBIDs, ISRC, `mediaPlayer`, blocklist verdict, trigger notification updates)
  - `app/src/main/java/app/fediscrobble/android/scrobble/FediScrobbleNotificationListener.kt` (MODIFIED: wire `onNotificationPosted` recognition parser, `MetadataExtrasExtractor`, `userRating` sync, `BlocklistEngine`, `PlaybackMuteGuard`, `OngoingNotificationManager`, `local_scrobble_log` append)
  - `app/src/main/java/app/fediscrobble/android/scrobble/ScrobbleSyncWorker.kt` (MODIFIED: forward MBIDs/ISRC/`mediaPlayer` from `PendingScrobbleEntity`)
- **App & UI**:
  - `app/src/main/java/app/fediscrobble/android/FediScrobbleApplication.kt` (MODIFIED: create notification channels on startup)
  - `app/src/main/java/app/fediscrobble/android/AppContainer.kt` (MODIFIED: expose `OngoingNotificationManager`, `PlaybackMuteGuard`)
  - `app/src/main/java/app/fediscrobble/android/MainActivity.kt` (MODIFIED: handle `extra_open_active_edit` deep-link intent, route to `BlocklistScreen` and `LocalLogBackupScreen`)
  - `app/src/main/java/app/fediscrobble/android/ui/MainViewModel.kt` (MODIFIED: Wave 1 state flows & actions)
  - `app/src/main/java/app/fediscrobble/android/ui/screens/BlocklistScreen.kt` (NEW)
  - `app/src/main/java/app/fediscrobble/android/ui/screens/LocalLogBackupScreen.kt` (NEW: local log viewer/clear + CSV/JSONL export + full JSON backup/restore)
  - `app/src/main/java/app/fediscrobble/android/ui/screens/TagRulesScreen.kt` (MODIFIED from PR #2: add `extractMode`, `albumArtist`, starter presets)
  - `app/src/main/java/app/fediscrobble/android/ui/screens/SettingsScreen.kt` (MODIFIED: Wave 1 toggles & subscreen entries)
  - `app/src/main/java/app/fediscrobble/android/ui/screens/TurntableScreen.kt` (MODIFIED: add "Block artist/track" to Now Playing & SpinRowCard menus, support external edit trigger)
- **Unit & Robolectric Tests (Wave 1)**:
  - `app/src/test/java/app/fediscrobble/android/Migration3To4Test.kt` (NEW: `MigrationTestHelper` v3 -> v4 preserving all prior rows + verifying new tables/indexes)
  - `app/src/test/java/app/fediscrobble/android/BlocklistEngineTest.kt` (NEW: artist/track/album/albumArtist/app matching, mute/auto-unmute lifecycle on track change & disconnect)
  - `app/src/test/java/app/fediscrobble/android/RecognitionNotificationParserTest.kt` (NEW: Shazam, Audile, Ambient Music Mod, Pixel Now Playing fixtures + 30m cooldown dedup + non-music notification rejection)
  - `app/src/test/java/app/fediscrobble/android/MetadataExtrasExtractorTest.kt` (NEW: `userRating` heart/thumb/star/percent mapping, MBID/ISRC extraction & invalid-UUID rejection)
  - `app/src/test/java/app/fediscrobble/android/LocalLogAndBackupTest.kt` (NEW: RFC 4180 CSV formula-injection neutralization, JSONL round-trip, full JSON backup round-trip confirming zero token leakage and ReDoS rejection)
  - `app/src/test/java/app/fediscrobble/android/OngoingNotificationTest.kt` (NEW: Robolectric notification content, action intents, and cancel-on-disable verification)
  - Updates to `TagRuleEngineTest.kt`, `ScrobbleTrackerTest.kt`, `FediScrobbleApiTest.kt`.

**Wave 1 Acceptance Criteria**:
1. Enabling ongoing notification displays live track/artist/player/scrobble progress with working Love, Edit, Cancel, and configurable Block actions; disabling immediately dismisses the notification.
2. Regex `extractMode` extracts named capture groups across fields, starter presets apply cleanly, and ReDoS/malformed patterns are rejected at save time and bounded by 50ms timeout at runtime.
3. Blocklisting an artist, track, album, album-artist, or app executes `skip_scrobble`, `skip_track`, or `mute_playback`; `mute_playback` guarantees automatic unmute when the track changes, playback stops, listener disconnects, or the setting is disabled.
4. Shazam, Audile, Ambient Music Mod, and best-effort Pixel Now Playing notifications parse into deduplicated immediate scrobbles when opted in; Pixel Now Playing UI clearly documents the non-root notification-only limitation.
5. Player `userRating` heart/thumbs-up syncs love feedback when opted in; MBIDs, ISRC, `albumArtist`, and `media_player` forward in `POST /1/submit-listens` (single, playing_now, import).
6. Local log appends committed scrobbles when enabled and exports formula-safe CSV and ListenBrainz JSONL via SAF; full JSON backup/restore round-trips settings, rules, blocklists, and player rules while excluding all secrets.

**Wave 1 Required `REDCHECK`s**:
- **Zero secret leakage**: Assert exported backup JSON never contains `token`, `encrypted_token`, `verifier`, or any substring of the stored token.
- **CSV formula injection**: Assert artist/track/album beginning with `=`, `+`, `-`, `@`, `\t`, `\r` is neutralized with leading `'` in `LocalLogExporter`.
- **Mute safety**: Assert `PlaybackMuteGuard` restores unmuted state on track change, null session, `onListenerDisconnected()`, and error paths.
- **Strict UUID/ISRC/URL validation**: Assert malformed MBIDs or non-`https://` `originUrl` extras from untrusted media apps are dropped before submission.
- **Compile & accessibility**: `-Werror` zero warnings; all new interactive rows/buttons >= `48.dp` touch target; `Icons.AutoMirrored.Rounded.*` used for directional icons.

---

### 5.2 Android Wave 2: Discovery, Library, Charts, Social, Widgets, Digests, Automation, Themes & Proxy

**Prerequisites**: Android Wave 1 merged, `DIRECTION-parity.md` (`t_11e35120`) finalized, and FediScrobble Web Wave 1 + Wave 2 deployed on target server (with graceful `404` degradation on older nodes).

**Proposed Navigation IA (final visual sign-off owned by `t_11e35120`)**:
- Keep bottom bar uncluttered with **4 tabs** (`Turntable`, `Charts`, `Friends`, `Players`) + TopAppBar **Search** icon button and **Settings** icon button.
- Full date-jumped **Scrobble History** opens from Turntable's "History / Jump to date" header action; **Entity Info** opens as a modal bottom sheet / detail route from any track/artist/album tap across Turntable, History, Charts, Search, and Friends; **Collage Generator** opens from Charts top action.

**Scope**:
1. **Entity Info Sheet / Screen + Personal Tags + "Open in Player"**: Tap any track, album, artist, or album-artist to view artwork, stats (`total_plays`, `total_listeners`, `viewer_plays`), Wikimedia/MB bio with attribution link, top tracks/albums/listeners, personal tag chips (add/remove via `GET/POST/DELETE /api/v1/mobile/tags`), optional Obsession pin (`PUT/DELETE /api/v1/mobile/obsession`), and "Open in player" (`MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH` targeting `sourcePackage` with chooser fallback).
2. **Scrobble History Browser with Date / Month / Year Jump**: Paginated history screen (`GET /api/v1/mobile/listens` with `GET /1/user/[username]/listens` fallback), month/year quick-jump chips from `calendar_months` (`GET /api/v1/actors/[handle]/activity?period=all`), exact date picker (`max_ts` set to end of selected local day), text filter, and per-row Love / Info / Edit / Share / Delete.
3. **Search & Random Picker**: Global & "My Library" (`scope=me|global`) search across tracks, artists, albums, tags, and listeners (`GET /api/v1/search`), plus a Random Picker card/sheet (`GET /api/v1/mobile/random?type=track|album|artist|loved&period=&tag=`) with "Spin another" and "Open in player".
4. **Charts, Rank Deltas, Scrobble Graphs & Tag Clouds**: Period selector (`7d`, `30d`, `90d`, `180d`, `1y`, `all`), Top Artists / Albums / Tracks with accessible rank-delta badges (`↑N` / `↓N` / `NEW` with non-color-only semantic labels), Compose `Canvas` timeline bar chart + 24-hour / 7-day scrobble clock + discovery metrics (`GET /api/v1/actors/[handle]/activity`), and weighted folksonomy Tag Cloud (`GET /api/v1/actors/[handle]/tags`) drilling into tagged entities (`GET /api/v1/tags/[tag]`).
5. **Following / Friends Live Listening & Stats**: Live Listening Room ("Spinning now"), Following list, recent friends' plays (`GET /api/v1/mobile/friends`), friend stats drill-down (`charts` + `activity`), and 1-tap Taste Compatibility compare (`GET /api/v1/taste/compare`).
6. **On-Device Collage Generator & Share Sheet**: Compose preview + native `Canvas`/`Bitmap` PNG generator (`3×3`, `4×4`, `5×5`; Top Albums or Top Artists; period selector; optional title/play-count captions; procedural vinyl sleeve fallback; saves to `cacheDir/collages/` and shares via `FileProvider` + `Intent.ACTION_SEND` `image/png` with generated alt text).
7. **Customizable Home-Screen Widgets (`AppWidgetProvider` + `RemoteViews`)**: `WidgetConfigEntity` (Room v5) + `WidgetConfigActivity` supporting multiple independent instances (`NOW_PLAYING_RECENT` or `TOP_CHARTS`), album art (`Bitmap` bounded <= 256×256px to prevent `TransactionTooLargeException`, procedural vinyl bitmap fallback), configurable opacity & theme override, periodic `WorkManager` refresh + live broadcast refresh on playback/sync events.
8. **Weekly / Monthly / Yearly Digest Notifications**: `DigestNotificationWorker` (periodic daily check, per-cadence opt-in toggles in Settings, fetches `GET /api/v1/actors/[handle]/report?period=week|month|year&ref=`, posts `InboxStyle` summary on `scrobble_digests` channel, deduplicated by `digest_last_*_ref`, taps open Charts/Report summary).
9. **Automation Broadcast Intents (Tasker / MacroDroid)**: `AutomationIntentReceiver` supporting `PAUSE`, `RESUME`, `TOGGLE_PAUSE`, `PRIVATE_ON`, `PRIVATE_OFF`, `LOVE_CURRENT`, `UNLOVE_CURRENT`, `SKIP_CURRENT`, `EDIT_CURRENT`, `SYNC_NOW`; off by default, optional encrypted shared secret (`extra_secret`), documented intent reference dialog in Settings.
10. **Themes (Nocturnal / Dark / Light / System / Material You / Android 12+ Blur)**: Dynamic `FediColorPalette` `CompositionLocal` replacing static `FediColors` references across screens, `dynamicDarkColorScheme`/`dynamicLightColorScheme` on API 31+, opt-in `surfaceBlurEnabled` on API 31+ bypassed under reduced motion, and dynamic `SystemBarStyle.light`/`dark` in `MainActivity`.
11. **Network Proxy Support (HTTP / SOCKS5)**: `ProxyClientFactory` rebuilding both `FediScrobbleApi`'s `OkHttpClient` and Coil's `ImageLoader` with `InetSocketAddress.createUnresolved(host, port)` (prevents DNS leaks), HTTP `proxyAuthenticator` reading encrypted credentials from `SecureTokenStore`, plus a "Test proxy connection" button in Settings.

**Owned Files (Android Wave 2)**:
- **Manifest, Resources & Config**:
  - `app/src/main/AndroidManifest.xml` (MODIFIED: `FileProvider`, `FediScrobbleWidgetProvider`, `WidgetConfigActivity`, `AutomationIntentReceiver`, `MEDIA_PLAY_FROM_SEARCH` query)
  - `app/src/main/res/xml/file_paths.xml` (NEW)
  - `app/src/main/res/xml/fediscrobble_widget_info.xml` (NEW)
  - `app/src/main/res/layout/widget_fediscrobble.xml` & `widget_fediscrobble_row.xml` (NEW: RemoteViews layouts)
  - `app/src/main/res/values/strings.xml` (MODIFIED: widget, digest, automation strings)
- **Database, Network & Settings**:
  - `app/src/main/java/app/fediscrobble/android/data/local/Entities.kt` (MODIFIED: `WidgetConfigEntity`)
  - `app/src/main/java/app/fediscrobble/android/data/local/Daos.kt` (MODIFIED: `WidgetConfigDao`)
  - `app/src/main/java/app/fediscrobble/android/data/local/AppDatabase.kt` (MODIFIED: `version = 5`, `MIGRATION_4_5`)
  - `app/schemas/app.fediscrobble.android.data.local.AppDatabase/5.json` (NEW, KSP-exported)
  - `app/src/main/java/app/fediscrobble/android/data/SettingsRepository.kt` (MODIFIED: Wave 2 theme, digest, automation, proxy keys)
  - `app/src/main/java/app/fediscrobble/android/data/SecureTokenStore.kt` (MODIFIED: encrypted proxy creds & automation secret)
  - `app/src/main/java/app/fediscrobble/android/data/remote/ProxyClientFactory.kt` (NEW: HTTP/SOCKS OkHttp + Coil `ImageLoader` builder)
  - `app/src/main/java/app/fediscrobble/android/data/remote/Models.kt` & `FediScrobbleApi.kt` (MODIFIED: entity info, tags, search, random, charts, activity, report, friends, compare, obsession, paginated listens)
- **Widgets, Digests, Collage & Automation**:
  - `app/src/main/java/app/fediscrobble/android/ui/widget/FediScrobbleWidgetProvider.kt` (NEW)
  - `app/src/main/java/app/fediscrobble/android/ui/widget/WidgetRenderer.kt` (NEW: bounded-bitmap RemoteViews + procedural vinyl renderer)
  - `app/src/main/java/app/fediscrobble/android/ui/widget/WidgetRefreshWorker.kt` (NEW)
  - `app/src/main/java/app/fediscrobble/android/ui/widget/WidgetConfigActivity.kt` (NEW)
  - `app/src/main/java/app/fediscrobble/android/scrobble/DigestNotificationWorker.kt` (NEW)
  - `app/src/main/java/app/fediscrobble/android/scrobble/AutomationIntentReceiver.kt` (NEW)
  - `app/src/main/java/app/fediscrobble/android/ui/collage/CollageGenerator.kt` (NEW: pure Canvas/Bitmap PNG grid + vinyl fallback)
  - `app/src/main/java/app/fediscrobble/android/scrobble/PlayerLauncher.kt` (NEW: `MEDIA_PLAY_FROM_SEARCH` launcher)
- **Theme, App Wiring & Screens**:
  - `app/src/main/java/app/fediscrobble/android/ui/theme/Theme.kt` (MODIFIED: `FediColorPalette` `CompositionLocal`, Nocturnal/Dark/Light/System/Dynamic, API 31+ blur helper respecting reduced motion)
  - `app/src/main/java/app/fediscrobble/android/AppContainer.kt` & `FediScrobbleApplication.kt` (MODIFIED: dynamic proxy client + Coil `ImageLoaderFactory`, schedule `DigestNotificationWorker` & `WidgetRefreshWorker`)
  - `app/src/main/java/app/fediscrobble/android/MainActivity.kt` & `ui/MainViewModel.kt` (MODIFIED: 4-tab nav + Search/History/Info/Collage/Appearance/Proxy/Automation/Digests routes, dynamic system bar theme)
  - `app/src/main/java/app/fediscrobble/android/ui/screens/EntityInfoSheet.kt` (NEW)
  - `app/src/main/java/app/fediscrobble/android/ui/screens/HistoryScreen.kt` (NEW)
  - `app/src/main/java/app/fediscrobble/android/ui/screens/SearchScreen.kt` (NEW: Search + Random Picker)
  - `app/src/main/java/app/fediscrobble/android/ui/screens/ChartsScreen.kt` (NEW: Charts + deltas + activity graphs + scrobble clock + tag cloud + report view)
  - `app/src/main/java/app/fediscrobble/android/ui/screens/FriendsScreen.kt` (NEW: Listening room + following + compare)
  - `app/src/main/java/app/fediscrobble/android/ui/screens/CollageScreen.kt` (NEW)
  - `app/src/main/java/app/fediscrobble/android/ui/screens/SettingsScreen.kt` (MODIFIED: Appearance, Proxy, Digests, Automation sections)
  - `app/src/main/java/app/fediscrobble/android/ui/screens/TurntableScreen.kt` & `PlayersScreen.kt` (MODIFIED: consume `LocalFediColors` for light/dark/dynamic parity, wire tap-to-Info & "Full history" navigation)
- **Unit & Robolectric Tests (Wave 2)**:
  - `app/src/test/java/app/fediscrobble/android/Migration4To5Test.kt` (NEW: `MigrationTestHelper` v4 -> v5)
  - `app/src/test/java/app/fediscrobble/android/AutomationIntentReceiverTest.kt` (NEW: drops when disabled, rejects wrong secret, executes pause/resume/private/love/skip/edit when authorized)
  - `app/src/test/java/app/fediscrobble/android/ProxyClientFactoryTest.kt` (NEW: HTTP/SOCKS unresolved socket address, credential authenticator, `NONE` bypass, backup exclusion)
  - `app/src/test/java/app/fediscrobble/android/DigestNotificationWorkerTest.kt` (NEW: cadence scheduling, ref deduplication, disabled-toggle skip, MockWebServer report parsing)
  - `app/src/test/java/app/fediscrobble/android/CollageGeneratorTest.kt` (NEW: 3×3/4×4/5×5 PNG output dimensions, vinyl fallback when art null, caption rendering)
  - `app/src/test/java/app/fediscrobble/android/WidgetRendererTest.kt` (NEW: multi-instance distinct `WidgetConfigEntity`, bitmap size cap <= 256px)
  - `app/src/test/java/app/fediscrobble/android/Wave2ApiTest.kt` (NEW: MockWebServer coverage for entities, tags, search, random, charts/deltas, activity, report, friends, obsession, and `/1/user/.../listens` fallback on 404).

**Wave 2 Acceptance Criteria**:
1. Tapping any track/album/artist/album-artist opens Entity Info with stats, bio, personal tag add/remove, and working "Open in player" intent targeting the source app (or chooser fallback).
2. History browser paginates seamlessly with month/year quick-jump and exact date jump, falling back to `/1/user/[username]/listens` when `/api/v1/mobile/listens` is unavailable.
3. Search returns library (`scope=me`) and global results across tracks/artists/albums/tags/actors; Random Picker draws random track/album/artist/loved items.
4. Charts display period-over-period rank deltas (with accessible non-color-only indicators), activity timeline + scrobble clock graphs, and interactive tag clouds; Friends shows live listening room, following stats, and taste comparison.
5. Collage generator produces crisp 3×3/4×4/5×5 PNGs locally (including for `followers`-only accounts) and shares via `FileProvider`.
6. Multiple independent home-screen widgets render distinct configs with bounded bitmaps and vinyl fallback; weekly/monthly/yearly digest notifications fire once per period when opted in.
7. Automation intents are strictly disabled by default, respect optional shared secret, and execute all supported actions cleanly; Light/Dark/Nocturnal/System/Material You themes and Android 12+ blur toggle cleanly (bypassing blur under reduced motion); HTTP/SOCKS proxy routes both API and Coil image requests without DNS leaks.

**Wave 2 Required `REDCHECK`s**:
- **Automation security**: Verify `AutomationIntentReceiver` is a complete no-op when `automation_intents_enabled == false`, rejects missing/invalid `extra_secret` when `automation_require_secret == true` using constant-time comparison, and rejects blank artist/track on `EDIT_CURRENT`.
- **Proxy privacy**: Verify proxy credentials are stored only in `SecureTokenStore`, omitted from `AppBackupCodec`, cleared on disable, and both OkHttp + Coil use `InetSocketAddress.createUnresolved(...)` to prevent DNS leaks.
- **Widget Binder safety**: Verify every bitmap passed to `RemoteViews.setImageViewBitmap` is scaled <= 256×256px (preventing `TransactionTooLargeException`).
- **Reduced motion & WCAG**: Verify blur and spinning/equalizer animations disable when `ANIMATOR_DURATION_SCALE == 0f`; verify rank deltas never rely on color alone; verify all clickable targets >= `48.dp`; verify Light theme text/control contrast passes WCAG 2.2 AA.
- **FOSS & release build**: Verify zero Play Services/Firebase/telemetry artifacts in dependency tree and verify release ProGuard rules retain all new `@Serializable` models.

---

## 6. Host, Memory Guard & Verification Commands

- **Host**: Aurora Linux (Fedora Immutable, 31 GB RAM). Never run `dnf`.
- **Device & Live-Server Safety**: **Never** run `adb` against physical phones/tablets. **Never** mutate live `/home/jason/projects/fediscrobble/data/fediscrobble.db` or restart `fediscrobble.service`.
- **Memory Guard (MANDATORY for every Gradle invocation)**: Heavy JVM/Gradle daemons and parallel workers can OOM the host. Always check available RAM (`free -h`) first, disable the daemon and parallel workers, and stop any stray Gradle daemons afterward:

```bash
free -h
cd /home/jason/projects/fediscrobble-android
JAVA_HOME=/home/jason/.jdks/ms-21.0.9 ANDROID_HOME=/home/jason/Android/Sdk \
  ./gradlew --no-daemon --max-workers=1 -Dorg.gradle.parallel=false \
  :app:testDebugUnitTest :app:assembleDebug
JAVA_HOME=/home/jason/.jdks/ms-21.0.9 ANDROID_HOME=/home/jason/Android/Sdk \
  ./gradlew --stop
```

- **Gate before every Wave 1 / Wave 2 commit**:
  1. All unit & Robolectric tests pass (`:app:testDebugUnitTest`, 0 failures, 0 skipped).
  2. Debug APK compiles cleanly with `-Werror` (`:app:assembleDebug`, zero warnings).
  3. Room schema JSON exported and committed under `app/schemas/app.fediscrobble.android.data.local.AppDatabase/{4,5}.json`.
  4. `./gradlew --stop` executed so no idle Gradle JVM remains resident.
