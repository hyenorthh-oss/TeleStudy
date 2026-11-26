<div align="center">

<a href="https://github.com/hyenorthh-oss/TeleStudy">
  <img src="docs/assets/hero-banner.svg" alt="TeleStudy Banner" width="100%" />
</a>

<br />

[![Build TeleStudy APK](https://github.com/hyenorthh-oss/TeleStudy/actions/workflows/build.yml/badge.svg)](https://github.com/hyenorthh-oss/TeleStudy/actions/workflows/build.yml)
[![Release v1.1](https://img.shields.io/github/v/release/hyenorthh-oss/TeleStudy?color=10B981&label=Release&style=flat-square)](https://github.com/hyenorthh-oss/TeleStudy/releases/tag/v1.1)
[![Android 8.0+](https://img.shields.io/badge/Android-8.0%2B%20(API%2026%E2%80%9334)-3DDC84?style=flat-square&logo=android&logoColor=white)](https://developer.android.com)
[![Kotlin 2.0](https://img.shields.io/badge/Kotlin-2.0.21-7F52FF?style=flat-square&logo=kotlin&logoColor=white)](https://kotlinlang.org)
[![Jetpack Compose](https://img.shields.io/badge/Jetpack%20Compose-Material%203-4285F4?style=flat-square&logo=jetpackcompose&logoColor=white)](https://developer.android.com/compose)
[![TDLib 1.8.56](https://img.shields.io/badge/TDLib-1.8.56-26A5E4?style=flat-square&logo=telegram&logoColor=white)](https://core.telegram.org/tdlib)

[🇧🇷 Português](README.md) · **🇺🇸 English**

<p>
  <strong>TeleStudy</strong> turns Telegram study channels and groups into a native Android learning studio with automatic module parsing, progressive TDLib streaming, batch offline downloads, a gesture-enabled player, and built-in focus &amp; consistency tools.
</p>

<p>
  <a href="https://github.com/hyenorthh-oss/TeleStudy/releases/download/v1.1/TeleStudy-v1.1.apk">
    <img src="https://img.shields.io/badge/Download%20APK-TeleStudy%20v1.1-10B981?style=for-the-badge&logo=android&logoColor=white" alt="Download APK v1.1" />
  </a>
  &nbsp;
  <a href="#-getting-started">
    <img src="https://img.shields.io/badge/Setup%20Guide-TDLib%20Credentials-18181B?style=for-the-badge" alt="Setup Guide" />
  </a>
</p>

</div>

---

## ✨ Why TeleStudy?

Learning from Telegram channels often means losing your playback position, scrolling endlessly to find the next module, lacking speed controls or timestamped notes, and struggling with unstable connections.

**TeleStudy** connects directly to your Telegram account using the **official TDLib** (strictly on-device, with no third-party backend) and provides a focused study workspace:

- 📚 **Smart Course Import**: scans Telegram channels, groups, and supergroups and automatically organizes video lessons (including `video/*` documents) into **Modules** from text headers, hashtags (`#módulo1`, `#semana2`), or bracket tags (`[Module]`).
- ⚡ **Progressive Streaming + Auto-Fallback**: custom `TdLibDataSource` wired to **Media3 ExoPlayer** with offset-based streaming, fast seeking, and automatic full-file fallback if streaming stalls or fails.
- 📥 **Batch Offline Downloads**: long-press any lesson to download it individually or queue it along with the next **3, 5, 10, or N lessons** sequentially.
- 🎧 **Background Audio & Picture-in-Picture**: keep listening with the screen off via `MediaSessionService` (`PlaybackService`) or switch to a **16:9 PiP** floating window.
- 🗓️ **Weekly Schedule, Pomodoro & Heatmap**: plan your week across a compact 7-day grid, run linked Pomodoro/stopwatch sessions, and track streaks on a **16-week consistency heatmap**.
- 💾 **Local-First Privacy & `.json` Backup**: your API keys, progress, notes, and schedule live strictly on your device and can be exported or atomically restored via `.json`.

---

## 📱 Interface Showcase

<div align="center">
  <img src="docs/assets/screens-showcase.svg" alt="TeleStudy UI Showcase" width="100%" />
</div>

> *Note: In-app UI strings are currently written in Brazilian Portuguese (`pt-BR`).*

---

## 🚀 Feature Highlights

### 1. Course Hub & Organization
- **Direct Telegram import**: search and pick any channel, group, or supergroup from your account.
- **Modules & Linear views**: toggle between collapsible module sections (completed modules auto-collapse) or a flat linear timeline.
- **Full manual control**: create or rename modules, move lessons across modules, customize course title/cover image, and set per-course **daily study goals**.
- **Instant search**: filter lessons in real time by lesson title, module name, or saved note content.

### 2. Study Player & Timestamped Notes
- **Intuitive gestures**:
  - **Double-tap** left/right: seek `-10s` / `+10s`.
  - **Long-press**: temporary **2.0x** speed boost until you lift your finger.
  - **Touch lock**: prevent accidental taps during lectures.
- **Playback speeds**: `0.75x`, `1.0x`, `1.25x`, `1.5x`, `1.75x`, and `2.0x`.
- **Auto-completion at 90%**: automatically marks lessons completed at 90% watched, persists exact millisecond resume positions, and links straight to the next lesson.
- **Timestamped Quick Notes**: pin notes to the exact current millisecond and tap any saved note to seek straight to that moment.

### 3. Offline Queue & Smart Cache Manager
- **Sequential FIFO queue**: `OfflineDownloadManager` downloads queued lessons one at a time with live progress, cancellation, and per-lesson removal.
- **Selective cache cleanup**: monitor local storage usage and either **clear completed lessons only** (preserving progress, notes, and history) or **wipe all media cache**.

### 4. Productivity & Analytics
- **7-Day Weekly Schedule**: compact side-by-side weekly grid (`Mon`–`Sun`), color-coded subjects optionally linked to Telegram courses, and one-tap **Start Focus**.
- **Focus Timer**: animated circular Studio clock supporting **Pomodoro** (`15m`, `25m`, `45m`, `60m`) and **Stopwatch** modes, logging studied minutes directly to daily stats and course goals.
- **Stats & 16-Week Heatmap**: current streak, best streak, total study hours, completed lessons, and an interactive **16-week consistency heatmap**.

### 5. Studio Dark Customization & Backup
- **4 Base Themes**: `Dark Obsidian` (`#09090B`), `Midnight Slate` (`#0B101B`), `Warm Charcoal` (`#12100E`), and `Amoled Pitch Black` (`#000000`).
- **Custom Accent Engine**: 5 presets (`Emerald Focus`, `Electric Cyan`, `Amber Study`, `Crimson Red`, `Violet Edge`) + **RGB sliders**, **custom HEX input**, and **card corner radius** (`6dp`–`24dp`).
- **JSON Backup & Restore**: atomic export and restore across all 6 Room tables (`courses`, `lessons`, `subjects`, `schedule_slots`, `study_logs`, `lesson_notes`).

---

## 📲 Getting Started

### Option A — Install Prebuilt APK
1. Download `TeleStudy-v1.1.apk` from [**GitHub Releases**](https://github.com/hyenorthh-oss/TeleStudy/releases/tag/v1.1).
2. Install on **Android 8.0 (API 26) or newer** (`arm64-v8a` / `armeabi-v7a`).
3. Create your personal Telegram API credentials at [**my.telegram.org**](https://my.telegram.org) (**API development tools**) to obtain your `API ID` and `API Hash`.
4. Enter them inside TeleStudy and sign in with your phone number, verification code, and optional 2FA password.

### Option B — Build from Source
**Requirements:** JDK **17**, Android SDK (**API 34**, `build-tools;34.0.0`).

```bash
git clone https://github.com/hyenorthh-oss/TeleStudy.git
cd TeleStudy

# Run unit & Robolectric Compose UI tests
./gradlew testDebugUnitTest --stacktrace

# Build debug APK
./gradlew assembleDebug
```

---

## 🏗️ Architecture & Tech Stack

<div align="center">
  <img src="docs/assets/architecture.svg" alt="TeleStudy Technical Architecture" width="100%" />
</div>

- **UI**: Kotlin `2.0.21`, Jetpack Compose (`BOM 2024.10.01`), Material 3, Navigation Compose `2.8.3`, Coil `2.7.0`
- **Telegram**: TDLib (`com.github.tdlibx:td:1.8.56`)
- **Media**: AndroidX Media3 `1.4.1` (`ExoPlayer`, `MediaSessionService`, `DataSource`)
- **Storage**: Room `2.6.1` (KSP), DataStore Preferences `1.1.1`, JSON `BackupManager`
- **Testing**: JUnit 4, Robolectric `4.13`, Compose UI Test, Coroutines Test `1.9.0`

---

## 📄 More Docs

- 📋 [**Changelog**](CHANGELOG.md)
- 🤝 [**Contributing Guide**](CONTRIBUTING.md)
- 🔒 [**Security Policy**](SECURITY.md)
