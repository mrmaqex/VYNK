# VYNK call relay (gateway)

A small Node.js service (version 0.1.0) that relays call audio for VYNK. It allocates two UDP ports per
call and forwards the PCMU (G.711 µ-law) audio packets between the two phones. Phones on mobile data or
behind NAT cannot reach each other directly, so the relay sits in the middle.

The app does **not** need this relay for accounts, chats, media or statuses. Android 2.2 – 4.4 talk to
Supabase directly through the TLS 1.2 client built into the app (`app/src/main/java/com/vynk/app/networking/tls/`),
and Android 5.0+ use the system TLS stack. No helper server, proxy or hosting server is needed for them.
The relay's old `/sb/*` HTTPS proxy route is still in `server.js` for older builds, but current builds
do not use it.

It has no dependencies. You need Node.js 16 or newer.

## When do you need it?

| Android version | API | Accounts and messaging | Voice/video calls |
| --- | --- | --- | --- |
| 2.2 – 5.1 | 8–22 | Direct to Supabase, no gateway | `VYNK_RTC_GATEWAY_URL=https://<host>` |

Without `VYNK_RTC_GATEWAY_URL`, the app still installs, runs and messages normally; it shows a clear
message when someone tries to start or accept a call.

Video calls in VYNK 0.1.0 use the same relay for audio. Video is not streamed in 0.1.0 (see the main README).

## Setup

```bash
# on a small VPS with a public IPv4 address and Node.js >= 16
sudo useradd --system --no-create-home --shell /usr/sbin/nologin vynk
sudo mkdir -p /opt/vynk-gateway
sudo cp -r server.js package.json selftest.js /opt/vynk-gateway/
sudo cp .env.example /etc/vynk-gateway.env
sudo nano /etc/vynk-gateway.env          # set SUPABASE_URL, SUPABASE_ANON_KEY, PUBLIC_HOST, TLS_*
sudo cp vynk-gateway.service /etc/systemd/system/
sudo systemctl daemon-reload
sudo systemctl enable --now vynk-gateway
curl https://your-host/health            # {"ok":true,...}
```

### Environment variables

| Name | Default | Meaning |
| --- | --- | --- |
| `PORT` | `8787` | HTTPS port when `TLS_CERT`/`TLS_KEY` are set, otherwise plain HTTP port. |
| `SUPABASE_URL` | – | `https://<project>.supabase.co` (no trailing slash). |
| `SUPABASE_ANON_KEY` | – | The public anon key. **Never** put the service_role key here. Used only to check callers' tokens with Supabase Auth. |
| `PUBLIC_HOST` | Host header | Hostname or IP that phones use for UDP audio. Set it to your public IP or domain. |
| `RELAY_PORT_MIN` / `RELAY_PORT_MAX` | `30000` / `31000` | UDP port range for call relays. Open this range in the firewall (UDP only). |
| `TLS_CERT` / `TLS_KEY` | – | Paths to the certificate and key. If both are set, the relay serves HTTPS itself. |
| `TLS_MIN_VERSION` | `TLSv1` | Lowest TLS version. Old phones need `TLSv1`. Set `TLSv1.2` if you have no very old phones. |
| `TLS_CIPHERS` | legacy-friendly list | Cipher list for old Android. Clear it to use Node defaults. |
| `RTC_DEV_ALLOW_ANY` | `0` | `1` skips the Supabase token check. **Local self-test only.** |

### TLS options

* **Direct TLS (recommended for old phones):** get a certificate (for example with certbot) and set `TLS_CERT` and `TLS_KEY`. Node then serves HTTPS with TLS 1.0 and legacy cipher suites, which Android 2.2 – 4.0.3 can use for `/rtc/prepare`.
* **Behind Caddy or nginx:** leave `TLS_CERT`/`TLS_KEY` empty and proxy `https://your-host` to `http://127.0.0.1:8787` (see `Caddyfile.example`). Caddy's default TLS settings do **not** accept TLS 1.0 or old cipher suites, so very old phones cannot connect through Caddy with default settings. Use this only when your oldest phones are Android 4.1+ or you tune TLS yourself.

### Firewall and network

* TCP **443** (or your `PORT`) for HTTPS.
* UDP **30000–31000** (or your `RELAY_PORT_MIN`–`RELAY_PORT_MAX`) for call audio.
* The phone sends audio to `PUBLIC_HOST:caller_port` (caller) and `PUBLIC_HOST:callee_port` (callee). These ports come in the `POST /rtc/prepare` response.

## HTTP API

| Method | Path | Description |
| --- | --- | --- |
| `POST` | `/rtc/prepare` | Header `Authorization: Bearer <supabase access token>`. The relay checks the token with `GET ${SUPABASE_URL}/auth/v1/user`. Returns the relay allocation. |
| `GET` | `/health` | `{"ok":true,"sessions":<n>,...}` |
| any | `/sb/<path>` | Legacy HTTPS proxy to `${SUPABASE_URL}/<path>` (not used by current app builds). |

`POST /rtc/prepare` response:

```json
{
  "session_id": "…",
  "host": "gateway.example.com",
  "caller_port": 30001,
  "callee_port": 30002,
  "caller_token": "…",
  "callee_token": "…",
  "codecs": ["PCMU/8000"],
  "expires_in_sec": 120
}
```

### Relay rules

* Each session has two UDP sockets: one for the caller and one for the callee.
* The first datagram that arrives on a socket fixes the address of that side. Later datagrams from other addresses on that socket are forwarded to the learned address of the other side; they do not move the learned address.
* A datagram that starts with ASCII `PING` gets `PONG` back on the same socket and is not relayed. `PING` counts as the first datagram for address learning.
* Datagrams larger than 1500 bytes are dropped.
* A session closes after 90 s without traffic, and in all cases 10 minutes after it was created.
* Tokens are never written to logs.

## App build settings

Set this Gradle property (or environment variable) when you build VYNK with call support:

```properties
VYNK_RTC_GATEWAY_URL=https://gateway.example.com
```

`VYNK_RTC_GATEWAY_URL` is used for call relay allocation on all Android versions. If it is empty, the app
falls back to `VYNK_GATEWAY_URL` minus a trailing `/sb`. Neither setting is needed for messaging.

## Self-test

```bash
cd gateway
node --check server.js
node --check selftest.js
node selftest.js          # uses RTC_DEV_ALLOW_ANY=1 on a local ephemeral port, no network needed
```

The self-test starts the server, calls `/rtc/prepare`, checks UDP `PING`/`PONG` on both ports, checks relay forwarding in both directions, checks that oversized packets are dropped, and checks that `/rtc/prepare` returns 401 without valid auth.
