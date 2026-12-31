<p align="center">
  <img src="docs/assets/logo.png" alt="VYNK logo" width="160" height="160">
</p>

<h1 align="center">VYNK 0.2.0</h1>
<p align="center"><b>STAY CONNECTED.</b><br>A complete WhatsApp-style messaging app for old Android phones (Android 2.2 - 5.1), modern Android phones (Android 6 - 17) and Windows 10 Mobile.</p>

VYNK has private and group chat, pictures, voice messages, video, files, 24-hour statuses, contacts, profiles, blocking and reporting, privacy controls, notifications without Google Play Services, a local history cache on Windows, and a dark and a light theme. Everything runs on Supabase directly.

## Download (release v0.2.0)

All files are attached to the [v0.2.0 release](https://github.com/mrmaqex/VYNK/releases/tag/v0.2.0).

| File | Use |
| --- | --- |
| [`Vynk-0.2.0.apk`](https://github.com/mrmaqex/VYNK/releases/download/v0.2.0/Vynk-0.2.0.apk) | Old-phone release build (Android 2.2 - 5.1). Install this one on old phones. |
| [`Vynk-0.2.0-debug.apk`](https://github.com/mrmaqex/VYNK/releases/download/v0.2.0/Vynk-0.2.0-debug.apk) | Old-phone debug build for testing. |
| [`Vynk-0.2.0-modern.apk`](https://github.com/mrmaqex/VYNK/releases/download/v0.2.0/Vynk-0.2.0-modern.apk) | **VYNK Modern** release build (Android 6 - 17, for example a Realme GT 8 Pro on Android 16). |
| [`Vynk-0.2.0-modern-debug.apk`](https://github.com/mrmaqex/VYNK/releases/download/v0.2.0/Vynk-0.2.0-modern-debug.apk) | VYNK Modern debug build for testing. |
| [`Vynk-0.2.0-windows.appxbundle`](https://github.com/mrmaqex/VYNK/releases/download/v0.2.0/Vynk-0.2.0-windows.appxbundle) | Windows 10 Mobile / Windows 10 app bundle (ARM, x86, x64), for the Lumia 930 on build 15254. |
| [`Vynk.Windows.cer`](https://github.com/mrmaqex/VYNK/releases/download/v0.2.0/Vynk.Windows.cer) | Signing certificate the phone must trust before installing the Windows bundle. |
| [`Vynk-0.2.0-windows-dependencies.zip`](https://github.com/mrmaqex/VYNK/releases/download/v0.2.0/Vynk-0.2.0-windows-dependencies.zip) | Framework packages for the Windows bundle (only if the phone reports a missing dependency). |

| App | Package | Version | minSdk | targetSdk | Label |
| --- | --- | --- | --- | --- | --- |
| Old-phone app | `com.vynk.app` | `0.2.0` (versionCode 8) | 8 (Android 2.2) | 22 (Android 5.1) | VYNK |
| VYNK Modern | `com.vynk.app.modern` | `0.2.0` (versionCode 8) | 23 (Android 6) | 37 (Android 17) | VYNK Modern |
| Windows app | `Vynk.Windows` | `0.2.0.0` | Windows 10 Mobile 10.0.10240 | - | VYNK |

VYNK Modern installs **beside** the old-phone app (different package name). Both apps use the same
account, chats, groups and statuses on the server.

SHA-256 of the release files:
- `Vynk-0.2.0.apk`: `2409fa2be5c14906ac1c1ed99ed7cb09334d3e846b70d95fa678919c378be8c0` (522,409 bytes)
- `Vynk-0.2.0-modern.apk`: `806c516c532213dbe13cf3122862e7a88380ff8d260650aa8f0a7f8f24238201` (960,357 bytes)
- `Vynk-0.2.0-windows.appxbundle`: `e21adb58b5829ac65fe5f529f9e4d490d96bf0c4899bc77f09f8f94b0d0d30bf` (2,743,658 bytes)
- debug APKs: `d69ef1f135355fa20ad1ab094cdacceff1af7aa65fe7368a6b2babe296c074a7` (old-phone), `e4543cb0cc2743075c04f0de5a2f2033f77891641f2a941000734e4efcea7016` (Modern)

> **Where the 0.2.0 source is:** the 0.2.0 code (`modern/`, the upgraded `windows/` app, the updated
> README and docs) is on tag [`v0.2.0`](https://github.com/mrmaqex/VYNK/tree/v0.2.0) and the work
> branch `freebuff/f51d65328a4eb3899d1ae0a5`. It is not merged into `main`; `main` keeps the 0.1.0
> source tree. Release notes: [v0.2.0](https://github.com/mrmaqex/VYNK/releases/tag/v0.2.0). Older
> builds: [v0.1.0](https://github.com/mrmaqex/VYNK/releases/tag/v0.1.0).

## What is new in 0.2.0

**VYNK Modern - separate app for Android 6 - 17 (including Android 10 - 17)**
- New Gradle project `modern/` (AGP 9.5.3, Gradle 9.9.4, JDK 17, compileSdk/targetSdk 37, Java 11). It compiles the shared `app/src/main` Java and resources, has package `com.vynk.app.modern` and label \"VYNK Modern\", and installs beside the old-phone app.
- Android 13+ notification permission and notification channels for each sound/vibrate mode; Android 14 receiver flag; Android 15+ edge-to-edge insets; `content://` file sharing through a FileProvider; foreground `dataSync` sync service plus a JobScheduler periodic job; `allowBackup=false`.

**Android 0.2.0 (old-phone app and VYNK Modern)**
- **In-chat search:** the search button in a chat opens a search bar and lists saved messages of that chat that contain the text (newest first, up to 100). Closing search returns to the chat.
- Sending works when background sync is switched off.
- File opening runs on the main thread, so documents and media open on newer Android.
- Unsent drafts are cleared on sign-out. Version 0.2.0 on splash, login footer and About; versionCode 8.

**Windows 10 Mobile 0.2.0 (Windows Phone look kept)**
- **Local history cache:** chats, the newest 200 messages per chat, profiles, contacts, blocks and the sync cursor are saved to `history_<user>.json`; chats show at once, also offline; removed on sign-out.
- **Toast notifications (while VYNK is open):** new message toasts, skipped for muted chats and the open chat; settings for toasts, sound and message preview. No push service and no background task; sync polls every 4 seconds in the foreground.
- **Chat list actions:** pin/unpin, mute/unmute, archive, mark read/unread; new archived chats page; search box.
- **Chat:** drafts, in-chat search with jump to message, video messages with an in-app player, document and audio attachments, open documents/audio in the phone app, forward video and documents, group info from the chat header.
- **Groups:** group info page - members with roles, add/remove members, make/remove admins, edit name/description, change group photo, leave group.
- **Statuses:** video statuses, audience privacy (all, selected, excluded), viewer list, reply to a status, auto-advance with progress bar, video playback.
- **Settings and account:** privacy controls, blocked accounts with unblock, change password, forgot password, clear cached media, notification toggles, version 0.2.0.
- **Profiles:** favorite/unfavorite and report a user.

**Not verified on a device:** no Android phone, Android emulator, Windows phone or Windows emulator was available in this session. Both Android apps were built locally and by CI; the Windows bundle was built by CI. Package details and signatures were checked and the bundle contents (version 0.2.0.0, ARM/x86/x64) were verified, but none of the 0.2.0 changes were clicked through on a Realme GT 8 Pro, on old Android phones or on the Lumia 930. See the docs on tag `v0.2.0`: [docs/ANDROID-MODERN.md](https://github.com/mrmaqex/VYNK/blob/v0.2.0/docs/ANDROID-MODERN.md) and [docs/WINDOWS.md](https://github.com/mrmaqex/VYNK/blob/v0.2.0/docs/WINDOWS.md).

## Supported Android versions

| Android | API | Direct Supabase | How |
| --- | --- | --- | --- |
| 2.2 - 3.2 | 8 - 13 | Yes (tested on 2.3.7) | In-app TLS 1.2 client, pure-Java crypto |
| 4.0 | 14 - 15 | Yes | In-app TLS 1.2 client with the platform EC provider |
| 4.1 - 4.4 | 16 - 19 | Yes (tested on 4.1.2 and 4.4.2) | In-app TLS 1.2 client with the platform EC provider |
| 5.0 - 5.1 | 20 - 22 | Yes (tested on 5.1.1) | System TLS stack |
| 6 - 17 | 23 - 37 | Yes (not yet run on a device) | **VYNK Modern** app, system TLS stack |

No helper server, no proxy and no hosting server is needed for accounts, chats, media or statuses.

## Features

- **Accounts and profiles:** email + username + password registration, login, session restore, logout, password recovery by email code, password change; profile with username, display name, bio, avatar, created date, online state and last seen; favorites and reporting.
- **Private and group chat:** text messages with sent/delivered/read ticks, reply, edit, delete, forward, copy, in-chat search; pin, archive, mute, mark read/unread; typing indicators; offline outbox; drafts.
- **Media:** pictures (JPEG/PNG/GIF/WebP), voice notes, documents (PDF, DOC/DOCX, XLS/XLSX, TXT, ZIP), audio and video attachments with in-app viewers and players.
- **Groups:** create groups with name, picture and members; admins add/remove members, promote/demote admins, edit group info and delete the group (Windows can add/remove members, change roles, edit name/description/photo and leave; deleting a group from Windows is not included).
- **Contacts and discovery:** contacts with online/last seen, favorites, add/remove contact, search users by username or display name, optional phone contact sync using SHA-256 hashes only.
- **Statuses:** text, picture and video statuses that expire after 24 hours; viewed/unviewed state, viewer list, delete own status, audience (all contacts, selected, excluded); replies.
- **Notifications, privacy, safety:** message notifications with sound, vibration and preview toggles (no Play Services); blocking and reporting enforced on the server; privacy controls for last seen, online, profile, read receipts and status audience; HTTPS with normal certificate and hostname checks.
- **Settings:** dark or light theme and four chat wallpapers; notification settings; privacy, blocked accounts, storage (clear cached media), change password, About.
- **Windows 10 Mobile:** UWP app (C# + XAML, no third-party libraries) with the Windows Phone 8.1 look - lowercase Pivot headers, phone theme and accent colour, round app-bar buttons. Works on Windows 10 Mobile build 10.0.10240 or newer (Lumia 930 on build 15254) and Windows 10 PCs; **not for Windows Phone 8.1**. Install steps are in [docs/WINDOWS.md](https://github.com/mrmaqex/VYNK/blob/v0.2.0/docs/WINDOWS.md).

## What is honest about security

VYNK does **not** implement end-to-end encryption and does not claim to. Messages are encrypted in transit (TLS) and protected by Supabase Row Level Security, so only conversation members can read them. Android 2.2 - 4.4 carry their own TLS 1.2 client (pinned GTS Root R4, host name, validity dates and every certificate signature checked; verification is never disabled). If Supabase changes its certificate authority, the pinned root in the app must be updated.

## Screenshots

| Chats (Android 5.1) | Chat | Contacts | Status |
| --- | --- | --- | --- |
| ![Chats](docs/screenshots/screen_chats.png) | ![Chat](docs/screenshots/screen_chat.png) | ![Contacts](docs/screenshots/screen_contacts.png) | ![Status](docs/screenshots/screen_status.png) |

| Settings | Light theme | Android 2.3.7 |
| --- | --- | --- |
| ![Settings](docs/screenshots/screen_settings.png) | ![Light theme](docs/screenshots/screen_light-chats.png) | ![Gingerbread](docs/screenshots/screen_gingerbread-chats.png) |

The screenshots show a live Supabase project with test data, not mock-ups.

## Old Android versions and TLS

Supabase only accepts TLS 1.2 (or newer) with AEAD cipher suites and serves a certificate from
Google Trust Services (`GTS Root R4` -> `GTS Intermediate WE6` -> `*.supabase.co`). Android 2.2 - 4.4
has no GCM cipher suites and Android 2.2 - 4.0 has no TLS 1.2 at all. VYNK solves this inside the
APK: on Android 2.2 - 4.4 every API call uses `com.vynk.app.networking.tls`, a small TLS 1.2 client
written in plain Java (ECDHE-ECDSA with AES-128-GCM, SHA-256, SNI, extended master secret, certificate
chain validation against the pinned GTS Root R4, AES-GCM/SHA-256/ECDSA/ECDH implemented in the app).
Android 5.0+ uses the normal system TLS stack. No helper server, proxy, gateway or relay is needed
on any version.

## Demo accounts (test data in the live project)

| User | Email | Password |
| --- | --- | --- |
| Alice | `alice.vynk@vynkapp.dev` | `VynkTest#2026` |
| Bob | `bob.vynk@vynkapp.dev` | `VynkTest#2026` |
| Carol | `carol.vynk@vynkapp.dev` | `VynkTest#2026` |

These are throw-away test users. Do not use real data on them.

## Build from source (tag `v0.2.0`)

Old-phone app (JDK 11, Android SDK Platform 30, Build-Tools 30.0.3, Gradle 6.7.1):

```bash
export JAVA_HOME=/path/to/jdk-11
export ANDROID_HOME=/path/to/android-sdk
./gradlew assembleDebug assembleRelease
```

VYNK Modern (JDK 17, Android SDK Platform 37, Build-Tools 36.0.0, Gradle 9.9.4):

```bash
export JAVA_HOME=/path/to/jdk-17
export ANDROID_HOME=/path/to/android-sdk
gradle -p modern assembleDebug assembleRelease
```

Windows bundle: Visual Studio 2022 with the UWP workload and Windows 10 SDK 10.0.19041.0 (see
[docs/WINDOWS.md](https://github.com/mrmaqex/VYNK/blob/v0.2.0/docs/WINDOWS.md) and
`.github/workflows/windows.yml`).

## Compatibility testing (what was actually run)

The 0.1.0 Android builds were tested on emulators (x86, KVM) with the real Supabase backend:

| Version | Result |
| --- | --- |
| **Android 5.1.1 (API 22)** | Install, launch, login as Alice, session restore, all four tabs, synced chats and groups, open chat with history, send text, dark/light theme and wallpapers; photo viewer; voice message record and playback. |
| **Android 4.4.2 (API 19)** | Install, login as Bob over the in-app TLS 1.2 client, synced chat list, user search, profile, open chat, send text (seen on the 2.3.7 and 4.1.2 emulators). |
| **Android 4.1.2 (API 16)** | Install, login as Bob over the in-app TLS 1.2 client (platform EC provider), synced chat list, photo message opened in the viewer. |
| **Android 2.3.7 (API 10)** | Install, launch, login over the pure-Java TLS client, synced chats, chat, profile, every Settings/Status/Group/Contacts screen; text send, voice record/send, photo messages, video playback. |

Not verified yet (be aware before you rely on it):
- API 8 - 9 (Froyo) and several 4.x versions were not run in an emulator; the APK is built for API 8+ with old-version guards but those versions are untested.
- No physical old phone was used for 0.1.0; later builds fixed the issues a real Android 2.3 phone reported.
- On the Windows side, 0.1.0 bundles 3 and 4 were tried on the Lumia 930 by the user (install, sign in, send and receive text/voice/photo messages).
- **0.2.0 was not run on any phone or emulator in this session** (see \"Not verified on a device\" above).

More detail: [docs/COMPATIBILITY.md](docs/COMPATIBILITY.md).

## Project layout

On tag `v0.2.0`:

```
app/src/main/java/com/vynk/app/   Android app sources shared by both Android apps (auth, contacts, database, groups, media, messaging, networking, notifications, profiles, settings, status, ui, util)
supabase/                         SQL migrations (schema, RLS, RPC, storage, mutations)
modern/                           VYNK Modern Gradle project for Android 6 - 17 (uses app/src/main)
windows/                          Windows 10 Mobile UWP app (C# + XAML) and its signing certificate
scripts/                          backend smoke test generator
docs/                             assets, screenshots, setup, compatibility, modern Android and Windows notes
dist/                             built APKs and Windows bundle for version 0.2.0
```

## License

MIT. See [LICENSE](LICENSE).

VYNK - STAY CONNECTED.
