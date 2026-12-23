<p align="center">
  <img src="docs/assets/logo.png" alt="VYNK logo" width="160" height="160">
</p>

<h1 align="center">VYNK 0.1.0</h1>
<p align="center"><b>STAY CONNECTED.</b><br>A complete WhatsApp-style messaging app for old Android phones, Android 2.2 (Froyo) to Android 5.1 (Lollipop).</p>

VYNK is one app for the old Android community. It has private and group chat, pictures, voice messages,
files, 24-hour statuses, contacts, profiles, blocking and reporting, privacy controls, notifications
without Google Play Services, a dark and a light theme, and real voice and video calling on top of
Supabase and a small self-hosted media gateway.

## Download

| File | Use |
| --- | --- |
| [`dist/Vynk-0.1.0.apk`](dist/Vynk-0.1.0.apk) | Release build. Install this one on a phone. |
| [`dist/Vynk-0.1.0-debug.apk`](dist/Vynk-0.1.0-debug.apk) | Debug build for testing. |

Both files come from the same source. They report `versionName 0.1.0`, `minSdkVersion 8`, `targetSdkVersion 22`.

The files in `dist/` are built from this repository. CI (`.github/workflows/android.yml`) builds the same two APKs and uploads them as the artifact `vynk-0.1.0-apk`.

