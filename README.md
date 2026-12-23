<p align="center">
  <img src="docs/assets/logo.png" alt="VYNK logo" width="160" height="160">
</p>

<h1 align="center">VYNK 0.1.0</h1>
<p align="center"><b>STAY CONNECTED.</b><br>A complete WhatsApp-style messaging app for old Android phones, Android 2.2 (Froyo) to Android 5.1 (Lollipop).</p>

VYNK is one app for the old Android community. It has private and group chat, pictures, voice messages,
files, 24-hour statuses, contacts, profiles, blocking and reporting, privacy controls, notifications
without Google Play Services, a dark and a light theme, and real voice and video calling on top of
Supabase and an optional self-hosted relay for call audio.

## Download

| File | Use |
| --- | --- |
| [`dist/Vynk-0.1.0.apk`](dist/Vynk-0.1.0.apk) | Release build. Install this one on a phone. |
| [`dist/Vynk-0.1.0-debug.apk`](dist/Vynk-0.1.0-debug.apk) | Debug build for testing. |

Both files come from the same source. They report `versionName 0.1.0`, `minSdkVersion 8`, `targetSdkVersion 22`.

The files in `dist/` are built from this repository. CI (`.github/workflows/android.yml`) builds the same two APKs and uploads them as the artifact `vynk-0.1.0-apk`.

