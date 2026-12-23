# VYNK gateway

A small Node.js service (version 0.1.0) that does two jobs for VYNK:

1. **TLS compatibility proxy** for very old Android. Android 2.2 – 4.0.3 (API 8–15) cannot use TLS 1.2, but Supabase requires TLS 1.2. The gateway accepts the connection from the phone and forwards every request under `/sb/...` to your Supabase project.
2. **Call relay** for voice calls. It allocates two UDP ports per call and forwards the PCMU (G.711 µ-law) audio packets between the two phones. Phones on mobile data or behind NAT cannot reach each other directly, so the relay sits in the middle.

It has no dependencies. You need Node.js 16 or newer.

## When do you need it?

| Android version | API | What it needs |
| --- | --- | --- |
| 2.2 – 4.0.3 | 8–15 | **Both** jobs. Set `VYNK_GATEWAY_URL=https://<host>/sb` when you build the app. Voice calls need `VYNK_RTC_GATEWAY_URL=https://<host>`. |
| 4.1 – 5.1 | 16–22 | No proxy. The app talks to Supabase directly (TLS 1.2). Voice calls still need `VYNK_RTC_GATEWAY_URL=https://<host>` (without `/sb`). |

Without the gateway, the app still installs and runs on Android 2.2 – 4.0.3, but it shows a clear message that a gateway URL is required and cannot log in.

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
| `TLS_CERT` / `TLS_KEY` | – | Paths to the certificate and key. If both are set, the gateway serves HTTPS itself. |
| `TLS_MIN_VERSION` | `TLSv1` | Lowest TLS version. Old phones need `TLSv1`. Set `TLSv1.2` if you have no very old phones. |
| `TLS_CIPHERS` | legacy-friendly list | Cipher list for old Android. Clear it to use Node defaults. |
| `RTC_DEV_ALLOW_ANY` | `0` | `1` skips the Supabase token check. **Local self-test only.** |

### TLS options

* **Direct TLS (recommended for API 8–15):** get a certificate (for example with certbot) and set `TLS_CERT` and `TLS_KEY`. Node then serves HTTPS with TLS 1.0 and legacy cipher suites, which Android 2.2 – 4.0.3 can use.
* **Behind Caddy or nginx:** leave `TLS_CERT`/`TLS_KEY` empty and proxy `https://your-host` to `http://127.0.0.1:8787` (see `Caddyfile.example`). Caddy's default TLS settings do **not** accept TLS 1.0 or old cipher suites, so very old phones cannot connect through Caddy with default settings. Use this only when your oldest phones are Android 4.1+ or you tune TLS yourself.

### Firewall and network

* TCP **443** (or your `PORT`) for HTTPS.
* UDP **30000–31000** (or your `RELAY_PORT_MIN`–`RELAY_PORT_MAX`) for call audio.
* The phone sends audio to `PUBLIC_HOST:caller_port` (caller) and `PUBLIC_HOST:callee_port` (callee). These ports come in the `POST /rtc/prepare` response.

## HTTP API

| Method | Path | Description |
| --- | --- | --- |
| any | `/sb/<path>` | Forwarded to `${SUPABASE_URL}/<path>` with the same method, headers and body. `accept-encoding` is forced to `identity`. Timeout 60 s. |
| `POST` | `/rtc/prepare` | Header `Authorization: Bearer <supabase access token>`. The gateway checks the token with `GET ${SUPABASE_URL}/auth/v1/user`. Returns the relay allocation. |
| `GET` | `/health` | `{"ok":true,"sessions":<n>,...}` |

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

Set these Gradle properties (or environment variables) when you build VYNK:

```properties
VYNK_GATEWAY_URL=https://gateway.example.com/sb
VYNK_RTC_GATEWAY_URL=https://gateway.example.com
```

`VYNK_GATEWAY_URL` is used on API 8–15 only. `VYNK_RTC_GATEWAY_URL` is used for call relay allocation on all versions.

## Self-test

```bash
cd gateway
node --check server.js
node --check selftest.js
node selftest.js          # uses RTC_DEV_ALLOW_ANY=1 on a local ephemeral port, no network needed
```

The self-test starts the server, calls `/rtc/prepare`, checks UDP `PING`/`PONG` on both ports, checks relay forwarding in both directions, checks that oversized packets are dropped, and checks that `/rtc/prepare` returns 401 without valid auth.
