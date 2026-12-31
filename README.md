<p align="center">
  <img src="docs/assets/logo.png" alt="VYNK logo" width="160" height="160">
</p>

<h1 align="center">VYNK 0.2.0</h1>
<p align="center"><b>STAY CONNECTED.</b><br>A complete WhatsApp-style messaging app for old Android phones (Android 2.2 - 5.1), modern Android phones (Android 6 - 17) and Windows 10 Mobile.</p>

VYNK started as one app for the old Android community. Version 0.2.0 adds **VYNK Modern**, a
second Android app for Android 6 to 17 that installs beside the old-phone app, and upgrades the
**Windows 10 Mobile** app to the same feature level as Android. It has private and group chat,
pictures, voice messages, video, files, 24-hour statuses, contacts, profiles, blocking and
reporting, privacy controls, notifications without Google Play Services, a local history cache on
Windows and a dark and a light theme. Everything runs on Supabase directly.

## Download

| File | Use |
| --- | --- |
| [`dist/Vynk-0.2.0.apk`](dist/Vynk-0.2.0.apk) | Old-phone release build (Android 2.2 - 5.1). Install this one on old phones. |
| [`dist/Vynk-0.2.0-debug.apk`](dist/Vynk-0.2.0-debug.apk) | Old-phone debug build for testing. |
| [`dist/Vynk-0.2.0-modern.apk`](dist/Vynk-0.2.0-modern.apk) | **VYNK Modern** release build (Android 6 - 17, for example a Realme GT 8 Pro on Android 16). |
| [`dist/Vynk-0.2.0-modern-debug.apk`](dist/Vynk-0.2.0-modern-debug.apk) | VYNK Modern debug build for testing. |
| [`dist/Vynk-0.2.0-windows.appxbundle`](dist/Vynk-0.2.0-windows.appxbundle) | Windows 10 Mobile / Windows 10 app bundle (ARM, x86, x64), for the Lumia 930 on build 15254. 2,743,658 bytes, SHA-256 `e21adb58b5829ac65fe5f529f9e4d490d96bf0c4899bc77f09f8f94b0d0d30bf`. |

SHA-256 of the Android files: `Vynk-0.2.0.apk` `2409fa2be5c14906ac1c1ed99ed7cb09334d3e846b70d95fa678919c378be8c0`,
`Vynk-0.2.0-modern.apk` `806c516c532213dbe13cf3122862e7a88380ff8d260650aa8f0a7f8f24238201`,
debug builds `d69ef1f135355fa20ad1ab094cdacceff1af7aa65fe7368a6b2babe296c074a7` (old-phone) and
`e4543cb0cc2743075c04f0de5a2f2033f77891641f2a941000734e4efcea7016` (Modern).

| App | Package | Version | `minSdkVersion` | `targetSdkVersion` | Label |
| --- | --- | --- | --- | --- | --- |
| Old-phone app | `com.vynk.app` | `0.2.0` (`versionCode 8`) | 8 (Android 2.2) | 22 (Android 5.1) | VYNK |
| VYNK Modern | `com.vynk.app.modern` | `0.2.0` (`versionCode 8`) | 23 (Android 6) | 37 (Android 17) | VYNK Modern |
| Windows app | `Vynk.Windows` | `0.2.0.0` | Windows 10 Mobile 10.0.10240 | - | VYNK |

VYNK Modern installs **beside** the old-phone app (different package name). Both apps use the same
account, chats, groups and statuses on the server. Details: [`docs/ANDROID-MODERN.md`](docs/ANDROID-MODERN.md).

The files in `dist/` are built from this repository. CI (`.github/workflows/android.yml`) builds
both Android apps and uploads them as the artifacts `vynk-0.2.0-apk` and `vynk-0.2.0-modern-apk`.

### What is new in 0.2.0

**VYNK Modern - separate app for Android 6 - 17 (including Android 10 - 17)**
- New Gradle project [`modern/`](modern) (AGP 9.5.3, Gradle 9.9.4, JDK 17, compileSdk/targetSdk 37,
  Java 11) that compiles the shared `app/src/main/java` and `app/src/main/res`. It installs next to
  the old-phone app.
