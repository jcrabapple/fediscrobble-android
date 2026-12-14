# AGENTS.md — FediScrobble for Android

## Overview

- **App Name**: FediScrobble
- **Package ID**: `app.fediscrobble.android`
- **Architecture**: Single-module Kotlin + Jetpack Compose + Material 3 (`minSdk = 26`, `targetSdk = 35`) with manual DI (`AppContainer`).
- **Aesthetic**: Exact visual parity with `https://fediscrobble.app` (`#0B0E13` canvas, `#121721` card, `#181F2C` raised surface, `#2EE5B5` mint, `#FF8A5B` coral, `#F7C95C` gold, `#FF7A8A` danger, Inter typography with `tnum`, vinyl sleeve fallback).
- **Navigation**: Lean 2 bottom-nav tabs (**Turntable** + **Players**) + top-bar **Settings**, plus 2-step **Onboarding**.

## Build & Verification Commands

```bash
JAVA_HOME=/home/jason/.jdks/ms-21.0.9 ANDROID_HOME=/home/jason/Android/Sdk ./gradlew :app:testDebugUnitTest :app:assembleDebug
```

## Conventions & Accessibility

- Follow `compose-a11y-check`:
  - `48.dp` minimum touch targets on every clickable button, chip, switch row, and icon button.
  - Meaningful `contentDescription` on icon-only controls (`null` on decorative icons paired with text).
  - Use `Icons.AutoMirrored.Rounded.*` for directional icons.
  - Respect system reduced-motion setting (`Settings.Global.ANIMATOR_DURATION_SCALE == 0f`) in animations (`VinylSleeveArt`, `EqualizerBars`).
  - Zero compiler warnings (`-Werror` enabled in `app/build.gradle.kts`).
- FOSS-first: zero Google Play Services, zero analytics/telemetry SDKs.
