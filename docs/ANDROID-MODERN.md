# VYNK Android apps (0.2.0)

VYNK 0.2.0 has two Android APKs. They share the same Java sources and Supabase backend, but they
are separate apps with different package names, so both can be installed on the same phone.

| | Old-phone app | VYNK Modern |
| --- | --- | --- |
| File | `dist/Vynk-0.2.0.apk` (debug: `dist/Vynk-0.2.0-debug.apk`) | `dist/Vynk-0.2.0-modern.apk` (debug: `dist/Vynk-0.2.0-modern-debug.apk`) |
| Package | `com.vynk.app` | `com.vynk.app.modern` |
| App name | VYNK | VYNK Modern |
| Android versions | 2.2 – 5.1 (API 8 – 22) | 6 – 17 (API 23 – 37) |
| `minSdkVersion` | 8 | 23 |
| `targetSdkVersion` | 22 | 37 (Android 17) |
| Build project | root project (`app/`) | `modern/` (compiles the shared `app/src/main/java` and `app/src/main/res`) |
| Build tools | AGP 4.2.2, Gradle 6.7.1, JDK 11, compileSdk 30, Java 7 source level | AGP 9.5.3, Gradle 9.9.4, JDK 17, compileSdk 37, Java 11 source level |
| Version | `versionName 0.2.0`, `versionCode 8` | `versionName 0.2.0`, `versionCode 8` |

Both apps report the server client name `vynk-android/0.2.0`. Shared code checks
`BuildConfig.MODERN` for behaviour that must differ on old phones.

## What is different in VYNK Modern

- **Android 13+ notification permission.** The app asks for `POST_NOTIFICATIONS` on first start
  when the phone runs Android 13 or newer, and has notification channels for each sound/vibration
  mode.
- **Android 14+ receivers.** The sync alarm receiver is registered with the Android 14 flag.
- **Android 15+ edge-to-edge.** Screens apply the system bar insets so content is not drawn under
  the status bar or the Android 17 gesture bar.
- **Background sync.** A foreground `dataSync` service keeps chats in sync while the app is running;
  a `JobScheduler` job restarts it and performs periodic syncs when the system stops it. Android
  requires the persistent sync notification for this foreground service.
- **File sharing.** Photos, videos and files are opened through a `FileProvider` with a
  `content://` URI (the old-phone app still uses `file://`, which is correct for target SDK 22).
- **No cloud backup.** `allowBackup=false` so chat data is not copied to Google backup.

## What is the same in both apps (0.2.0)

- Private and group chat, photos, video, documents, audio and voice messages, offline outbox,
  replies, edits, deletes, forwarding, drafts, in-chat search, pin/mute/archive/read state, typing
  indicators, receipts.
- Text, photo and video statuses with audience (all contacts, selected, excluded), viewer list,
  replies, auto-advance and delete.
- Groups with admins, members, name/description/photo editing and leaving.
- Contacts, favorites, blocking, reporting, privacy controls, password recovery and password change.
- Dark and light themes, wallpapers, notification settings (sound, vibration, preview), clear
  cached media.

### New in 0.2.0 for both apps

- **In-chat search:** the search button in a chat opens a search bar and shows saved messages of
  that chat that contain the typed text (newest first, up to 100). Closing search returns to the
  normal chat list and scrolls to the newest message. Only messages saved on the phone are
  searched.
- **Android fixes in shared code (old-phone app and Modern):**
  - Notifications show on Android 13+ (permission request added) and follow the sound and vibration
    settings through separate notification channels.
  - Sending a message works even when background sync is switched off; sync is only one trigger,
    not a gate for sending.
  - The app talks to the network cleanly on Android 14 (receiver flag) and draws below the status
    bar correctly on Android 15+ (edge-to-edge insets).
  - Opening a file from a message runs on the main thread, so the file viewer opens on newer
    Android versions.
  - Unsent chat drafts are removed on sign-out.
- **Version:** the splash screen, login footer and About screen read `0.2.0`; the version code is 8.

## Install

1. Copy the APK that matches the phone to the phone:
   - Android 2.2 – 5.1: `Vynk-0.2.0.apk`
   - Android 6 – 17 (for example a Realme GT 8 Pro on Android 16): `Vynk-0.2.0-modern.apk`
2. Allow installation from unknown sources for the file manager or browser, then tap the APK.
3. If an older VYNK 0.1.0 old-phone app is installed, it updates in place (same package and signing
   key). VYNK Modern installs as a second app next to it; its data starts empty and it signs in with
   the same account to see the same chats.

VYNK Modern has `targetSdkVersion 37`. Android 17 phones accept it; on Android 6 – 9 it also runs
(the shared code keeps Java 7-style APIs and checks Build.VERSION for newer features).

## Build from source

Old-phone app (JDK 11, Android SDK Platform 30, Build-Tools 30.0.3):

```bash
export JAVA_HOME=/path/to/jdk-11
export ANDROID_HOME=/path/to/android-sdk
./gradlew assembleDebug assembleRelease
# app/build/outputs/apk/debug/app-debug.apk
# app/build/outputs/apk/release/app-release.apk
```

VYNK Modern (JDK 17, Android SDK Platform 37, Gradle 9.9.4):

```bash
export JAVA_HOME=/path/to/jdk-17
export ANDROID_HOME=/path/to/android-sdk
gradle -p modern assembleDebug assembleRelease
# modern/build/outputs/apk/debug/VynkModern-debug.apk
# modern/build/outputs/apk/release/VynkModern-release.apk
```

The modern project reads `VYNK_SUPABASE_URL` and `VYNK_SUPABASE_ANON_KEY` from the root
`gradle.properties` (public anon key only). CI jobs in `.github/workflows/android.yml` build both
apps (`legacy` and `modern`).

## What was checked, and what was not

- Both APKs were built here with the commands above, and CI builds both on every push.
- `aapt` / `aapt2` badging confirms:
  - old-phone: `com.vynk.app`, `versionCode 8`, `versionName 0.2.0`, `minSdkVersion 8`,
    `targetSdkVersion 22`, label `Vynk`.
  - Modern: `com.vynk.app.modern`, `versionCode 8`, `versionName 0.2.0`, `minSdkVersion 23`,
    `targetSdkVersion 37`, label `VYNK Modern`.
- `apksigner verify` passes for both APKs (v1 and v2 signatures).
- **Not run on a phone or emulator here.** No Android device or emulator was available in this
  session, so install, notification permission, the foreground sync service, JobScheduler sync,
  the insets and file opening on a real Android 16 phone (Realme GT 8 Pro) or on Android 6 – 9
  remain to be checked by the user.