> **Before you install:** the default build talks to Supabase directly on every supported Android version,
> with no helper server and no hosting. Android 5.0 and newer use the system TLS stack; Android 2.2 – 4.4 use
> a TLS 1.2 client built into the app (see [Old Android versions and TLS](#old-android-versions-and-tls)).
> Voice and video calls need the optional VYNK call relay (`VYNK_RTC_GATEWAY_URL`); without it the app shows
> a clear message for calls instead of pretending to connect.

## Supported Android versions

| Android | API | Direct Supabase | How |
| --- | --- | --- | --- |
| 2.2 – 3.2 | 8 – 13 | Yes (tested on 2.3.7) | In-app TLS 1.2 client, pure-Java crypto |
| 4.0 | 14 – 15 | Yes | In-app TLS 1.2 client with the platform EC provider |
| 4.1 – 4.4 | 16 – 19 | Yes (tested on 4.1.2 and 4.4.2) | In-app TLS 1.2 client with the platform EC provider |
| 5.0 – 5.1 | 20 – 22 | Yes (tested on 5.1.1) | System TLS stack |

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
- Pin, archive, mute, mark as read/unread. Unread counters. Typing indicators.
- Offline outbox: messages are saved to SQLite first, sent when the network returns, kept across restarts, and protected against duplicates by a client UUID.
- Messages are stored in Supabase, so the same account sees the same history on another device and paging loads older messages in chunks.

**Media, voice notes, files**
- Pick JPEG/PNG/GIF pictures, preview, compress when large, send in private and group chats. GIFs animate on devices that support `android.graphics.Movie`.
- Voice messages: record, cancel, send; playback with play/pause, seek bar and duration. AMR recording, with a WAV fallback path.
- Documents (PDF, DOC/DOCX, XLS/XLSX, TXT, ZIP), audio and video attachments, with in-app image viewer and video player.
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
- Viewed/unviewed state, viewer list for your own status, delete your own status.
- Audience: all contacts, selected contacts, or all contacts except selected people. Enforced in the database.

**Calling**
- Real call signalling in Supabase (`start_call`, `respond_call`, `end_call`, `calls` table) for voice and video calls.
- Real-time media: PCMU (G.711) RTP, 8 kHz, 20 ms frames, over a UDP relay allocated by the optional VYNK call relay. Works on every API level from 8, no WebRTC library needed.
- Voice call screen: mute, speaker, duration, connection state. Incoming call screen with accept/decline, ring vibration, and a notification when the app is in the background.
- Video call screen: same audio path, live local camera preview, camera flip where the phone has a front camera.
- **Limitation:** video calls do not transmit the other person's video in 0.1.0. The preview is local and the voice is live. The screen says this too.
- **Limitation:** calls need `VYNK_RTC_GATEWAY_URL` at build time. Without it the app says the call relay is not configured.

**Notifications, privacy, safety**
- Message, group, missed-call and incoming-call notifications with sound, vibration and preview toggles. No Play Services needed.
- Blocking and reporting: blocks are enforced by RLS and RPCs on the server, so a modified client cannot bypass them. Reports go to a `reports` table with a moderation flag (`is_moderator`).
- Privacy controls: last seen, online state, profile visibility, read receipts, status audience.
- Connections use HTTPS with normal certificate and hostname checks. TLS verification is never disabled.

**Settings**
- Appearance: dark (default) or light theme, four chat wallpapers.
- Notifications: sound, vibration, message preview, sync interval, background sync on/off.
- Privacy, blocked accounts, storage (clear cached media), change password, About (logo, version 0.1.0, GitHub link, legal text).

## What is honest about security

VYNK 0.1.0 does **not** implement end-to-end encryption and does not claim to. Messages are encrypted in transit (TLS) and protected by Supabase Row Level Security, so only conversation members can read them. Android 2.2 – 4.4 do not trust the current Supabase root CA (GTS Root R4) and cannot negotiate TLS 1.2 with AES-GCM, so the app carries its own TLS 1.2 client for those versions. It pins GTS Root R4, checks the host name, validity dates and every certificate signature, and never disables verification. If Supabase changes its certificate authority, the pinned root in the app must be updated.

## Screenshots

| Chats (Android 5.1) | Chat | Contacts | Status |
| --- | --- | --- | --- |
| ![Chats](docs/screenshots/screen_chats.png) | ![Chat](docs/screenshots/screen_chat.png) | ![Contacts](docs/screenshots/screen_contacts.png) | ![Status](docs/screenshots/screen_status.png) |

| Settings | Light theme | Call (Android 4.4.2) | Android 2.3.7 |
| --- | --- | --- | --- |
| ![Settings](docs/screenshots/screen_settings.png) | ![Light theme](docs/screenshots/screen_light-chats.png) | ![Call](docs/screenshots/screen_call-connected.png) | ![Gingerbread](docs/screenshots/screen_gingerbread-chats.png) |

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

Android 5.0+ uses the normal system TLS stack. Calls still need the optional UDP call relay in
[`gateway/`](gateway/README.md), which no longer proxies app traffic.

Build (no extra settings for accounts and messaging; `VYNK_RTC_GATEWAY_URL` is only for calls):

```bash
./gradlew assembleRelease
# optional, for voice/video call audio:
./gradlew assembleRelease -PVYNK_RTC_GATEWAY_URL=https://relay.example.com
```

Deployment steps for the call relay (Caddy for automatic HTTPS, systemd unit, environment variables) are in [`gateway/README.md`](gateway/README.md).

## Backend setup

- Supabase project: `https://byfeumokioaxkithjkao.supabase.co` (project `byfeumokioaxkithjkao`).
- Migrations: [`supabase/migrations/`](supabase/migrations) create the schema, Row Level Security policies for every table, RPC functions, the private storage buckets (`avatars`, `media`, `statuses`) with their policies, and the mutation RPCs.
- The APK contains only the public anon key. The service-role key is never in the APK or in this repository.
- `scripts/backend-smoke-test.sh` tests auth, RLS, RPCs and storage against a live project (121 checks).

See [`docs/SETUP.md`](docs/SETUP.md) for the full Supabase setup and the optional call relay, including the email confirmation setting and the recovery email template.

### Demo accounts (test data in the live project)

| User | Email | Password |
| --- | --- | --- |
| Alice | `alice.vynk@vynkapp.dev` | `VynkTest#2026` |
| Bob | `bob.vynk@vynkapp.dev` | `VynkTest#2026` |
| Carol | `carol.vynk@vynkapp.dev` | `VynkTest#2026` |

These are throw-away test users. Do not use real data on them.

## Build from source

Requirements: JDK 11, Android SDK Platform 30 and Build-Tools 30.0.3, and the Gradle wrapper (Gradle 7).

```bash
export JAVA_HOME=/path/to/jdk-11
export ANDROID_HOME=/path/to/android-sdk
./gradlew assembleDebug     # app/build/outputs/apk/debug/app-debug.apk
./gradlew assembleRelease   # app/build/outputs/apk/release/app-release.apk
```

Backend build settings can also be given as Gradle properties or environment variables:
`VYNK_SUPABASE_URL`, `VYNK_SUPABASE_ANON_KEY`, and `VYNK_RTC_GATEWAY_URL` (calls only).
For a production signing key set `VYNK_KEYSTORE_FILE`, `VYNK_KEYSTORE_PASSWORD`, `VYNK_KEY_ALIAS`, `VYNK_KEY_PASSWORD`.
Without a keystore the release APK is signed with the debug key so that it installs on old phones.

## Compatibility testing (what was actually run)

Tested on Android emulators (x86, KVM) with the real Supabase backend:

| Version | Result |
| --- | --- |
| **Android 5.1.1 (API 22)**, 480×800 | Install, launch, login as Alice, session restore after restart, all four tabs, synced chats and groups, open chat with history, send text (✓ sent, synced to the Android 4.4 device), dark/light theme switching and wallpapers, screenshots. |
| **Android 4.4.2 (API 19)**, 480×800 | No gateway. Install, login as Bob over the in-app TLS 1.2 client, synced chat list, user search, profile, open chat with history, send text (stored in Supabase and visible on the 2.3.7 and 4.1.2 emulators). Earlier, with the local relay build: **real voice call** (`/rtc/prepare`, `start_call`, callee accepted, "Connected · 00:05", RTP packets flowed both ways through the relay). |
| **Android 4.1.2 (API 16)**, 480×800 | No gateway. Install, login as Bob over the in-app TLS 1.2 client (platform EC provider), synced chat list with the message sent from 4.4.2. |
| **Android 2.3.7 (API 10)**, 320×480 | No gateway. Install, launch, login as Alice over the in-app TLS 1.2 client (pure-Java crypto), synced chat list showing the message sent from Android 4.4.2, opened a chat (messages render and typing works) and a profile, and opened every Settings, Status, Group and Contacts screen without crashes. Build 4: text send and voice-note record/send complete in seconds, the pending clock is 12 dp, voice upload works when the network returns (Findings 5–6). **Known display issue:** the top bar and the bottom tab labels did not draw on the home screen of this emulator; chat and profile headers draw correctly. Not diagnosed yet; check on a real Gingerbread phone. |

Not verified yet (be aware before you rely on it):

- API 8 – 9 (Froyo), 11 – 15, 17 – 18, 20 – 21: no emulator run in this session. The APK is built for API 8+ and old-version guards are in the code, but these versions are untested.
- No physical old phone was used. Emulators have no real audio hardware; call audio quality and voice-note recording were not heard, only the signalling and the RTP flow were verified. A real Android 2.3 phone reported slow sending, a big pending clock and a voice-note crash; the first two are fixed and checked on the API 10 emulator, the voice-note crash did not reproduce on the emulator (hardening added, see Finding 7).
- Media picking, status publishing, group admin actions, notifications and phone contact sync are implemented and the backend is covered by the smoke test, but they were not clicked through in the emulator UI in this session. Voice-note record, send, pending state and upload were clicked through on the API 10 emulator.
- A public call relay was not deployed here. The relay's self-test passes (26 checks); the call path was tested on 4.4.2 against a local relay before the in-app TLS client replaced the TLS proxy.
- Video calls: remote video is not transmitted (see Calling).

More detail: [`docs/COMPATIBILITY.md`](docs/COMPATIBILITY.md).

## Project layout

```
app/src/main/java/com/vynk/app/
  auth/          login, register, recovery, session handling
  calling/       call manager, call screen, PCMU codec, RTP, camera preview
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
gateway/         Optional Node.js call relay (UDP RTP); no longer proxies app traffic
supabase/        SQL migrations (schema, RLS, RPC, storage, mutations)
scripts/         backend smoke test generator
docs/            assets, screenshots, setup and compatibility notes
dist/            built APKs for version 0.1.0
```

## License

MIT. See [LICENSE](LICENSE).

VYNK — STAY CONNECTED.
