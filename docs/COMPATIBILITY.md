# VYNK 0.1.0 compatibility notes

These notes record what was actually tested, how, and what is still open. The tests used the Android
emulator (x86 images, KVM, headless) with the live Supabase project `byfeumokioaxkithjkao`.

## Test matrix

| Android | API | Emulator | Tested |
| --- | --- | --- | --- |
| 5.1.1 | 22 | 480×800, 240 dpi | Launch, login, session restore, 4 tabs, synced chats/groups, chat history, send text, receipts, dark/light theme, wallpapers, screenshots |
| 4.4.2 | 19 | 480×800, 240 dpi | Direct TLS fails (see below). With local gateway: login, sync, chat list, real voice call (prepare → start → accept → RTP relay → hang-up) |
| 2.3.7 | 10 | 320×480, 160 dpi | Install, launch, login screen, login through local gateway, synced chat list |
| 4.1.2 | 16 | — | System image was fetched but no emulator run was completed. Not verified. |
| 2.2, 2.3.3–2.3.6, 3.x, 4.0–4.3, 5.0 | 8–9, 11–18, 20–21 | — | Not run. Built for API 8+; not verified on a device. |

## Finding 1: TLS on Android 4.1 – 4.4

Android 4.4.2 supports TLS 1.2, but it is disabled by default for `SSLSocket`. The app wraps the
`HttpsURLConnection` socket factory (`Tls12SocketFactory`) to enable TLS 1.2.

That was not enough. A direct handshake probe showed:

- Client offered TLS 1.2 with cipher suites `TLS_ECDHE_ECDSA_WITH_AES_128_CBC_SHA` and similar.
- Server answered `sslv3 alert handshake failure`.
- The Supabase endpoint only accepts AES-GCM (or ChaCha20) cipher suites with its ECDSA certificate.
  Verified from a desktop with `openssl s_client`: CBC-only handshakes fail, GCM succeeds.
- Android 4.4's `SSLSocket.getSupportedCipherSuites()` contains no GCM suites at all.

Conclusion: **Android 2.2 – 4.4 cannot connect directly to Supabase** (2.2 – 4.0 also lacks TLS 1.2).
`SupabaseConfig` sends API < 20 to the VYNK HTTPS gateway when `VYNK_GATEWAY_URL` is set, and the
default build shows a clear message when it is not set. TLS verification stays on.

The gateway accepts TLS 1.0/1.2 with both GCM and CBC suites (see `TLS_CIPHERS` in `gateway/server.js`)
so old devices can connect to it with a valid certificate; it then talks to Supabase over TLS 1.2+.

## Finding 2: calls on Android 4.4.2

With the gateway running on the host (`RTC_DEV_ALLOW_ANY=1`, `PUBLIC_HOST=10.0.2.2`) and a test APK
built with `-PVYNK_GATEWAY_URL=http://10.0.2.2:8787/sb -PVYNK_RTC_GATEWAY_URL=http://10.0.2.2:8787`:

1. Bob (on the emulator) opened the chat with Alice and tapped the voice call button.
2. The gateway log showed `rtc session created, ports=30096/30103, active=1`.
3. The call screen showed "Calling…".
4. A script logged in as Alice through the Supabase REST API, read the ringing call, called
   `respond_call(p_accept => true)` and sent PCMU RTP packets to the relay's callee port.
5. The emulator screen changed to "Connected · 00:05" with Mute, Speaker and End controls.
6. The script received 25,518 RTP packets from the emulator through the relay (an early build sent
   without pacing in the emulator's no-audio mode; `RtpSession` now paces one 20 ms frame per packet).
7. The script called `end_call`; the call ended on the phone.

This proves signalling, relay allocation, relay forwarding and the PCMU RTP path on a real old Android
version. It does not prove audio quality: the emulator ran with `-no-audio`. A two-device test on real
phones is still needed.

## Finding 3: Android 2.3.7 display issue

On the API 10 emulator Vynk installs, starts and logs in, and the chat list shows real data. However the
top bar (logo, VYNK title, search/add) and the bottom tab labels were not drawn; the tab icons, list
and rows were. The same APK draws the full login screen correctly on the same emulator. The cause is
not found yet. Check on real Gingerbread hardware before trusting API 10 visuals.

## Things not verified in this session

- Froyo (API 8) and Honeycomb/Ice Cream Sandwich versions.
- A public HTTPS gateway deployment (only local HTTP loopback was used for the old-version test).
- Media picking and uploads, voice note recording and playback, status publishing and viewing,
  group admin changes, notifications, phone contact sync, password recovery — backend covered by
  `scripts/backend-smoke-test.sh`, UI not clicked through in this session.
- Remote video in video calls: not implemented in 0.1.0.
- Audio quality on real hardware.
