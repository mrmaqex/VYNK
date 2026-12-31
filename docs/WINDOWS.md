# VYNK for Windows 10 Mobile (APPX) - 0.2.0

VYNK 0.2.0 includes a Windows 10 Mobile app in [`windows/Vynk.Windows`](../windows/Vynk.Windows).
It is a UWP app written in C# and XAML with no third-party libraries, and it uses the same Supabase
project and accounts as the Android apps. Version 0.2.0 is a full upgrade that brings the app to
the Android feature level and keeps the Windows Phone 8.1 look.

## Files

| File | Use |
| --- | --- |
| `dist/Vynk-0.2.0-windows.appxbundle` | Signed 0.2.0 app bundle for **ARM, x86 and x64**. Install this one on the phone. |
| `dist/Vynk.Windows.cer` | The signing certificate. The phone must trust it before it installs the app. |
| `dist/windows-dependencies/ARM/` (also `x86/`, `x64/`, `ARM64/`) | Framework packages the bundle depends on: .NET Native Framework 1.7, .NET Native Runtime 1.7 and VCLibs 14.00. Install these first only if the phone reports a missing dependency. |

SHA-256 of `dist/Vynk-0.2.0-windows.appxbundle`:
`e21adb58b5829ac65fe5f529f9e4d490d96bf0c4899bc77f09f8f94b0d0d30bf` (2,743,658 bytes).
It was built on 2026-12-31 from commit `6bd38144bf75b5412249b28d324dc32529806936` by GitHub Actions
`VYNK Windows CI`, run 53049639927 (job success; artifact `vynk-windows-appx`). The bundle holds:

- `Vynk.Windows_0.2.0.0_ARM.appx`, `..._x86.appx`, `..._x64.appx` - app packages with manifest
  version `0.2.0.0`, `MinVersion 10.0.10240.0`, .NET Native 1.7 dependency `1.7.27413.0`
- `Vynk.Windows_0.2.0.0_scale-100.appx` and `..._scale-400.appx` - tile and splash assets
- `AppxMetadata/AppxBundleManifest.xml`, `AppxBlockMap.xml`, `[Content_Types].xml` and the
  signature `AppxSignature.p7x` (signed with `CN=VYNK`, the same test key as 0.1.0)

The ARM `Vynk.Windows.dll` inside the bundle is 1,812,992 bytes. It contains the new 0.2.0 code:
`LocalStore`, `Notifications`, `GroupInfoPage`, `PrivacyPage`, `BlockedPage`, `ForgotPasswordPage`,
`UpdatePrivacyAsync`, `CreateVideoStatusAsync`, `SetConversationFlagsAsync`, the setting key
`notif_toasts`, the file prefix `history_` and the text "archived chats".