- Android 13+ notification permission and per-setting notification channels; Android 14 receiver
  flag; Android 15+ edge-to-edge insets; `content://` file sharing through a FileProvider;
  foreground `dataSync` sync service plus a JobScheduler periodic job; `allowBackup=false`.
- Debug and release APKs are signed with the same test key as the old-phone app and install on
  Android 6 to 17. Release APK is about 0.9 MB.

**Android 0.2.0 fixes and features (both the old-phone app and VYNK Modern)**
- **In-chat search:** the new search button in a chat opens a search bar and lists saved messages
  of that chat that match the text (newest first, up to 100). Closing search returns to the chat.
- Sending works when background sync is switched off (sync no longer blocks sending).
- File opening runs on the main thread, so documents and media open correctly on newer Android.
- Drafts are cleared on sign-out.
- Splash, login footer and About show `0.2.0`; the version code is 8.

**Windows 10 Mobile 0.2.0 (full upgrade, Windows Phone look kept)**
- **Local history cache:** chats, the newest 200 messages per chat, profiles, contacts, blocks and
  the sync cursor are saved to `history_<user>.json` in the app folder. Chats show at once, even
  offline, and are removed on sign-out.
- **Toast notifications (while VYNK is open):** new incoming messages show a Windows toast unless
  the chat is muted or open on screen. Settings has toggles for toasts, sound and message preview.
  There is still no push service and no background task; sync polls every 4 seconds while the app
  is in the foreground.
- **Chat list actions:** each chat row has pin/unpin, mute/unmute, archive and mark read/unread.
  New **archived chats** page with unarchive; chat search box.
- **Chat:** drafts saved per chat, in-chat search with jump to message, video messages with an
  in-app player, document and audio attachments with an attachment chooser, tap a document to open
  it in its phone app, forward video and documents; tap the header of a group to open group info.
- **Groups:** new group info page - member list with roles, add members by search, remove members,
  make/remove admins, edit name and description, change group photo, leave group.
- **Statuses:** video statuses, privacy audience (all contacts, selected contacts, excluded
  contacts), viewer list for your own statuses, reply to a status (opens a direct chat message),
  auto-advance with a progress bar, video playback.
- **Settings and account:** privacy controls (last seen, online, profile, read receipts), blocked
  accounts with unblock, change password, forgot password (email code + new password), clear
  cached media, notification toggles, version 0.2.0.
- **Profiles:** favorite/unfavorite and report a user.
- Version `0.2.0.0` in the manifest, bundle and About; client name `vynk-windows/0.2.0`.

**Not verified on a device:** no Android phone, Android emulator, Windows phone or Windows
emulator was available in this session. Both Android apps and the Windows bundle were compiled and
inspected (APK badging and signatures checked; the Windows bundle was built by CI and its contents
and version 0.2.0.0 were checked), but the new features
were not clicked through on a Realme GT 8 Pro, on old Android phones or on the Lumia 930. See
[`docs/ANDROID-MODERN.md`](docs/ANDROID-MODERN.md) and [`docs/WINDOWS.md`](docs/WINDOWS.md).

### Windows 10 Mobile

