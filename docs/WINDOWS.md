# VYNK for Windows 10 Mobile (APPX)

VYNK 0.1.0 includes a Windows 10 Mobile app in [`windows/Vynk.Windows`](../windows/Vynk.Windows).
It is a UWP app written in C# and XAML with no third-party libraries, and it uses the same Supabase
project and accounts as the Android app.

## Files

| File | Use |
| --- | --- |
| `dist/Vynk-0.1.0-windows.appxbundle` | Signed app bundle for **ARM, x86 and x64**. Install this one on the phone. |
| `dist/Vynk.Windows.cer` | The signing certificate. The phone must trust it before it installs the app. |
| `dist/windows-dependencies/ARM/` (also `x86/`, `x64/`) | Framework packages the bundle depends on: .NET Native Framework 1.7, .NET Native Runtime 1.7 and VCLibs 14.00. Install these first only if the phone reports a missing dependency. |

SHA-256 of `dist/Vynk-0.1.0-windows.appxbundle`: `f07e2dbf88dfc03591e38aa5b73254ad5cef78f5e7d32f3135d9445c272e8cf3`
(2,084,514 bytes). This is the fourth bundle, built on 2026-12-24 from commit `19473c9` (CI run
51567885746). It fixes the UI bugs seen on the phone with the third bundle: chat, contact and status
list rows now show names, previews, times and avatars (bound fields became properties); photo
messages load (the photo `ImageSource` is a property too); back buttons point left; the sync button
uses the Sync glyph; the pivot header font is smaller so "settings" fits.
Earlier bundles: `6a110c8f29e41bc487966e4742c168d92013ad939caadaa0ab5934b5a9ddb3db` (2,075,662 bytes, the
first bundle that worked on the phone), `d3542a7bbf48128043a61536467a72679079ee857998f8319bc9f58879dea4fe` (2,066,231 bytes),
`fd5ce6e3a6d395eabd9075327eec357473a570b5fb173ba3368d426d37216b90` (2,041,065 bytes).