CI (`.github/workflows/windows.yml`) builds the bundle on `windows-2022` and uploads it as the
artifact `vynk-windows-appx`. The same files are attached to the
[v0.2.0 release page](https://github.com/mrmaqex/VYNK/releases/tag/v0.2.0) next to the APKs as
`Vynk-0.2.0-windows.appxbundle`, `Vynk.Windows.cer` and `Vynk-0.2.0-windows-dependencies.zip`.

## Device and build support

| Device | Architecture used | Notes |
| --- | --- | --- |
| Lumia 930 (Windows 10 Mobile, build 15254) | ARM | The phone used for the 0.1.0 tests; the ARM package is inside the bundle |
| Other Windows 10 Mobile phones, build 10.0.10240 or newer | ARM | `MinVersion` is 10.0.10240.0 (the first Windows 10 Mobile release) |
| Windows 10 PC, tablet or emulator | x86 or x64 | same bundle |

- **Not for Windows Phone 8.1.** It cannot install a UWP app that needs Windows 10 Mobile
  10.0.10240 or newer. Only the look of the app copies Windows Phone 8.1.
- One bundle contains all three architectures: **ARM, x86 and x64**. `MaxVersionTested` is 10.0.19041.0.
- All three are compiled with the .NET Native toolchain (version 1.7, the line that still supports
  `MinVersion 10.0.10240.0`), so the app does not need the .NET runtime on the phone.
- There is no separate ARM64 app package. Windows 10 Mobile is 32-bit ARM, so the Lumia 930 runs the
  ARM package.
- The manifest is in [`windows/Vynk.Windows/Package.appxmanifest`](../windows/Vynk.Windows/Package.appxmanifest):
  Identity `Vynk.Windows`, Publisher `CN=VYNK`, Version `0.2.0.0`, capabilities `internetClient` and `microphone`.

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

## What is new in 0.2.0

**Local history cache**
- Chats, the newest 200 messages of each chat, profiles, contacts, blocks and the sync cursor are
  saved to `history_<user>.json` in the app's local folder (`Services/LocalStore.cs`).
- On the next start the chats and messages show at once from that file, also without a network
  connection, and the normal sync then brings in new messages.
- Signing out removes the cache file of that user.

**Toast notifications (foreground only)**
- While VYNK is open, a new incoming message in another chat shows a Windows toast, unless the
  chat is muted or open on screen (`Services/Notifications.cs`).
- Settings → notifications has switches for toasts, sound and message preview text
  (`notif_toasts`, `notif_sound`, `notif_preview`).
- There is **no push notification and no background task**: sync polls the server every 4 seconds
  while the app is in the foreground and stops when the app is suspended.

**Chat list and archive**
- The chats list has a search box, an **archived** button with the archived chat count, and a
  `...` action menu on each row: pin/unpin, mute/unmute, archive/unarchive, mark read/unread.
- New **archived chats** page with the list of archived chats and an unarchive action.

**Chat**
- **Drafts:** text typed in a chat is saved per chat and comes back when the chat opens again; the
  draft is removed on send. Drafts are cleared on sign-out.
- **In-chat search:** the search button in the chat header opens a search bar and lists the saved
  messages of that chat that contain the text (newest first, up to 100); tapping a result jumps to
  the message; closing search returns to the chat.
- **Attachments:** the `+` attachment chooser offers photo, video, document and audio.
- **Video messages:** choose a video (up to 50 MB), it uploads and shows as a video bubble with a
  thumbnail and play button. Tapping it opens the in-app video overlay player with play/pause,
  position, full-screen and a close button. Video messages can be forwarded and replied to.
- **Documents and audio:** they upload and show as file bubbles with name and size; tapping a
  document or audio file opens it in the phone's own app. They can be forwarded.
- Group chats: tap the chat header to open **group info**.

**Groups (new group info page)**
- Member list with role labels (owner, admin, member), add members by searching users, remove
  members, make or remove admins, edit the group name and description, set a new group photo, and
  leave the group. The actions follow the same roles as the Android app (owner and admins can
  manage; members can leave).

**Statuses**
- **Video statuses:** record or pick a video with an optional caption (up to 700 characters); video
  statuses show with a play button and play in the viewer.
- **Audience privacy:** before posting, choose who sees the status: all contacts, only selected
  contacts, or all contacts except selected ones.
- **Viewers:** the "N views" label on your own status opens the list of people who viewed it.
- **Replies:** a Reply button on another person's status opens the direct chat with
  "Replied to your status" in the message box.
- **Viewer:** auto-advance with a progress bar (text 7 seconds, photo 6 seconds, video when it
  ends), tap right half for next and left half for previous, pause while the app is in the
  background, delete your own status.

**Settings, account and profiles**
- **Privacy controls:** who can see last seen, online state, profile photo and read receipts
  (everyone, contacts, nobody), saved on the server through the same RPC as Android.
- **Blocked accounts:** a page listing blocked users with an unblock button.
- **Change password** (current password + new password) and **forgot password** (email code, then
  new password) pages.
- **Clear cached media** button in settings.
- **Report a user** and **favorite/unfavorite** a user on the profile page.
- About shows version `0.2.0`; the server client name is `vynk-windows/0.2.0`.

**Still the same good parts from 0.1.0**
- Sign in, create an account (with username availability check), restore the session, sign out.
- Text, photo and voice messages, offline outbox (`outbox.json`), replies, edits, deletes,
  forwarding, typing indicator, delivered/read ticks, online/last seen.
- Contacts, find people, new group, profile editing (name, bio, photo), photo and text statuses.
- Sync every 4 seconds in the foreground, media cached in the app folder.

## Not in this version

- No voice or video calls (removed from VYNK in build 5 on all platforms).
- No push notifications and no background sync (toasts only while the app is open; sync only while
  the app is in the foreground).
- No local SQLite database: the history cache is a JSON file of the newest 200 messages per chat.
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
   - **From the phone:** copy `Vynk.Windows.cer` and `Vynk-0.2.0-windows.appxbundle` to the phone
     (USB, OneDrive, email or the Device Portal **File explorer** page), then tap the `.cer` file in
     File Explorer and install it into the Trusted People store if the phone offers it. If the phone
     has no certificate installer, use Device Portal or WinAppDeployCmd from a PC.

3. **Install the app bundle.**
   - **Device Portal:** Apps → Deploy apps → choose `Vynk-0.2.0-windows.appxbundle` → **Install**.
     If the phone reports a missing framework package, install the three `.appx` files from
     `dist/windows-dependencies/ARM/` first (same page, one at a time), then install the bundle again.
     These are Microsoft-signed .NET Native and VCLibs frameworks; the Lumia 930 often already has them.
   - **WinAppDeployCmd** (from the Windows 10 SDK on a PC):
     `WinAppDeployCmd.exe install -file Vynk-0.2.0-windows.appxbundle -ip <phone-ip>`
     (add `-pin <pin>` the first time). This tool does not install the certificate, so do step 2 first.
   - **On the phone:** tap the `.appxbundle` in File Explorer.

4. Open **VYNK** in the app list and sign in with an existing VYNK account (for example one of the
   demo accounts in the [README](../README.md#demo-accounts-test-data-in-the-live-project)).
   Version 0.2.0 has the same package name and signing key as 0.1.0, so it updates the older app
   in place and keeps its local settings.

After installation you can turn Device Portal off again. Keep the phone's date and time correct:
the app connects with HTTPS and the certificate checks fail with a wrong clock.

## Troubleshooting: app closes right after the splash screen

The app starts on the Lumia 930 since the 0.1.0 third bundle. The startup problem and its fix:

1. **First report: the app closed right after opening.** Cause: the first bundle used
   `Control.CornerRadius` on buttons (in `App.xaml` and in `StatusComposerPage`). That property
   exists only on Windows 10 build 17763 (1809) and newer. The Lumia 930 runs Windows 10 Mobile
   build 15254 (1709). The round buttons now get their shape from a `Border` with `CornerRadius`
   inside a `ControlTemplate` (`Border.CornerRadius` exists on every build), through
   `CircleButtonStyle` and `SwatchButtonStyle` in `App.xaml`.
2. **Second report: the splash logo showed for a few seconds, then the app closed again, with no
   error dialog.** The cause of this one is **not fully confirmed**. The third 0.1.0 bundle fixed
   it on the phone:
   - Pages are plain `Page` classes again; the custom `VynkPage` base class was removed as XAML root
     (the hardware back button is handled once in `App` by `Common/BackButton.cs`).
   - `Theme.Apply` changes the `Color` of the existing brush resources from `App.xaml` instead of
     replacing dictionary entries at startup.
   - `Common/Boot.cs` writes each startup step to `LocalState\startup.log` and to
     `ApplicationData.LocalSettings["boot_log"]`. Errors from `OnLaunched`, `Frame.NavigationFailed`
     and `UnhandledException` are shown on screen in a plain code-built error screen (no XAML, no
     styles) and written to `LocalState\crash.log`.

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
push builds the bundle and uploads the `.appxbundle`, `.appx` and `.cer` files. The workflow also
writes the build log and any error lines to the artifact as `windows-out/errors.txt`.

Notes about the build:

- `MinVersion 10.0.10240.0` makes MSBuild pick the .NET Native toolchain 1.7 from the UWP NuGet
  packages (newer .NET Native versions require a higher minimum version). This is expected.
- The code avoids APIs newer than 10.0.10240 (for example it uses `MediaElement` for voice playback
  instead of `MediaPlayer`, which needs 14393, and `Windows.Web.Http` for HTTPS).
- Do **not** use `Control.CornerRadius` (on `Button`, `TextBox` and so on): it needs build 17763 and
  crashes the app on the Lumia 930 (15254). For round buttons, put a `Border` with `CornerRadius` in
  a `ControlTemplate`, as `CircleButtonStyle` and `SwatchButtonStyle` do.
- Use `global::Windows.UI` and `global::Windows.System` when a file in namespace `Vynk.Windows.*`
  uses those namespaces (`Windows` alone resolves to the `Vynk.Windows` namespace there).
- Keep `<Page>` as the XAML root of pages, with code-behind classes that derive from `Page`. The
  back button is handled in `Common/BackButton.cs`; pages that need special back behaviour implement
  `IBackHandler`.
- `Properties/Default.rd.xml` keeps metadata for the app assembly so classic `{Binding}` works in
  the .NET Native build.
- The project is a classic UWP `.csproj` with explicit file lists: if you add a page, view, control
  or class, add it to the `<Page>` / `<Compile>` items in `Vynk.Windows.csproj`.

## What was verified, and what was not

Verified in this session for 0.2.0:

- **Build (GitHub Actions, `windows-2022`, run 53049639927, commit `6bd3814`):** restore, C# and
  XAML compile, .NET Native for **ARM, x86 and x64**, signing and bundling all succeeded. The
  artifact `vynk-windows-appx` (15,719,955 bytes) was downloaded. The bundle
  `Vynk.Windows_0.2.0.0_x86_x64_ARM.appxbundle` is 2,743,658 bytes with SHA-256
  `e21adb58…0d30bf`; it holds the ARM, x86 and x64 packages plus the scale-100/400 resource
  packages, each manifest has `Identity Name="Vynk.Windows"` and `Version="0.2.0.0"`, and
  `MinVersion="10.0.10240.0"`. `dist/Vynk-0.2.0-windows.appxbundle` is that bundle.
- **Bundle content check:** the ARM `Vynk.Windows.dll` (1,812,992 bytes) contains the 0.2.0 names
  and texts listed under [Files](#files).
- **Android CI (run 53049639949, same commit):** both the old-phone job and the VYNK Modern job
  succeeded.

Not verified:

- **No Windows 10 Mobile phone, Windows phone emulator or local Windows build machine was
  available here.** The 0.2.0 bundle was compiled by CI and inspected as a file, but it was **not
  installed or opened on the Lumia 930** in this session. The new screens and behaviours (history
  cache, toasts, chat actions, archived page, search, drafts, video player, attachments, group info,
  video statuses, audience picker, viewers, replies, privacy, blocked list, password pages, report,
  favorites) follow from the code and the CI build only. If a page shows an error screen on the
  phone, send the text of the screen (see [Troubleshooting](#troubleshooting-app-closes-right-after-the-splash-screen)).
- **Supabase was not called from the Windows app in this session.** The new requests use the same
  RPC names and columns as the Android app and the migrations (`vynk_*` functions), but the round
  trips were not run here.
- The look on the phone (theme colours, accent, round buttons, tiles) was seen only in the user's
  0.1.0 photos and was not re-checked for 0.2.0.

If something does not work on the Lumia 930, the first things to check are: phone date and time,
Developer mode on, the certificate installed under Trusted People, and the Device Portal install
log.
