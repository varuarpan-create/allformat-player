# AllFormat Player (XPlayer-like Android App)

A modern, high-performance **local video player** for Android — built with
**Kotlin + Jetpack Compose + Media3 (ExoPlayer)**, following **MVVM + Clean Architecture**.

This project implements the complete feature set from your XPlayer prompt:

## ✅ Feature checklist

| # | Feature | Status | Where |
|---|---------|--------|-------|
| 1 | **All-format playback** (MP4, MKV, AVI, MOV, 3GP, FLV, TS, 4K…) with hardware acceleration | ✅ | `playback/PlaybackService.kt`, Media3 `DefaultMediaSourceFactory` |
| 2 | **Smart file scanner** – all videos on device + SD card, folders, thumbnails, duration, size | ✅ | `data/scanner/VideoScanner.kt` (MediaStore, multi-volume) |
| 3 | **Gesture controls** – brightness (left swipe), volume (right swipe), seek (horizontal), double-tap ±10s | ✅ | `ui/player/PlayerGestures.kt` |
| 4 | **Pinch-to-zoom + pan**, aspect ratio cycle (**Fit / Fill / Zoom / 16:9 / 4:3**) | ✅ | `ui/player/AspectRatioMode.kt`, `PlayerSurface.kt` |
| 5 | **Playback speed** 0.5x – 3x, **screen lock**, **auto-rotate / rotation lock**, **night mode** | ✅ | `PlayerViewModel`, `PlayerControls.kt` |
| 6 | **External subtitles** (.srt / .vtt) with **delay/sync slider** (−10s … +30s) | ✅ | `data/subtitle/SubtitleParser.kt`, `ui/player/SubtitleRenderer.kt` |
| 7 | **Embedded subtitle tracks + audio track switching** (multi-language MKV/MP4) | ✅ | `PlayerViewModel.selectAudio/selectSubtitle` |
| 8 | **Picture-in-Picture** with play/pause remote action | ✅ | `PlayerActivity.enterPip()` |
| 9 | **Background play** (notification + media controls, like a music player) | ✅ | `playback/PlaybackService.kt` (MediaSessionService) |
| 10 | **Private Folder (Vault)** – 4-digit PIN, AES-256-GCM encryption, removed from gallery, restore/delete | ✅ | `data/vault/VaultStore.kt`, `VaultCrypto.kt`, `ui/vault/` |
| 11 | **Resume playback** (per-video position), sort (name/date/size/duration), now-playing chip | ✅ | `SettingsRepositoryImpl`, `HomeViewModel` |
| 12 | **Android 13+ permissions** (`READ_MEDIA_VIDEO`, `READ_EXTERNAL_STORAGE` ≤32) | ✅ | `util/Permissions.kt`, Manifest |

## 🧱 Tech stack

| Component | Version |
|---|---|
| Kotlin | 2.2.20 |
| Android Gradle Plugin | 8.10.1 |
| Gradle | 8.13 |
| Jetpack Compose BOM | 2026.03.01 |
| Media3 (ExoPlayer + Session) | 1.11.1 |
| Coil (thumbnails) | 2.7.0 |
| DataStore / Security-Crypto | 1.1.1 / 1.1.0-alpha06 |
| compileSdk / minSdk / targetSdk | 36 / 24 / 36 |

## 📁 Project structure

