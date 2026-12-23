# VYNK 0.1.0 setup guide

This guide rebuilds the backend and, optionally, the call relay from scratch. The hosted project used
by the default APK is `byfeumokioaxkithjkao.supabase.co`; you can point the app at your own project
with the Gradle properties below. Accounts, chats, media and statuses talk to Supabase directly on
every supported Android version (2.2 – 5.1); no gateway or extra hosting is needed for them.

## 1. Supabase

1. Create a project at <https://supabase.com>.
2. Open **SQL Editor** or use the Supabase CLI and run the five migration files in order:
   - `supabase/migrations/20261223000100_vynk_core_schema.sql`
   - `supabase/migrations/20261223000200_vynk_rls.sql`
   - `supabase/migrations/20261223000300_vynk_rpc.sql`
   - `supabase/migrations/20261223000400_vynk_storage.sql`
   - `supabase/migrations/20261223000500_vynk_mutation_rpcs.sql`
3. **Authentication → Providers → Email**: enable Email. For easy testing turn **Confirm email** off;
   if you keep it on, users must confirm before they can log in.
4. **Authentication → Emails → Reset password**: Vynk asks for a 6-digit code, so the template must
   contain `{{ .Token }}` (for example `<p>Your VYNK code is {{ .Token }}</p>`). Without this the
   "Forgot password" screen has no code to verify.
5. Note the project URL and the **anon** public key (Settings → API). Never put the service-role key
   in the app or in the repository.
6. Optional: give a moderator account the right to read reports:
   `update profiles set is_moderator = true where username = 'your_username';`

Storage buckets `avatars`, `media` and `statuses` are private and created by the migrations together
with their RLS policies.

Verify the backend:

```bash
SUPABASE_URL=https://<project>.supabase.co \
SUPABASE_ANON_KEY=<anon-key> \
SUPABASE_SERVICE_ROLE_KEY=<service-role-key> \
bash scripts/backend-smoke-test.sh
```

The service-role key is only used by the script to create confirmed test users; it is not needed by
the app. With existing demo users set `SMOKE_USE_DEMO_USERS=1`.

## 2. Call relay (optional, calls only)

Voice and video calls need the UDP relay in `gateway/`, a zero-dependency Node.js (18+) service.
Skip this section if you do not need calls; the app then shows a clear message when someone tries to
call. Messaging, accounts, media, statuses and notifications never use the relay.

1. Copy `gateway/.env.example` to `/etc/vynk-gateway.env` and set:
   - `SUPABASE_URL`, `SUPABASE_ANON_KEY` (used to check callers' tokens before a relay is allocated)
   - `PUBLIC_HOST` (public hostname or IP that phones can reach, returned by `/rtc/prepare`)
   - `TLS_CERT`, `TLS_KEY` (PEM paths; Caddy can issue them automatically)
   - `RELAY_PORT_MIN`, `RELAY_PORT_MAX` (open these UDP ports in the firewall)
   - `PORT` (default 8787)
2. Use `gateway/Caddyfile.example` (automatic HTTPS) and `gateway/vynk-gateway.service` (systemd).
3. Open ports: TCP 443 (Caddy) and the UDP relay range.
4. Check: `curl https://relay.example.com/health`, and `node gateway/selftest.js` locally.

Build the app with the relay (optional; omit it for messaging-only builds):

```bash
./gradlew assembleRelease -PVYNK_RTC_GATEWAY_URL=https://relay.example.com
```

`VYNK_RTC_GATEWAY_URL` is used for calls on every Android version. The relay's legacy `/sb/*` HTTPS
proxy is no longer needed by the app: Android 2.2 – 4.4 talk to Supabase through the in-app TLS 1.2
client, and Android 5.0+ use the system TLS stack.

## 3. Build and install the APK

Requirements: JDK 11, Android SDK Platform 30, Build-Tools 30.0.3.

```bash
export JAVA_HOME=/path/to/jdk-11
export ANDROID_HOME=/path/to/android-sdk
./gradlew assembleRelease
adb install -r app/build/outputs/apk/release/app-release.apk
```

Supabase settings: `-PVYNK_SUPABASE_URL=... -PVYNK_SUPABASE_ANON_KEY=...` (or the environment variables
with the same names). Production signing: `VYNK_KEYSTORE_FILE`, `VYNK_KEYSTORE_PASSWORD`,
`VYNK_KEY_ALIAS`, `VYNK_KEY_PASSWORD`.

GitHub Actions (`.github/workflows/android.yml`) builds both APKs on every push and uploads the
artifact `vynk-0.1.0-apk`. The optional `backend-smoke` job runs when repository secrets
`VYNK_SUPABASE_URL` and `VYNK_SUPABASE_ANON_KEY` exist.

## 4. Demo users

The live project contains three confirmed test users used by the smoke test and the screenshots:
`alice.vynk@vynkapp.dev`, `bob.vynk@vynkapp.dev`, `carol.vynk@vynkapp.dev`, all with the password
`VynkTest#2026`. Do not put real data on them.