CI (`.github/workflows/windows.yml`) builds the bundle on `windows-2022` and uploads it as the
artifact `vynk-windows-appx`. The same files are attached to the
[v0.1.0 release page](https://github.com/mrmaqex/VYNK/releases/tag/v0.1.0) next to the APKs by
`.github/workflows/release-assets.yml` (`Vynk-0.1.0-windows.appxbundle`, `Vynk.Windows.cer` and
`Vynk-0.1.0-windows-dependencies.zip`).

## Device and build support

| Device | Architecture used | Notes |
| --- | --- | --- |
| Lumia 930 (Windows 10 Mobile, up to 10.0.15254) | ARM | ARM package is inside the bundle |
| Other Windows 10 Mobile phones, build 10.0.10240 or newer | ARM | `MinVersion` is 10.0.10240.0 (the first Windows 10 Mobile release) |
| Windows 10 PC, tablet or emulator | x86 or x64 | same bundle |

- One bundle contains all three architectures: **ARM, x86 and x64**. `MaxVersionTested` is 10.0.19041.0.
- All three are compiled with the .NET Native toolchain (1.7.6, the version that still supports
  `MinVersion 10.0.10240.0`), so the app does not need the .NET runtime on the phone.
- There is no separate ARM64 package. Windows 10 Mobile is 32-bit ARM, so the Lumia 930 runs the ARM
  package. Windows on ARM devices would also use the ARM package.
- The manifest is in [`windows/Vynk.Windows/Package.appxmanifest`](../windows/Vynk.Windows/Package.appxmanifest):
  Identity `Vynk.Windows`, Publisher `CN=VYNK`, Version `0.1.0.0`, capabilities `internetClient` and `microphone`.

## The Windows Phone 8.1 look

- **Pivot layout** with lowercase headers: `chats`, `contacts`, `status`, `settings`, in light type.
- **Phone theme**: black surfaces in the phone's dark theme and white surfaces in the light theme.
  The app reads the theme at start from `UISettings.GetColorValue(UIColorType.Background)`.
- **Phone accent colour**: own message bubbles, buttons, unread badges and highlights use the accent
  colour from Settings → Personalisation → Colours (`UISettings.GetColorValue(UIColorType.Accent)`).
  Text on the accent switches between black and white for contrast.
- **Round app-bar buttons** at the bottom of the shell: circular outline buttons with a glyph, and
  the buttons change with the selected pivot (new chat, find people, add status, refresh/sync).
- **Tiles and splash screen**: transparent PNG assets (white speech bubble with the V mark) in
  scale 100/200/400 for small, medium, wide and large tiles.

## What works in this version

- Sign in, create an account (with username availability check), restore the session, sign out.
- **chats**: conversation list with avatar, last message preview, time and unread badge; groups and
  direct chats.
- **Chat**: history loaded by `vynk_sync` (last 50 messages per conversation), "load older messages",
  text messages with pending/failed states (tap a failed bubble to retry), photo messages (pick
  JPEG/PNG/GIF/WebP up to 15 MB, view in the chat, tap for full-screen), voice notes (record WAV with
  the microphone, play/pause with position), typing indicator (send and show), delivered/read ticks
  from receipts, the other user's online / last seen state.
- **contacts**: contact list from sync, tap for the profile.
- **find people**: search users by name or username, open a chat or a profile.
- **Profile**: message, add/remove contact, block/unblock, bio, online/last seen.
- **status**: add a text status with a background colour, list of contacts' statuses with unseen
  badges, full-screen viewer (tap right half for next, left half for previous; text and photo
  statuses from other apps are displayed), delete your own status, view receipts are sent.
- **settings**: account, sync state, "sync now", sign out, about.
- Sync runs every 4 seconds while the app is in the foreground, then stops when the app is suspended.
  Media is cached under the app's local folder.

## Not in this version

- No voice or video calls (removed from VYNK in build 5 on all platforms).
- No group creation or group admin actions (existing groups can be read and used).
- No in-app video playback and no document/file attachments (they appear as an unknown message type);
  photo statuses can be viewed but not composed; status video is shown as a photo placeholder.
- No offline queue across app restarts, no local message database, no push notifications and no
  background sync. Messages and the session live in memory; the session token is kept in
  `ApplicationData.LocalSettings`. If the app is closed, pending messages are lost.
- No profile editing, no reply/edit/delete/forward for messages, no notification settings.
- No end-to-end encryption. Messages use HTTPS (TLS) and Supabase Row Level Security, like the
  Android app. VYNK does not claim E2EE.

## Install on a Lumia 930

The bundle is signed with a self-signed test certificate (`CN=VYNK`, valid until 2036). Windows
accepts the app only after the phone trusts that certificate.

1. **Turn on developer features on the phone.**
   Settings → Update & security → For developers → **Developer mode**. Under Device discovery, turn
   **Make your device visible to USB connections and your local network** to **On**. Turn **Device
   Portal** on as well if you want to use it (Windows 10 Mobile build 10586 and newer; the Lumia 930
   has it). Note the `https://<phone-ip>:50443` address the phone shows.

2. **Install the certificate on the phone.** Two ways:
   - **Device Portal (recommended):** on a PC in the same Wi-Fi network, open the phone's Device
     Portal address in a browser and sign in with the PIN shown on the phone. Go to **Apps** (Apps
     manager) → **Deploy apps** → **Install Certificate** (Select certificate file `.cer` → choose
     `Vynk.Windows.cer` → **Install**).
   - **From the phone:** copy `Vynk.Windows.cer` and `Vynk-0.1.0-windows.appxbundle` to the phone
     (USB, OneDrive, email or the Device Portal **File explorer** page), then tap the `.cer` file in
     File Explorer and install it into the Trusted People store if the phone offers it. If the phone
     has no certificate installer, use Device Portal or WinAppDeployCmd from a PC.

3. **Install the app bundle.**
   - **Device Portal:** Apps → Deploy apps → choose `Vynk-0.1.0-windows.appxbundle` → **Install**.
     If the phone reports a missing framework package, install the three `.appx` files from
     `dist/windows-dependencies/ARM/` first (same page, one at a time), then install the bundle again.
     These are Microsoft-signed .NET Native and VCLibs frameworks; the Lumia 930 often already has them.
   - **WinAppDeployCmd** (from the Windows 10 SDK on a PC):
     `WinAppDeployCmd.exe install -file Vynk-0.1.0-windows.appxbundle -ip <phone-ip>`
     (add `-pin <pin>` the first time). This tool does not install the certificate, so do step 2 first.
   - **On the phone:** tap the `.appxbundle` in File Explorer.

4. Open **VYNK** in the app list and sign in with an existing VYNK account (for example one of the
   demo accounts in the [README](../README.md#demo-accounts-test-data-in-the-live-project)).

After installation you can turn Device Portal off again. Keep the phone's date and time correct:
the app connects with HTTPS and the certificate checks fail with a wrong clock.

## Troubleshooting: app closes right after the splash screen

The app now starts on the Lumia 930 (third bundle). The startup problem and its fix:

1. **First report: the app closed right after opening.** Cause: the first bundle used
   `Control.CornerRadius` on buttons (in `App.xaml` and in `StatusComposerPage`). That property
   exists only on Windows 10 build 17763 (1809) and newer (Microsoft documentation: "Windows 10,
   version 1809, introduced in 10.0.17763.0"). The Lumia 930 runs Windows 10 Mobile build 15254
   (1709). The round buttons now get their shape from a `Border` with `CornerRadius` inside a
   `ControlTemplate` (`Border.CornerRadius` exists on every build), through `CircleButtonStyle` and
   `SwatchButtonStyle` in `App.xaml`.
2. **Second report: the splash logo showed for a few seconds, then the app closed again, with no
   error dialog.** The cause of this one is **not fully confirmed**. The third bundle does three
   things to find and fix it, and it **works on the phone** (the user reported that it starts,
   signs in and sends messages; photos of the chat and the shell were sent):
   - Pages are plain `Page` classes again; the custom `VynkPage` base class was removed as XAML root
     (the hardware back button is handled once in `App` by `Common/BackButton.cs`).
   - `Theme.Apply` now changes the `Color` of the existing brush resources from `App.xaml` instead
     of replacing dictionary entries at startup.
   - `Common/Boot.cs` writes each startup step to `LocalState\startup.log` and to
     `ApplicationData.LocalSettings["boot_log"]`. Errors from `OnLaunched`, `Frame.NavigationFailed`
     and `UnhandledException` are shown on screen in a plain code-built error screen (no XAML, no
     styles) and written to `LocalState\crash.log`. The app no longer closes without a message.

If the app still closes, or shows an error screen such as **"VYNK could not start"**, **"VYNK could
not open a page"** or **"VYNK stopped with an error"**:

- Send a photo of the error screen text (error type, message, stack trace).
- Or read `startup.log` and `crash.log` from the phone: Device Portal → **File Explorer** →
  **LocalAppData** → **Vynk.Windows…** → **LocalState**. `startup.log` also shows how far the app
  got when no error screen appears.

## Signing certificate

| | |
| --- | --- |
| Subject | `CN=VYNK` (must match `Publisher` in `Package.appxmanifest`) |
| Thumbprint (SHA-1) | `E1AF3F45D1664C518B99893627348175CD8CDE49` |
| Validity | 2026-12-24 to 2036-12-21 |
| Key | RSA 2048, SHA-256 signature |
| Files | `windows/Vynk.Windows/Vynk.Windows_TemporaryKey.pfx` (password `VynkWin2026`), `windows/Vynk.Windows/Vynk.Windows.cer` (public certificate) |

This is a test key for sideloading, not a Store or production certificate. If you publish through
Partner Center, replace the key and the `Publisher` value with your own.

## Build from source

Requirements: Visual Studio 2022 with the **Universal Windows Platform development** workload and
the **Windows 10 SDK (10.0.19041.0)**. CI runs on `windows-2022` and uses the MSBuild that is
already installed there.

```powershell
msbuild windows\Vynk.Windows\Vynk.Windows.csproj /t:Restore /p:Configuration=Release /p:Platform=x86 /p:VisualStudioVersion=17.0
msbuild windows\Vynk.Windows\Vynk.Windows.csproj /p:Configuration=Release /p:Platform=x86 /p:VisualStudioVersion=17.0 `
  /p:AppxBundle=Always '/p:AppxBundlePlatforms=x86|x64|ARM' /p:UapAppxPackageBuildMode=SideloadOnly `
  /p:AppxPackageSigningEnabled=true /p:PackageCertificateKeyFile=Vynk.Windows_TemporaryKey.pfx /p:PackageCertificatePassword=VynkWin2026
```

The same commands are in [`.github/workflows/windows.yml`](../.github/workflows/windows.yml); every
push builds the bundle and uploads the `.appxbundle`, `.appx` and `.cer` files.

Notes about the build:

- `MinVersion 10.0.10240.0` makes MSBuild pick the .NET Native toolchain 1.7.6 from the UWP NuGet
  packages (newer .NET Native versions require a higher minimum version). This is expected.
- The code avoids APIs newer than 10.0.10240 (for example it uses `MediaElement` for voice playback
  instead of `MediaPlayer`, which needs 14393, and `Windows.Web.Http` for HTTPS).
- Do **not** use `Control.CornerRadius` (on `Button`, `TextBox` and so on): it needs build 17763 and
  crashes the app on the Lumia 930 (15254). For round buttons, put a `Border` with `CornerRadius` in
  a `ControlTemplate`, as `CircleButtonStyle` and `SwatchButtonStyle` do.
- Keep `<Page>` as the XAML root of pages, with code-behind classes that derive from `Page`. The
  app first used a custom `VynkPage : Page` base class as XAML root; it was removed while looking
  for the second startup crash. The back button is handled in `Common/BackButton.cs`; pages that
  need special back behaviour implement `IBackHandler`.
- `Properties/Default.rd.xml` keeps metadata for the app assembly so classic `{Binding}` works in
  the .NET Native build.
- The project is a classic UWP `.csproj` with explicit file lists: if you add a page, view, control
  or class, add it to the `<Page>` / `<Compile>` items in `Vynk.Windows.csproj`.

## What was verified, and what was not

Verified in this session:

- **On the phone (user reports and two photos):** the third bundle (commit `dada994`) starts on the
  Lumia 930, signs in, opens a chat with a contact, sends text and voice messages, and receives
  text, voice and photo messages. The same photos showed the UI bugs that the fourth bundle fixes.
- **UI fixes in the fourth bundle (from the photos):** chat, contact and status list rows were
  empty (avatar "?", no title, preview or time) because `ConversationRow`, `StatusRow` and
  `Profile` bound *fields*; classic `{Binding}` in .NET Native reads public properties only, so
  those members are now auto-properties. Contact and search avatars bound a wrong path
  (`AvatarPath` instead of `AvatarUrl`). Photo bubbles stayed an empty box because
  `MessageVM.ImageSource` was a field too; it is now an `ImageSource` property. Back buttons used
  `E76C` (ChevronRight, points right) instead of `E76B` (ChevronLeft); the sync button used `E72C`
  (Refresh, looks like a power symbol) instead of `E895` (Sync); the pivot header at 27 px cut off
  "settings" and is now 20 px.
- **Build (GitHub Actions, `windows-2022`, run 51567885746, commit `19473c9`):** the C# and XAML
  compiled, the .NET Native compiler **1.7.6** produced `ilc` output for **ARM, x64 and x86**, and
  MSBuild created the bundle `Vynk.Windows_0.1.0.0_x86_x64_ARM.appxbundle` (2,084,514 bytes,
  SHA-256 `f07e2dbf…8cf3`), signed with the `CN=VYNK` certificate. The artifact `vynk-windows-appx`
  was downloaded: the bundle holds the ARM, x64 and x86 packages plus the scale-100/400 resource
  packages; the ARM `Vynk.Windows.dll` is 1,352,192 bytes and contains the `ImageSource`,
  `ConversationRow`, `StatusRow` and `AvatarUrl` metadata. `dist/Vynk-0.1.0-windows.appxbundle` is
  that bundle.
- **Android CI (run 51567885835, same commit):** success; the Android app was not changed.
- **Static checks:** all XAML, the project file and the manifest are well formed XML; the Windows
  CI compiles the XAML and C# and fails on any error.

Not verified:

- **No Windows 10 Mobile device or emulator was available here.** The fourth bundle was not run on
  the Lumia 930 here. That the binding, glyph, header and photo fixes show correctly on the phone
  is therefore not yet seen; it follows from the code and the CI build.
- The exact look on a phone (theme colours, accent, round buttons, tiles) was seen only in the
  user's photos of the third bundle.
- Supabase was not called from the Windows app in this session. The requests follow the same
  endpoints and RPCs as the Android app (verified against the migrations and the Android code), but
  the round trips themselves were not run here.

If something does not work on the Lumia 930, the first things to check are: phone date and time,
Developer mode on, the certificate installed under Trusted People, and the Device Portal install
log.