```
app/src/main/java/com/allformat/player/
├── XPlayerApp.kt                 # Application + AppContainer (manual DI)
├── MainActivity.kt               # Bottom-nav host (Videos/Folders/Private/Settings)
├── di/AppContainer.kt
├── domain/
│   ├── model/VideoModels.kt      # VideoItem, FolderItem, TimedCue
│   ├── repository/               # VideoRepository, SettingsRepository (interfaces)
│   └── ...
├── data/
│   ├── scanner/VideoScanner.kt   # MediaStore queries (all volumes)
│   ├── repository/VideoRepositoryImpl.kt
│   ├── settings/SettingsRepositoryImpl.kt   # DataStore prefs + resume positions
│   ├── subtitle/SubtitleParser.kt           # SRT / WebVTT parser
│   └── vault/
│       ├── VaultStore.kt         # move/encrypt/restore/delete + PIN auth
│       ├── VaultCrypto.kt        # AES-256-GCM (Android Keystore)
│       └── DeleteRequestManager.kt          # MediaStore.createDeleteRequest flow
├── playback/PlaybackService.kt   # MediaSessionService (bg play + notification)
├── ui/
│   ├── theme/Theme.kt
│   ├── home/                     # Videos grid, Folders list, folder detail
│   ├── vault/                    # PIN setup/unlock + vault grid
│   ├── settings/SettingsScreen.kt
│   └── player/
│       ├── PlayerActivity.kt     # immersive + PiP + rotation + subtitle picker
│       ├── PlayerViewModel.kt    # MediaController connection, tracks, speed…
│       ├── PlayerScreen.kt       # surface + gestures + controls + dialogs
│       ├── PlayerSurface.kt      # TextureView + SubtitleView (AndroidView)
│       ├── PlayerGestures.kt     # custom gesture engine
│       ├── PlayerControls.kt     # overlay controls
│       ├── SubtitleRenderer.kt   # external + embedded subs with delay
│       └── AspectRatioMode.kt    # aspect/zoom/pan layout math
└── util/                         # time/size formatting, permissions
```

## 🛠 Build & run

**Android Studio (recommended)**
1. Open the project folder in Android Studio (Ladybug/Meerkat or newer).
2. Let Gradle sync (first sync downloads dependencies).
3. Run on a device/emulator with **API 24+**.

**Command line**
```bash
./gradlew :app:assembleDebug
# APK: app/build/outputs/apk/debug/app-debug.apk
```

> If `gradlew` is missing executable permission: `chmod +x gradlew`

## 🔐 Private Vault – how it works

1. User creates a **4-digit PIN** (PBKDF2 hash stored in `EncryptedSharedPreferences`).
2. "Move to Private" → video is **AES-256-GCM encrypted** into `filesDir/vault/`
   (key in Android Keystore) + a thumbnail JPEG is captured.
3. The system **delete consent dialog** (`MediaStore.createDeleteRequest`, Android 11+)
   is shown; on approval the original disappears from every gallery app.
   On cancel, the encrypted copy is rolled back.
4. Playback decrypts a streaming copy into `cacheDir/vaultplay/` (auto-cleaned after 24 h).
5. "Restore to gallery" decrypts back into `Movies/AllFormatPlayer/`.

## ⚠️ Known limitations / notes

- **.ass / .ssa subtitles** are not parsed (needs a libass-based renderer). `.srt` and `.vtt`
  are fully supported with sync adjustment. To add ASS, integrate a libass JNI build or LibVLC.
- **Embedded subtitle delay**: ExoPlayer dispatches cue groups at their natural time, so
  *positive* delay (subs later) is exact; *negative* delay on embedded tracks is best-effort.
  External `.srt`/`.vtt` files support the full ± range.
- **Exotic formats (AVI/WMV/FLV with odd codecs)**: Media3 covers the common cases. If a file
  fails, integrate **LibVLC** (`org.videolan.libvlc`) or a **Media3 FFmpeg decoder extension**
  as a fallback renderer — the architecture keeps playback isolated in `PlaybackService`,
  so swapping engines only touches that layer.
- **Launcher icon** is a placeholder vector (`res/drawable/ic_launcher.xml`) — replace with an
  adaptive icon before release.
- On **Android 14+**, if the user picks "Selected videos only", the scanner sees only that
  subset (system behaviour).
- Background play notification requires the **POST_NOTIFICATIONS** grant (requested at first launch).

## 🔁 Mapping to your original step-by-step prompts

| Your prompt | Delivered as |
|---|---|
| UI + MediaStore scanner | `VideosScreen`, `FoldersScreen`, `VideoScanner` |
| Player screen + gestures | `PlayerScreen`, `PlayerGestures`, `PlayerSurface` |
| Private vault + PIN | `VaultScreen`, `VaultStore`, `VaultCrypto` |
| PiP support | `PlayerActivity` (`enterPip`, remote actions) |
| Background play | `PlaybackService` (MediaSessionService) |
