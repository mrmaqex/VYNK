# VYNK 0.1.0 compatibility notes

These notes record what was actually tested, how, and what is still open. The tests used the Android
emulator (x86 images, KVM, headless) with the live Supabase project `byfeumokioaxkithjkao`.

## Test matrix

| Android | API | Emulator | Tested |
| --- | --- | --- | --- |
| 5.1.1 | 22 | 480×800, 240 dpi | Launch, login, session restore, 4 tabs, synced chats/groups, chat history, send text, receipts, dark/light theme, wallpapers, screenshots. Build 5 release APK: 3000×2250 photo opened in the viewer, full-screen photo + caption + back button seen in a screenshot, back returned to chat, no crash. Build 6: received and own voice messages play and pause (progress 0:00 → 0:01 of 0:05 and pause icon in screenshots) |
| 4.4.2 | 19 | 480×800, 240 dpi | Install, login as Bob over the in-app TLS 1.2 client, synced chat list, user search, profile, chat history, send text (stored in Supabase and visible on the 4.1.2 and 2.3.7 emulators) |
| 4.1.2 | 16 | 480×800, 240 dpi | Install, login as Bob over the in-app TLS 1.2 client (platform EC provider), synced chat list with the message from 4.4.2. Build 5: opened a chat with a 3000×2250 photo message and opened that photo in the viewer, back to the chat, no crash |
| 2.3.7 | 10 | 320×480, 160 dpi | Install, launch, login as Alice over the in-app TLS 1.2 client (pure-Java crypto), synced chat list showing the message from 4.4.2, opened a chat (messages render, typing works) and a profile, and opened all 14 secondary Settings/Status/Group/Contacts screens without crashes. Build 4: text send, voice-note record/send, pending clock size and upload timing re-checked (Findings 5–7). Build 5: 800×600 and 3000×2250 photo messages are drawn in the chat and open in the viewer without a crash (Finding 8); the chat header has no call buttons. Build 6: voice playback fixed (Finding 9), video plays, own voice record/send/play works. Known display issue on the home screen (see Finding 3) |
| 2.2, 3.x, 4.0–4.0.3, 4.1–4.3 (other), 5.0 | 8–9, 11–15, 17–18, 20–21 | — | Not run. Built for API 8+; not verified on a device. |

## Finding 1: TLS on Android 2.2 – 4.4

The Supabase endpoint only accepts TLS 1.2/1.3 with ECDSA certificates and AES-GCM (or ChaCha20)
cipher suites, and its chain is `*.supabase.co` → GTS Intermediate WE6 (P-384) → GTS Root R4 (P-384).
Android 2.2 – 4.0 has no TLS 1.2, Android 4.1 – 4.4 offers only CBC cipher suites with ECDSA, and
none of those versions trust GTS Root R4. The platform therefore cannot connect directly.

**Solution in the app (no helper server, no proxy, no hosting).** For `Build.VERSION.SDK_INT < 20`
the app swaps in its own TLS 1.2 client (`com.vynk.app.networking.tls`) through
`HttpsURLConnection.setSSLSocketFactory` + a `HostnameVerifier`:

- One cipher suite: `TLS_ECDHE_ECDSA_WITH_AES_128_GCM_SHA256` (P-256 ECDHE, AES-128-GCM, SHA-256),
  with SNI, `renegotiation_info`, `supported_groups`, `ec_point_formats`, signature algorithms
  `ecdsa_secp256r1_sha256` / `ecdsa_secp384r1_sha384`, and extended master secret.
- Certificate chain validation against the pinned GTS Root R4 certificate (`PinnedTrust`): leaf host
  name, validity dates, CA flags, path length, EKU and every ECDSA signature are checked. The pinned
  root is trusted by key; a cross-signed copy of the root sent by the server is accepted only when its
  subject and public key equal the pinned root.
- The handshake's `ServerKeyExchange` ECDSA signature is verified with the leaf public key.
- AES-128-GCM, SHA-256/SHA-384, ECDSA verification and ECDH are implemented in the package
  (`AesGcm`, `Sha2`, `Ec`, `Der`, `X509Cert`, `Tls12Engine`), all in plain Java with no Android imports.