The Windows app (UWP, C# + XAML, no third-party libraries) is in [`windows/`](windows) and keeps
the **Windows Phone 8.1 look**: lowercase Pivot headers, phone theme and accent colour, round
app-bar buttons. The same `.appxbundle` contains **ARM, x86 and x64** builds and targets Windows 10
Mobile `10.0.10240` and newer. The Lumia 930 on Windows 10 Mobile build 15254 uses the ARM build.
**It does not run on Windows Phone 8.1.**

- Install steps, features, limits and the test notes for the 0.2.0 bundle: [`docs/WINDOWS.md`](docs/WINDOWS.md).
- The bundle is signed with a self-signed test certificate, so the phone must trust
  `dist/Vynk.Windows.cer` first (Developer mode + Device Portal, or WinAppDeployCmd).
- Release assets are on the [v0.2.0 release page](https://github.com/mrmaqex/VYNK/releases/tag/v0.2.0).

> **Before you install:** the app talks to Supabase directly on every supported Android version,
> with no helper server and no hosting. Android 5.0 and newer use the system TLS stack; Android 2.2 - 4.4 use
> a TLS 1.2 client built into the app (see [Old Android versions and TLS](#old-android-versions-and-tls)).
> Calling (voice and video) was removed in build 5 (`versionCode 5`), so the app no longer spends sync
> requests or database storage on calls.
>
> Older Android builds: build 6 fixed voice message playback on Android 2.2 - 2.3; build 7
> (`versionCode 7`, `versionName 0.1.0`) added status fixes, viewer list, reply, auto-advance,
> per-chat drafts and EXIF rotation. Those files stay on the
> [v0.1.0 release page](https://github.com/mrmaqex/VYNK/releases/tag/v0.1.0).

## Supported Android versions

| Android | API | Direct Supabase | How |
| --- | --- | --- | --- |
| 2.2 – 3.2 | 8 – 13 | Yes (tested on 2.3.7) | In-app TLS 1.2 client, pure-Java crypto |
| 4.0 | 14 – 15 | Yes | In-app TLS 1.2 client with the platform EC provider |
| 4.1 – 4.4 | 16 – 19 | Yes (tested on 4.1.2 and 4.4.2) | In-app TLS 1.2 client with the platform EC provider |
| 5.0 – 5.1 | 20 – 22 | Yes (tested on 5.1.1) | System TLS stack |

VYNK Modern (`com.vynk.app.modern`) is the second app for **Android 6 – 17 (API 23 – 37)**: same
screens and features, modern build tools, Android 13+ notification permission, Android 14 receiver
flag, Android 15+ edge-to-edge insets, foreground `dataSync` service and JobScheduler sync,
`content://` file sharing and `allowBackup=false`. See [`docs/ANDROID-MODERN.md`](docs/ANDROID-MODERN.md).

No helper server, no proxy and no hosting server is needed for accounts, chats, media or statuses.

- Java only, native Android Views. No Kotlin, no Compose, no AndroidX, no Material library, no third-party dependencies at all.
- No Google Play Services. Background sync uses a background `Service` with a `Handler` loop plus `AlarmManager` and a boot receiver.
- SQLite for the local cache and offline queue, `SharedPreferences` for settings and the session.

## Features

**Accounts and profiles**
- Email + username + password registration, login, automatic session restore, logout, password recovery by email code, password change.
- Profile with username, display name, bio, avatar, created date, online state and last seen. Avatar upload from the gallery.
- Expired sessions are detected and return the user to the login screen.

**Private messaging**
- Search users by username or display name, open a profile, start a chat.
- Text messages with sent / delivered / read ticks, reply, edit, delete, forward, copy, search inside the chat.
- Message drafts: unsent text is saved for each chat when you leave it and restored when you come back (after the app is paused or closed).
- Pin, archive, mute, mark as read/unread. Unread counters. Typing indicators.
- Offline outbox: messages are saved to SQLite first, sent when the network returns, kept across restarts, and protected against duplicates by a client UUID.
- Messages are stored in Supabase, so the same account sees the same history on another device and paging loads older messages in chunks.

**Media, voice notes, files**
- Pick JPEG/PNG/GIF pictures, preview, compress when large, send in private and group chats. GIFs animate on devices that support `android.graphics.Movie`.
- Voice messages: record, cancel, send; playback with play/pause, seek bar and duration. AMR recording, with a WAV fallback path.
- Documents (PDF, DOC/DOCX, XLS/XLSX, TXT, ZIP), audio and video attachments, with in-app image viewer and video player. Photos are decoded at screen size with 16-bit colour, so big camera photos open on phones with a small heap.
- Files live in private Supabase Storage buckets. Access is checked by RLS against conversation membership. Nothing is public.

**Groups**
- Create groups with name, picture and members; creator is admin.
- Admins add/remove members, promote/demote admins, edit group info, and delete the group. Every admin action is enforced by backend RPCs, not only by the UI.
- Members leave groups, mute them, search and send all message types.

**Contacts and discovery**
- Contact list with online state and last seen, favorites, add/remove contact, open profile.
- Optional phone contact sync: the app asks for `READ_CONTACTS` permission first and only sends SHA-256 hashes of digits to `discover_by_phone_hashes`. No raw phone numbers and no email addresses are shared or searchable.

**Status**
- Text, picture and video statuses that expire after 24 hours.
- Viewed/unviewed state, viewer list for your own status (tap the view count), delete your own status.
- Text and photo statuses advance by themselves (7 s and 6 s), videos advance when they end; left/right taps move between statuses; the top bar and Reply button do their own action instead of moving to the next status.
- Reply to a status opens the direct chat with "Replied to your status" in the message box.
- The status list puts people with unseen updates first; the newest update is on top.
- Audience: all contacts, selected contacts, or all contacts except selected people. Enforced in the database.

**Notifications, privacy, safety**
- Message and group notifications with sound, vibration and preview toggles. No Play Services needed.
- Blocking and reporting: blocks are enforced by RLS and RPCs on the server, so a modified client cannot bypass them. Reports go to a `reports` table with a moderation flag (`is_moderator`).
- Privacy controls: last seen, online state, profile visibility, read receipts, status audience.
- Connections use HTTPS with normal certificate and hostname checks. TLS verification is never disabled.

**Settings**
- Appearance: dark (default) or light theme, four chat wallpapers.
- Notifications: sound, vibration, message preview, sync interval, background sync on/off.
- Privacy, blocked accounts, storage (clear cached media), change password, About (logo, version 0.2.0, GitHub link, legal text).

## What is honest about security

VYNK 0.2.0 does **not** implement end-to-end encryption and does not claim to. Messages are encrypted in transit (TLS) and protected by Supabase Row Level Security, so only conversation members can read them. Android 2.2 – 4.4 do not trust the current Supabase root CA (GTS Root R4) and cannot negotiate TLS 1.2 with AES-GCM, so the app carries its own TLS 1.2 client for those versions. It pins GTS Root R4, checks the host name, validity dates and every certificate signature, and never disables verification. If Supabase changes its certificate authority, the pinned root in the app must be updated.

## Screenshots

| Chats (Android 5.1) | Chat | Contacts | Status |
| --- | --- | --- | --- |
| ![Chats](docs/screenshots/screen_chats.png) | ![Chat](docs/screenshots/screen_chat.png) | ![Contacts](docs/screenshots/screen_contacts.png) | ![Status](docs/screenshots/screen_status.png) |

| Settings | Light theme | Android 2.3.7 |
| --- | --- | --- |
| ![Settings](docs/screenshots/screen_settings.png) | ![Light theme](docs/screenshots/screen_light-chats.png) | ![Gingerbread](docs/screenshots/screen_gingerbread-chats.png) |

The screenshots show a live Supabase project with test data, not mock-ups.

## Old Android versions and TLS

Supabase only accepts TLS 1.2 (or newer) with AES-GCM cipher suites and serves a certificate from
Google Trust Services (`GTS Root R4 → GTS Intermediate WE6 → *.supabase.co`). Android 2.2 – 4.4 has no
GCM cipher suites, and Android 2.2 – 4.0 has no TLS 1.2 at all, so the platform cannot connect directly.

VYNK solves this inside the APK. On Android 2.2 – 4.4 (`Build.VERSION.SDK_INT < 20`) every API call
uses `com.vynk.app.networking.tls`, a small TLS 1.2 client written in plain Java:

- TLS 1.2 with `TLS_ECDHE_ECDSA_WITH_AES_128_GCM_SHA256` (P-256 ECDHE, AES-128-GCM, SHA-256), SNI and extended master secret.
- Certificate chain validation against the pinned GTS Root R4 certificate, including host name, validity dates, CA flags and ECDSA signatures.
- AES-GCM, SHA-256/384, ECDSA and ECDH implemented in the app. On Android 4.0+ the platform EC provider is used for ECDSA and ECDH so the handshake stays fast; on Android 2.2 – 2.3 the pure-Java math runs on 32-bit limbs (`FastEc`) with cached generator tables, and already verified certificate chains are cached for a short time. Successful HTTPS connections are kept open for reuse. On API < 20 typing indicators are skipped and profile refresh runs at most every 90 s, so sending messages is not delayed by optional requests.
- No helper server, no proxy, no gateway and no extra hosting are involved.

Android 5.0+ uses the normal system TLS stack. No helper server, gateway or relay is needed on any version. Build:

```bash
./gradlew assembleRelease
```

## Backend setup

- Supabase project: `https://byfeumokioaxkithjkao.supabase.co` (project `byfeumokioaxkithjkao`).
- Migrations: [`supabase/migrations/`](supabase/migrations) create the schema, Row Level Security policies for every table, RPC functions, the private storage buckets (`avatars`, `media`, `statuses`) with their policies, and the mutation RPCs. `20261223000600_vynk_remove_calling.sql` removes the call functions and tables and makes `vynk_sync` smaller; it was applied to the live project in build 6 (call functions and tables are gone).
- The APK contains only the public anon key. The service-role key is never in the APK or in this repository.
- `scripts/backend-smoke-test.sh` tests auth, RLS, RPCs and storage against a live project (107 checks).

See [`docs/SETUP.md`](docs/SETUP.md) for the full Supabase setup, including the email confirmation setting and the recovery email template.

### Demo accounts (test data in the live project)

| User | Email | Password |
| --- | --- | --- |
| Alice | `alice.vynk@vynkapp.dev` | `VynkTest#2026` |
| Bob | `bob.vynk@vynkapp.dev` | `VynkTest#2026` |
| Carol | `carol.vynk@vynkapp.dev` | `VynkTest#2026` |

These are throw-away test users. Do not use real data on them.

## Build from source

Old-phone app: JDK 11, Android SDK Platform 30 and Build-Tools 30.0.3, and the Gradle wrapper (Gradle 6.7.1).

```bash
export JAVA_HOME=/path/to/jdk-11
export ANDROID_HOME=/path/to/android-sdk
./gradlew assembleDebug     # app/build/outputs/apk/debug/app-debug.apk
./gradlew assembleRelease   # app/build/outputs/apk/release/app-release.apk
```

VYNK Modern: JDK 17, Android SDK Platform 37, Build-Tools 36.0.0 and Gradle 9.9.4. It compiles the
same sources from `app/src/main` through the `modern/` project.

```bash
export JAVA_HOME=/path/to/jdk-17
export ANDROID_HOME=/path/to/android-sdk
gradle -p modern assembleDebug     # modern/build/outputs/apk/debug/VynkModern-debug.apk
gradle -p modern assembleRelease   # modern/build/outputs/apk/release/VynkModern-release.apk
```

Backend build settings can also be given as Gradle properties or environment variables:
`VYNK_SUPABASE_URL` and `VYNK_SUPABASE_ANON_KEY`.
For a production signing key set `VYNK_KEYSTORE_FILE`, `VYNK_KEYSTORE_PASSWORD`, `VYNK_KEY_ALIAS`, `VYNK_KEY_PASSWORD`.
Without a keystore the release APK is signed with the debug key so that it installs on old phones.

## Compatibility testing (what was actually run)

Tested on Android emulators (x86, KVM) with the real Supabase backend:

| Version | Result |
| --- | --- |
| **Android 5.1.1 (API 22)**, 480×800 | Install, launch, login as Alice, session restore after restart, all four tabs, synced chats and groups, open chat with history, send text (✓ sent, synced to the Android 4.4 device), dark/light theme switching and wallpapers, screenshots. Build 5: the release APK opened the 3000×2250 photo in the viewer; the full-screen photo, caption and round back button rendered correctly in a screenshot, and back returned to the chat. Build 6: a received voice message and the new own voice message play and pause with a moving progress bar (seen in screenshots), no errors in logcat. |
| **Android 4.4.2 (API 19)**, 480×800 | Install, login as Bob over the in-app TLS 1.2 client, synced chat list, user search, profile, open chat with history, send text (stored in Supabase and visible on the 2.3.7 and 4.1.2 emulators). |
| **Android 4.1.2 (API 16)**, 480×800 | Install, login as Bob over the in-app TLS 1.2 client (platform EC provider), synced chat list with the message sent from 4.4.2. Build 5: received a 3000×2250 photo message, opened the chat, opened the photo in the viewer and returned to the chat without a crash. |
| **Android 2.3.7 (API 10)**, 320×480 | Install, launch, login as Alice over the in-app TLS 1.2 client (pure-Java crypto), synced chat list showing the message sent from Android 4.4.2, opened a chat (messages render and typing works) and a profile, and opened every Settings, Status, Group and Contacts screen without crashes. Build 4: text send and voice-note record/send complete in seconds, the pending clock is 12 dp, voice upload works when the network returns (Findings 5–6). Build 5: 800×600 and 3000×2250 photo messages are drawn in the chat and open in the viewer without a crash (Finding 8); the chat header has no call buttons, Settings/Notifications say "new messages", the profile shows a single Message button, and the home screen (top bar and tab labels) rendered completely on the last boot. Build 6: a received voice message and an own recorded voice message download, play and pause (progress 0:00 → 0:04 of 0:05, pause icon, seek bar seen in screenshots; no MediaPlayer error), a 5.5 MB MP4 video with an app-private cached file plays with video frames and controls, and the 3000×2250 photo still opens (Finding 9). **Emulator quirk:** the full-screen photo viewer window captures as black in emulator screenshots even though it works; check real Gingerbread hardware for visuals. |

Not verified yet (be aware before you rely on it):

- API 8 – 9 (Froyo), 11 – 15, 17 – 18, 20 – 21: no emulator run in this session. The APK is built for API 8+ and old-version guards are in the code, but these versions are untested.
- No physical old phone was used. A real Android 2.3 phone reported slow sending, a big pending clock, a voice-note crash, a photo crash and voice messages that only showed "network error". The slow send, the pending clock, the photo crash and the voice playback (Finding 9) are fixed and checked on the API 10 emulator; the voice-note crash did not reproduce there (hardening added, see Findings 7–8). Emulators have no real audio output, so voice and video were checked by progress, state and logcat, not by ear.
- Media picking, status publishing, group admin actions, notifications and phone contact sync are implemented and the backend is covered by the smoke test, but they were not clicked through in the emulator UI in this session. Voice-note record, send, playback (received and own) and pause, opening photo messages and video playback were clicked through on the API 10 emulator; opening a 3000×2250 photo was also checked on the API 16 emulator, and voice playback on the API 22 emulator.
- Video status playback in the status viewer uses the same new `VideoSurface` player as message videos, but a video status was not published or watched on the emulator.

Not verified in this session (0.2.0): no Android phone or emulator, no Windows phone or emulator and
no Windows build machine were available here. The 0.2.0 old-phone APK, VYNK Modern APK and the
Windows 0.2.0 bundle were compiled (locally and by CI) and their package details and signatures
were checked, but none of the 0.2.0 changes (VYNK Modern install and sync service, Android 13+
notification permission, edge-to-edge insets, in-chat search, Windows cache/notifications/group
info/status features) were run on a device. The notes below describe the earlier 0.1.0 testing.

More detail: [`docs/COMPATIBILITY.md`](docs/COMPATIBILITY.md), [`docs/ANDROID-MODERN.md`](docs/ANDROID-MODERN.md) and [`docs/WINDOWS.md`](docs/WINDOWS.md).

## Project layout

```
app/src/main/java/com/vynk/app/
  auth/          login, register, recovery, session handling
  contacts/      contacts, search, phone hashing/sync
  database/      SQLite database, stores, sync store
  groups/        group creation, members, group info
  media/         image/video viewers, voice player, file actions, GIF view
  messaging/     chats, chat screen, outbox, sync manager, typing
  networking/    HTTPS client, in-app TLS 1.2 client for Android 2.2 – 4.4 (tls/), Supabase config, API exceptions
  notifications/ sync service, alarms, boot receiver, notification manager
  profiles/      profile and profile editing
  settings/      appearance, notifications, privacy, blocked, storage, about
  status/        status list, viewer, composer, audience picker
  ui/            theme palette, base activities, shell, widgets
  util/          JSON, prefs, time, tasks, errors
supabase/        SQL migrations (schema, RLS, RPC, storage, mutations)
modern/          VYNK Modern Gradle project for Android 6 - 17 (uses the shared app/src/main sources)
windows/         Windows 10 Mobile UWP app (C# + XAML) and its signing certificate
scripts/         backend smoke test generator
docs/            assets, screenshots, setup, compatibility, modern Android and Windows notes
dist/            built APKs and Windows bundle for version 0.2.0
```

## License

MIT. See [LICENSE](LICENSE).

VYNK — STAY CONNECTED.