> **Before you install:** the default build talks to Supabase directly. That works on Android 5.0 and newer.
> Android 2.2 – 4.4 needs the VYNK HTTPS gateway, and calls need the VYNK media gateway. See
> [Gateway and old Android versions](#gateway-and-old-android-versions). The default build shows a clear
> message for calls instead of pretending to connect.

## Supported Android versions

| Android | API | Direct Supabase | Needs HTTPS gateway |
| --- | --- | --- | --- |
| 2.2 – 3.2 | 8 – 13 | No (no TLS 1.2) | Yes |
| 4.0 | 14 – 15 | No (TLS 1.0 only before 4.1) | Yes |
| 4.1 – 4.4 | 16 – 19 | No (no AES-GCM cipher suites; tested on 4.4.2) | Yes |
| 5.0 – 5.1 | 20 – 22 | Yes | No |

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
- Real-time media: PCMU (G.711) RTP, 8 kHz, 20 ms frames, over a UDP relay allocated by the VYNK gateway. Works on every API level from 8, no WebRTC library needed.
- Voice call screen: mute, speaker, duration, connection state. Incoming call screen with accept/decline, ring vibration, and a notification when the app is in the background.
- Video call screen: same audio path, live local camera preview, camera flip where the phone has a front camera.
- **Limitation:** video calls do not transmit the other person's video in 0.1.0. The preview is local and the voice is live. The screen says this too.
- **Limitation:** calls need `VYNK_RTC_GATEWAY_URL` at build time. Without it the app says the call gateway is not configured.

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

VYNK 0.1.0 does **not** implement end-to-end encryption and does not claim to. Messages are encrypted in transit (TLS) and protected by Supabase Row Level Security, so only conversation members can read them. The optional HTTPS gateway terminates TLS for old devices and forwards to Supabase; it does not log tokens or message bodies.

## Screenshots

| Chats (Android 5.1) | Chat | Contacts | Status |
| --- | --- | --- | --- |
| ![Chats](docs/screenshots/screen_chats.png) | ![Chat](docs/screenshots/screen_chat.png) | ![Contacts](docs/screenshots/screen_contacts.png) | ![Status](docs/screenshots/screen_status.png) |

| Settings | Light theme | Call (Android 4.4.2) | Android 2.3.7 |
| --- | --- | --- | --- |
| ![Settings](docs/screenshots/screen_settings.png) | ![Light theme](docs/screenshots/screen_light-chats.png) | ![Call](docs/screenshots/screen_call-connected.png) | ![Gingerbread](docs/screenshots/screen_gingerbread-chats.png) |

The screenshots show a live Supabase project with test data, not mock-ups.

## Gateway and old Android versions

The gateway lives in [`gateway/`](gateway/README.md). It is a zero-dependency Node.js service with two jobs:

1. **HTTPS compatibility proxy** (`/sb/*` → Supabase). Android 2.2 – 4.4 cannot talk to Supabase directly: 2.2 – 4.0 has no TLS 1.2, and 4.1 – 4.4 only offers CBC cipher suites while Supabase requires AES-GCM. The gateway accepts those devices over HTTPS (with a valid certificate) and forwards to Supabase over TLS 1.2+.
2. **Call gateway** (`/rtc/prepare` + UDP relay). It checks the Supabase access token, allocates a pair of UDP ports and relays PCMU RTP between caller and callee.

Build with the gateway addresses:

```bash
./gradlew assembleRelease \
  -PVYNK_GATEWAY_URL=https://gateway.example.com/sb \
  -PVYNK_RTC_GATEWAY_URL=https://gateway.example.com
```

`VYNK_GATEWAY_URL` is used on API 8 – 19 (the `/sb` suffix is required). `VYNK_RTC_GATEWAY_URL` is used for calls on every version. When `VYNK_RTC_GATEWAY_URL` is empty, the app derives it from `VYNK_GATEWAY_URL` without the `/sb` suffix. Nothing in the APK requires a gateway on Android 5.0+ if you only need messaging.

Deployment steps for the gateway (Caddy for automatic HTTPS, systemd unit, environment variables) are in [`gateway/README.md`](gateway/README.md).

## Backend setup

- Supabase project: `https://byfeumokioaxkithjkao.supabase.co` (project `byfeumokioaxkithjkao`).
- Migrations: [`supabase/migrations/`](supabase/migrations) create the schema, Row Level Security policies for every table, RPC functions, the private storage buckets (`avatars`, `media`, `statuses`) with their policies, and the mutation RPCs.
- The APK contains only the public anon key. The service-role key is never in the APK or in this repository.
- `scripts/backend-smoke-test.sh` tests auth, RLS, RPCs and storage against a live project (121 checks).

See [`docs/SETUP.md`](docs/SETUP.md) for the full Supabase and gateway setup, including the email confirmation setting and the recovery email template.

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
`VYNK_SUPABASE_URL`, `VYNK_SUPABASE_ANON_KEY`, `VYNK_GATEWAY_URL`, `VYNK_RTC_GATEWAY_URL`.
For a production signing key set `VYNK_KEYSTORE_FILE`, `VYNK_KEYSTORE_PASSWORD`, `VYNK_KEY_ALIAS`, `VYNK_KEY_PASSWORD`.
Without a keystore the release APK is signed with the debug key so that it installs on old phones.

## Compatibility testing (what was actually run)

Tested on Android emulators (x86, KVM) with the real Supabase backend:

| Version | Result |
| --- | --- |
| **Android 5.1.1 (API 22)**, 480×800 | Install, launch, login as Alice, session restore after restart, all four tabs, synced chats and groups, open chat with history, send text (✓ sent, synced to the Android 4.4 device), dark/light theme switching and wallpapers, screenshots. |
| **Android 4.4.2 (API 19)**, 480×800 | Direct connection fails with an SSL handshake error. Root cause found: Android 4.4 offers only CBC cipher suites, Supabase requires AES-GCM. With a local gateway build: login, synced chat list (message from the Android 5.1 device visible), and a **real voice call**: `/rtc/prepare`, `start_call`, callee accepted, screen showed "Connected · 00:05" with Mute / Speaker / End, and RTP packets flowed both ways through the relay (25,518 packets from the emulator were received by the other side). |
| **Android 2.3.7 (API 10)**, 320×480 | Install, launch, login screen renders, login through the local gateway succeeds, chat list shows synced data. **Known display issue:** the top bar and the bottom tab labels did not draw in this emulator. This is not yet diagnosed; check on a real Gingerbread phone. |

Not verified yet (be aware before you rely on it):

- API 8 – 9 (Froyo), 11 – 18, 20 – 21: no emulator run in this session. The APK is built for API 8+ and old-version guards are in the code, but these versions are untested.
- No physical old phone was used. Emulators have no real audio hardware; call audio quality and voice-note recording were not heard, only the signalling and the RTP flow were verified.
- Media picking, voice-note recording, status publishing, group admin actions, notifications and phone contact sync are implemented and the backend is covered by the smoke test, but they were not clicked through in the emulator UI in this session.
- A public HTTPS gateway was not deployed here. The gateway was tested locally; its self-test passes (26 checks).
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
  networking/    HTTPS client, TLS 1.2 helper, Supabase config, API exceptions
  notifications/ sync service, alarms, boot receiver, notification manager
  profiles/      profile and profile editing
  settings/      appearance, notifications, privacy, blocked, storage, about
  status/        status list, viewer, composer, audience picker
  ui/            theme palette, base activities, shell, widgets
  util/          JSON, prefs, time, tasks, errors
gateway/         Node.js HTTPS compatibility proxy + RTP relay
supabase/        SQL migrations (schema, RLS, RPC, storage, mutations)
scripts/         backend smoke test generator
docs/            assets, screenshots, setup and compatibility notes
dist/            built APKs for version 0.1.0
```

## License

MIT. See [LICENSE](LICENSE).

VYNK — STAY CONNECTED.