- Android 5.0+ keeps the normal system TLS stack.

**Performance on old Android.** The first version verified all ECDSA signatures (P-384 chain and
P-256 server key) and did the ECDH key exchange with pure `BigInteger` math. That was fast on a
desktop (167 ms handshake) and on the Android 2.3.7 emulator, but on Android 4.4.2's Dalvik VM a
single handshake ran for minutes in `Ec.verifyEcdsa` and caused constant GC. `PlatformCrypto` now
uses the platform EC provider (`Signature`, `KeyFactory`, `KeyPairGenerator`, `KeyAgreement`) for
ECDSA verification and P-256 ECDH on Android 4.0+ (API 11+), which brought the 4.4.2 handshake down to
well under a second; the pure-Java `BigInteger` code remains as the fallback for Android 2.2 – 2.3.
The desktop test against the live endpoint (raw socket, `HttpsURLConnection` GET `/auth/v1/settings`,
POST `/auth/v1/token?grant_type=password`) still passes with the platform path.

A user on a real Android 2.3 phone still reported that messages took up to 10 minutes to send. The
remaining cost on Android 2.2 – 2.3 was the pure-Java `BigInteger` EC math, and a new TLS handshake
for nearly every request. Build 4 adds `FastEc` (limb-based Montgomery field arithmetic, Jacobian
coordinates, wNAF scalar multiplication with cached generator tables) for P-256 and P-384, a cache
of already verified certificate chains in `PinnedTrust`, HTTP keep-alive (connections are no longer
disconnected after each successful request), outbox flush before the sync pull, no typing requests
on API < 20, and profile refresh at most every 90 s on API < 20 (see Finding 6).

## Finding 2: calling removed in build 5

VYNK 0.1.0 first shipped with voice and video calls: call signalling RPCs (`start_call`,
`respond_call`, `end_call`, `post_call_signal`) and two tables (`calls`, `call_signals`) in Supabase,
plus an optional Node.js UDP relay in `gateway/` for call audio. A voice call was verified once on
Android 4.4.2 with a local relay (signalling, relay allocation, relay forwarding, PCMU RTP both
ways). Video calls never sent the other person's video.

Calling was removed in build 5 (`versionCode 5`): it was not useful enough and used Supabase quota
(call rows and signals written on every call, the call screen polling `vynk_sync` every 0.7 – 1.5 s,
and `expire_stale_calls()` run inside every sync).

- Removed from the app: the `calling/` package, the call icons in the chat header, the Voice/Video
  buttons on profiles, call and missed-call notifications, `CallStore`, the `CAMERA` and
  `MODIFY_AUDIO_SETTINGS` permissions and the camera features, the `VYNK_RTC_GATEWAY_URL` /
  `VYNK_GATEWAY_URL` build settings, and the `gateway/` directory.
- Migration `20261223000600_vynk_remove_calling.sql` recreates `vynk_sync` without the `calls` and
  `call_signals` fields and without the per-sync expire write, and drops the four call RPCs, their
  helper functions and both call tables. It was applied to the live project in build 6; a read-only
  check confirmed 0 call functions and 0 call tables remain and `vynk_sync` has no call fields.
- `SyncManager` sends the online `heartbeat` at most once per 30 s instead of on every sync, and the
  smoke test no longer has the 14 call checks (107 checks remain).

## Finding 3: Android 2.3.7 display issue

On the API 10 emulator Vynk installs, starts and logs in, and the chat list shows real data. On the first
builds the top bar (logo, VYNK title, search/add) and the bottom tab labels were not drawn on the home
screen; the tab icons, list and rows were. The same APK draws the full login screen, chat screen
(including its header) and profile screen correctly on the same emulator. On a later boot with build 5
the home screen rendered completely (title bar and tab labels included), so this looks like an
intermittent emulator rendering glitch (`-gpu guest`, headless) rather than an app bug. The full-screen
`ImageViewerActivity` window still captures as black on this emulator, even though its views are in the
view tree, its buttons work and no error is logged. Check on real Gingerbread hardware before trusting
API 10 screen captures of full-screen windows.

## Finding 4: Android 2.2 – 2.3 crash when opening a chat or a profile (fixed)

