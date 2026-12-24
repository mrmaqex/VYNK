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

SHA-256 of `dist/Vynk-0.1.0-windows.appxbundle`: `a32975264ff8fb7e5fe67b0aa49b87368efc7b65e4a5f797d44dbcf5a0edcbc5`
(2,164,819 bytes). This is the fifth bundle, built on 2026-12-24 from commit `bc3cdd1` (CI run
51574808604). It fixes the bugs seen on the phone with the fourth bundle:

- **Sent messages stay on the right side.** A new message used to sit on the incoming side (grey,
  left) until the app restarted; the bubble only learned that it was yours when it was loaded
  again from the server. Now the bubble belongs to you from the first moment and keeps that when
  the server copy comes back.
- **Even bubble spacing.** Incoming bubbles had an empty sender-name line above them. That line
  made every incoming bubble taller and made the list clip the top message when it was scrolled to
  the end. It is hidden unless there is a name to show (group chats).
- **Photos keep their own shape** (no crop into a fixed 220 × 180 box), show at once while they
  upload, and say "Sending photo..." or "Photo not sent" when there is no preview. Larger decoded
  photos and status images are no longer kept in memory, to save RAM on the phone.
- **The chats list and contacts list update in place** every sync (no rebuild, no flicker, no
  scroll jump, no avatar reload). A pinned chat shows a pin icon.
- **Scrolling:** loading older messages no longer jumps back to the end, and new incoming messages
  scroll into view only when you are near the bottom. Tapping the message box scrolls to the newest
  message.
- **Online and last seen** for other people now refresh every 10 seconds; before, a profile was
  fetched once and its presence stayed frozen for the whole session.
- **Receipts and typing:** the unread count clears even if the first read receipt failed; typing
  stops a few seconds after you stop typing instead of waiting for the server timeout.
- **Voice notes:** a timer shows the length while recording, recording stops and sends at one
  minute, and double taps while starting are ignored. **Status:** the list refreshes after posting,
  viewing or deleting a status. **Header:** long names are trimmed instead of clipped. **Retry:**
  media retries work when the file is already on the server, failed messages no longer keep
  "Sending..." under the bubble, and tapping anywhere on the time row retries a failed message.

Earlier bundles: `f07e2dbf88dfc03591e38aa5b73254ad5cef78f5e7d32f3135d9445c272e8cf3` (2,084,514 bytes,
the fourth bundle: tried on the phone; fixed list rows, avatars, photos, the back arrow, the sync
glyph and the pivot header, but a sent message still sat on the incoming side until a restart),
`6a110c8f29e41bc487966e4742c168d92013ad939caadaa0ab5934b5a9ddb3db` (2,075,662 bytes, the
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

- **On the phone (user reports and photos):** the third bundle (commit `dada994`) starts on the
  Lumia 930, signs in, opens a chat with a contact, sends text and voice messages, and receives
  text, voice and photo messages. After the fourth bundle the user sent two photos of the chat
  page: the back arrow points left, the photo message shows the photo, voice and text bubbles show
  on both sides, and the header shows the contact. The same photos show the bugs that the fifth
  bundle fixes: the sent message "Hi" is grey on the incoming side in one photo and cyan on the
  right in the other (after a restart), and the first message is cut at the top of the list.
- **Cause of the wrong-side bubble (code):** `MessageVM._isSelf` was only set when a message came
  from the server (`FromServer`). A bubble created by `SendTextAsync`, `Photo_Click` or
  `StopRecordingAndSendAsync` started with `_isSelf = false`, and `ApplyServer` did not change it,
  so the sent message stayed on the left with no tick until the app was restarted and the message
  was loaded again from the server with `m.SenderId == _myId`. Now `SetSelf` sets it at creation,
  `ApplyServer(m, _myId)` sets it from the server row, and all bubble bindings are refreshed.
- **Cause of the clipped top message (code):** `SenderVisibility` was visible for every incoming
  message, even in a direct chat where the sender name is empty. The empty 12 px text line added
  about 16 px above each incoming bubble. It is now collapsed when there is no name.
- **Other fixes in the fifth bundle (code):** chats list uses an `ObservableCollection` with
  in-place row updates (`ConversationRow : INotifyPropertyChanged`); contacts list skips identical
  data; `MergeServerMessages` scrolls only when near the bottom and not while loading older
  messages; `SyncService.RefreshProfilesAsync` re-fetches profiles older than 10 seconds;
  `AckIfNeeded` also checks the unread count; `MarkFailed` notifies the time and photo placeholder;
  `UploadMediaAsync` sends `x-upsert` and accepts 409; photo bubbles bind `ImageWidth` /
  `ImageHeight` from the decoded photo; a local preview is set before the upload; the status list
  refreshes from `ShellPage.OnNavigatedTo` and repeats a refresh requested while busy.
- **Build (GitHub Actions, `windows-2022`, run 51574808604, commit `bc3cdd1`):** the C# and XAML
  compiled, the .NET Native compiler **1.7.6** produced `ilc` output for **ARM, x64 and x86**, and
  MSBuild created the bundle `Vynk.Windows_0.1.0.0_x86_x64_ARM.appxbundle` (2,164,819 bytes,
  SHA-256 `a3297526…cbc5`), signed with the `CN=VYNK` certificate. The artifact `vynk-windows-appx`
  was downloaded: the bundle holds the ARM, x64 and x86 packages plus the scale-100/400 resource
  packages; the ARM `Vynk.Windows.dll` is 1,401,856 bytes and contains the names `SetSelf`,
  `ApplyServer`, `RefreshProfilesAsync`, `ProfileFetchedAt`, `IsNearBottom`, `UpdateFrom`,
  `NewLocalMessage`, `TouchTyping` and `ImageWidth`, and the texts "Sending photo...", "Photo not
  sent", "tap stop to send" and "Unsupported message". `dist/Vynk-0.1.0-windows.appxbundle` is that
  bundle.
- **Android CI (run 51574808677, same commit):** success; the Android app was not changed.
- **Static checks:** all XAML, the project file and the manifest are well formed XML; the Windows
  CI compiles the XAML and C# and fails on any error.

Not verified:

- **No Windows 10 Mobile device or emulator was available here.** The fifth bundle was not run on
  the Lumia 930 here. That the sent-message side, bubble spacing, photo shape, list updates,
  presence refresh and the status/voice changes behave correctly on the phone is therefore not yet
  seen; it follows from the code and the CI build.
- The fourth bundle's photo list row, contact rows, status rows, sync glyph and pivot header were
  not shown in the latest photos; only the chat page was seen.
- The exact look on a phone (theme colours, accent, round buttons, tiles) was seen only in the
  user's photos.
- Supabase was not called from the Windows app in this session. The requests follow the same
  endpoints and RPCs as the Android app (verified against the migrations and the Android code), but
  the round trips themselves were not run here.

If something does not work on the Lumia 930, the first things to check are: phone date and time,
Developer mode on, the certificate installed under Trusted People, and the Device Portal install
log.