A user on a real Android 2.3 phone reported that Vynk crashed as soon as a chat was opened. The crash
was reproduced on the API 10 emulator:

```
java.lang.NoSuchMethodError: android.widget.ImageView.setAlpha
  at com.vynk.app.messaging.ChatActivity.updateInputState(ChatActivity.java:384)
```

`View.setAlpha(float)` exists only from Android 4.0 (API 11). `ChatActivity` used it on the attach
button and `ProfileActivity` on the Message button, so both screens crashed on Android 2.2 – 2.3.
The new helper `Ui.setAlpha(View, float)` calls `View.setAlpha` on API 11+ and applies the alpha to
the image or background drawable on older versions. After the fix the API 10 emulator opens a chat
(messages render, text can be typed), opens a profile, and opens all 14 other Settings, Status, Group
and Contacts activities without a crash.

## Finding 5: big pending clock on outgoing messages (fixed)

On the photos from the Android 2.3 phone the pending clock in outgoing bubbles was drawn very large
and made the bubble much bigger. Cause: `MessageAdapter` laid out the footer tick with
`WRAP_CONTENT`, but the clock is `drawable-nodpi/ic_clock.png`, a 64×64 px bitmap, so it rendered at
64 dp instead of 12 dp (the text ticks are small, so this only showed on pending and failed states).
The tick is now given an explicit 12 dp × 12 dp layout. Verified on the API 10 emulator: the pending
clock is the same small size as before the change (screenshot check with port 443 blocked).

## Finding 6: messages took minutes to send on Android 2.3 (fixed, verified on emulator)

Cause: on Android 2.2 – 4.4 every HTTPS request did a new TLS 1.2 handshake, and the chain
verification plus ECDH on Android 2.2 – 2.3 ran in pure `BigInteger` math on Dalvik (several scalar
multiplications on P-256 and P-384, plus three ECDSA verifications). Each sync also did several
requests (`vynk_sync`, `public_profiles`, `heartbeat`), typing sent extra requests, and the outbox
was flushed only after the sync pull. A message sat in the outbox while all of that ran.

Changes in build 4 (all in the app, no server):

- `networking/tls/FastEc`: P-256 and P-384 field arithmetic on 32-bit limbs (Montgomery
  multiplication), Jacobian coordinates, wNAF scalar multiplication (window 4) and cached generator
  tables; `Ec.multiply` and `Ec.verifyEcdsa` use it, the old `BigInteger` code stays as reference.
- `PinnedTrust` remembers up to 4 already verified certificate chains (exact raw bytes), so later
  handshakes skip the P-384 ECDSA chain signatures; host name, dates, CA flags, EKU and names are
  still checked every time, and the server key signature is still verified with the leaf key.
- `ApiClient` keeps successful connections open for reuse instead of calling `disconnect()`.
- `SyncManager` flushes the outbox first, then pulls; `TypingHelper` does nothing on API < 20;
  `public_profiles` is refreshed at most once every 90 s on API < 20.

Desktop test: P-256 multiply 1.06 ms, P-384 multiply 1.97 ms on the JVM; ECDH agreement and ECDSA
verification (good and tampered signatures) match the `BigInteger` reference.

Measured on the API 10 emulator after the change: first handshake 0.7 – 3.4 s (includes the first
chain verification), later handshakes 0.1 – 0.8 s; text message reaches the server in 0.2 – 1.2 s
after tapping send (previously tens of seconds per handshake); a 3 s voice note uploads and is
inserted in about 2 – 3 s total. The phone itself (real hardware, Froyo 8 – 9, 4.x) was not measured.

## Finding 7: voice-note crash reported on Android 2.3 (not reproduced, hardened)

A user reported that sending a voice recording crashes the app on the Android 2.3 phone. On the API 10
emulator the whole flow ran without a crash: open chat, tap mic, record, send, pending bubble with
clock while the network is blocked, upload when the network returns, replay the bubble. No
`FATAL EXCEPTION` appeared. The phone's crash log was not available, so the root cause is unknown.

Hardening added in build 4 for the voice path:

- `MediaRecorder` error listener: a microphone/encoder error cancels the recording with a toast
  instead of propagating.
- Saving the recording (insert into SQLite, refresh the list, kick the sync) is wrapped in
  try/catch with a toast; the old code had no guard there.
- Local playback (`VoicePlayer`): `MediaPlayer` error listener, the player is released when
  `prepare()` fails, the ticker checks the ready flag, and `ChatActivity.onVoiceState` is guarded.

This is not a confirmed fix. If the phone still crashes, note the exact step (tapping the mic,
tapping send after recording, or tapping the bubble) and, if possible, the logcat stack trace.

## Finding 8: crash when opening a photo on Android 2.3 (fixed in build 5)

A user on the Android 2.3 phone reported that opening a photo crashed the app again. The crash was
reproduced on the API 10 emulator as soon as a large (3000×2250) photo message arrived in a chat:

```
java.lang.NoSuchElementException
  at java.util.LinkedHashMap$LinkedHashIterator.nextEntry(LinkedHashMap.java:349)
  at java.util.ArrayList.<init>(ArrayList.java:102)
  at com.vynk.app.media.ImageLoader.memoryBytes(ImageLoader.java:41)
  at com.vynk.app.media.ImageLoader$1.removeEldestEntry(ImageLoader.java:31)
  at java.util.LinkedHashMap.addNewEntry(LinkedHashMap.java:185)
  at java.util.HashMap.put(HashMap.java:412)
```

Cause: `ImageLoader` keeps decoded thumbnails and avatars in a `LinkedHashMap` with a size limit,
and its `removeEldestEntry` callback iterated the whole map to add up the bytes. On Android 2.2 – 2.3
(Dalvik) `LinkedHashMap.put` calls `removeEldestEntry` before the new entry is linked into the
iteration order, so iterating the map inside the callback throws `NoSuchElementException`. Every
photo that went into the image cache could trigger it, in the chat list and in the viewer.

Changes in build 5:

- `ImageLoader`: the byte total is kept in a counter (`memoryBytes`) updated on put and eviction; the
  map is never iterated inside `removeEldestEntry`. Old entries are trimmed after the put.
- `ImageLoader.decodeSampled` now really halves until the larger side is at most the requested size
  (the old `>=` test left sample = 1 for photos like 2560×1920, a 19.7 MB bitmap on a 6.6 MB heap),
  supports RGB_565, and retries once at half size after clearing the cache on out-of-memory.
- `MediaCompressor.decodeScaled` (used when sending a photo) uses the same sampling and RGB_565.
- `ImageViewerActivity` was rewritten: it decodes from a file on disk (local file, cached download,
  or downloads once into the shared cache), at screen size (480 – 1280 px, RGB_565, about 0.3 – 1 MB),
  does not keep the file bytes in memory while decoding, guards callbacks with `isFinishing()`,
  catches errors in `onCreate` with a toast, and shows captions with `FIT_CENTER`. Received photos
  now open in full resolution instead of the cached thumbnail.
- `Task.run` guards error formatting and posting, `Errors.friendly` explains out-of-memory, and the
  photo picker limit is 8 MB per photo.

Checked on the API 10 emulator (6.6 MB heap): a 3000×2250 photo message is received, drawn in the
chat list and opened in the viewer (decoded at 480×360 RGB_565), then back to the chat, with no crash
and no OOM. The same flow was checked on the API 16 emulator. The emulator screenshot of the viewer
window is black on the API 10 and API 16 emulators (see Finding 3), so there the viewer was verified
through the focused activity, view tree, heap use and back navigation. On the API 22 emulator
(Android 5.1.1) the release APK was opened on the same 3000×2250 photo and a screenshot shows the
full-screen photo, its caption and the round back button drawn correctly; back returned to the chat
with no crash.

## Finding 9: voice messages fail on Android 2.2 – 2.3 (fixed in build 6)

A user with a Vodafone Smart 2 (Android 2.3.7) could not listen to voice messages: the app showed
"network error", while the same messages played fine on a Samsung Galaxy Xcover 3 (Android 5.1).

Reproduced on the API 10 emulator. Tapping play downloaded the voice file into the app cache, then
`MediaPlayer.prepare()` threw `IOException: Prepare failed.: status=0x1`:

```
I/StagefrightPlayer: setDataSource('/data/data/com.vynk.app/cache/media/dc41729_230954793.amr')
E/MediaPlayer: error (1, -2147483648)
W/VoicePlayer: java.io.IOException: Prepare failed.: status=0x1
  at android.media.MediaPlayer.prepare(Native Method)
```

Cause: on Android 2.2 – 2.3 `MediaPlayer.setDataSource(String path)` hands the path to the
`mediaserver` process, which then opens the file itself as the `media` user. Files in the app's
private cache are owner-only (`-rw------- app_34`), so the media server cannot read them and
`prepare()` fails. Android 4.1 and newer pass an open file descriptor (or a content URI) instead,
which is why playback worked on Android 5.1. The old error handler then reported every
`IOException` from `prepare()` as "Network error. Check your connection and try again."

Changes in build 6:

- `VoicePlayer` opens the file itself and passes `FileInputStream.getFD()` to `setDataSource`, so
  the media server receives a readable descriptor on every version from API 8 to API 22. This
  covers received voice messages (cache file) and own pending/uploaded voice messages.
- The cache file keeps its extension (`.amr` for recordings, `.mp4` and others for media) and an
  old extensionless cache file is renamed or copied to the new name, so content sniffing and other
  players also see the right type.
- `VoicePlayer` now logs the prepare failure, reports "Could not play this voice message." instead
  of a network error, posts `OnErrorListener` results to the main thread, and `ChatActivity`
  forwards voice state callbacks to the main thread.
- Video playback had the same problem (`VideoView.setVideoPath` on an app-private cache file).
  `VideoPlayerActivity` and video statuses in `StatusViewerActivity` now use the new `VideoSurface`
  (SurfaceView + MediaPlayer with a file descriptor), so message videos and video statuses play on
  Android 2.2 – 2.3 too. Message videos keep a `MediaController` (play/pause, seek bar).

Checked on the API 10 emulator (Android 2.3.7): a received voice message (3 s AMR) downloads and
plays, the bubble shows the pause icon and the progress bar moves (0:00 → 0:04 of 0:05), tapping
again pauses; no `MediaPlayer error` in logcat; an old extensionless cache file was renamed to
`.amr`. An own voice message recorded on the emulator (25 s) uploads, downloads and plays the same
way. A 5.5 MB MP4 in the app cache (mode 600, app owner) plays in `VideoPlayerActivity` with video
frames and the play/pause + seek controls (screenshots at 00:11 and 00:15 of 01:00). The
3000×2250 photo still opens in the viewer. On the API 22 emulator (Android 5.1.1) a received and an
own voice message still play and pause with a moving progress bar.

Not checked: the API 10 emulator has no sound output, so playback was verified by player state,
progress, screenshots and logcat, not by ear; a real Android 2.3 phone was not available. Video
status playback in the status viewer uses the same `VideoSurface` but was not clicked through.

## Things not verified in this session

- Froyo (API 8), other Honeycomb/Ice Cream Sandwich versions, and API 20 – 21.
- A physical old phone: all results above come from emulators. No real device was available. The slow
  send, the big pending clock, the voice-note crash, the photo crash and the "network error" on
  voice messages were reported on a real Android 2.3 phone; the slow send, the pending clock, the
  photo crash and voice playback (Finding 9) are fixed and checked on the API 10 emulator, the
  voice-note crash did not reproduce there (hardening added, Finding 7).
- Media picking, status publishing and viewing, group admin changes, notifications, phone contact
  sync, password recovery — backend covered by `scripts/backend-smoke-test.sh`, UI not clicked
  through in this session. Voice-note record/send/playback (received and own, with pause) was
  clicked through on the API 10 emulator and voice playback on the API 22 emulator (emulator audio
  is silent; heard playback on real hardware was not tested). Opening photo messages and video
  playback were clicked through on the API 10 emulator; opening a photo was also checked on the
  API 16 emulator.
- Video status playback in the status viewer uses the same `VideoSurface` as message videos, but a
  video status was not published or watched on the emulator.
- Audio quality on real hardware.
