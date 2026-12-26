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

SHA-256 of `dist/Vynk-0.1.0-windows.appxbundle`: `f06970ac02c667b981890868586beb9cd76a0961614c55af30ae020617ac3ab9`
(2,371,310 bytes). This is the sixth bundle, built on 2026-12-24 from commit `9deef2b` (CI run
51581689573). It adds:

- **Message actions.** Tap a text bubble (or the `...` button under any message) for: copy text,
  reply, edit your own text, delete your own message for everyone, forward a text, photo or voice
  note to another chat. A reply shows a quote at the top of the bubble and a reply bar above the
  message box; edited messages show "edited" next to the time; deleted messages show "This message
  was deleted".
- **Offline outbox.** Every new text, photo and voice message is saved first in `outbox.json` (with
  attachment bytes in the `outbox` folder) inside the app's local folder. A message that could not
  be sent stays there across an app restart as a failed bubble, is sent on the next good sync, and
  can be retried at once by tapping it.
- **Group creation.** A group button on the chats and contacts tabs opens a form: type a group
  name, tap one or more contacts and create the group. The new chat opens directly.
- **Profile editing.** "edit profile" in settings: display name, bio and a new profile photo (JPEG
  or PNG up to 2 MB, uploaded to the `avatars` bucket).
- **Photo statuses.** The status composer can attach a JPEG or PNG (up to 15 MB) with an optional
  caption; the text limit is now 700 characters like the Android app. Photo statuses show in the
  status list and the full-screen viewer.

Earlier bundles: `a32975264ff8fb7e5fe67b0aa49b87368efc7b65e4a5f797d44dbcf5a0edcbc5` (2,164,819 bytes,
the fifth bundle: sent messages stay on the right, even bubble spacing, photo shape, in-place list
updates, presence refresh; not yet reported back from the phone),
`f07e2dbf88dfc03591e38aa5b73254ad5cef78f5e7d32f3135d9445c272e8cf3` (2,084,514 bytes,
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
| Lumia 930 (Windows 10 Mobile, build 15254) | ARM | The phone used to test bundles 3 and 4; the ARM package is inside the bundle |
| Other Windows 10 Mobile phones, build 10.0.10240 or newer | ARM | `MinVersion` is 10.0.10240.0 (the first Windows 10 Mobile release) |
| Windows 10 PC, tablet or emulator | x86 or x64 | same bundle |

- **Not for Windows Phone 8.1.** It cannot install a UWP app that needs Windows 10 Mobile
  10.0.10240 or newer. Only the look of the app copies Windows Phone 8.1.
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
  from receipts, the other user's online / last seen state. Tap a text bubble or the `...` button
  under a message to copy, reply, edit, delete or forward it. Unsent messages wait in the outbox on
  disk and are sent again on the next good sync.
- **contacts**: contact list from sync, tap for the profile; button for a new group.
- **find people**: search users by name or username, open a chat or a profile.
- **groups**: create a group with a name and chosen contacts (existing groups can be read and used;
  group admin actions are not in this app).
- **Profile**: message, add/remove contact, block/unblock, bio, online/last seen. My own profile
  (name, bio, photo) is edited from settings.
- **status**: add a text status with a background colour (up to 700 characters) or a photo with an
  optional caption, list of contacts' statuses with unseen badges, full-screen viewer (tap right
  half for next, left half for previous; text and photo statuses are displayed), delete your own
  status, view receipts are sent.
- **settings**: account, edit profile, sync state, "sync now", sign out, about.
- Sync runs every 4 seconds while the app is in the foreground, then stops when the app is suspended.
  Media is cached under the app's local folder.

## Not in this version

- No voice or video calls (removed from VYNK in build 5 on all platforms).
- No group admin actions (add/remove members, rename, group photo, delete group).
- No in-app video playback and no document/file attachments (they appear as an unknown message type);
  video statuses and video messages cannot be composed; video statuses are shown as a photo placeholder.
- No local message database, no push notifications and no background sync. Message history and the
  session live in memory (the session token is kept in `ApplicationData.LocalSettings`), while
  unsent messages wait in the outbox on disk.
- No notification settings.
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

- **Build (GitHub Actions, `windows-2022`, run 51581689573, commit `9deef2b`):** the C# and XAML
  compiled with the new pages and classes, the .NET Native compiler **1.7.6** produced `ilc` output
  for **ARM, x64 and x86**, and MSBuild created `Vynk.Windows_0.1.0.0_x86_x64_ARM.appxbundle`
  (2,371,310 bytes, SHA-256 `f06970ac…3ab9`), signed with the `CN=VYNK` certificate. The artifact
  `vynk-windows-appx` was downloaded: the bundle holds the ARM, x64 and x86 packages plus the
  scale-100/400 resource packages; the ARM `Vynk.Windows.dll` is 1,560,064 bytes and contains the
  names `Outbox`, `OutboxEntry`, `FlushAsync`, `LoadOutboxAsync`, `EnqueueAndDeliverAsync`,
  `SyncOutboxStatesAsync`, `CreateGroupAsync`, `UpdateMyProfileAsync`, `CreatePhotoStatusAsync`,
  `EditMessageAsync`, `DeleteMessageAsync`, `ForwardPage`, `NewGroupPage`, `EditProfilePage`,
  `ShowMessageMenu`, `Bubble_Tapped`, `More_Click`, `SetReply`, `ReplyPreview` and
  `ReplyVisibility`, and the texts "Text copied to the clipboard.", "The message was not changed.",
  "Add a caption (optional)", "delete for everyone", "edit message", "reply to ", "Replied to a
  message", "Forwarded to " and " edited". `dist/Vynk-0.1.0-windows.appxbundle` is that bundle.
- **Android CI (run 51581689646, same commit):** `assembleDebug` and `assembleRelease` passed. The
  downloaded APKs report `versionCode 7`, `versionName 0.1.0` (release 317,352 bytes, SHA-256
  `a7fbcf9f…a911`; debug 381,514 bytes, SHA-256 `1a876468…fa90`) and their `classes.dex` holds the
  new strings and classes (`vynk_drafts`, "Replied to your status", "Opening…",
  `Landroid/media/ExifInterface;`). `dist/Vynk-0.1.0.apk` and `dist/Vynk-0.1.0-debug.apk` are these
  files.
- **Seventh Android build (code, not run on a phone here):**
  - **Status viewer fixes:** the top bar (Seen, Delete, Close) and the Reply button no longer move
    to another status when tapped. Before, any tap anywhere advanced or went back, so tapping
    Delete could delete the next status. A delete now removes the status that was asked for (by
    identity, not by the old index) and ignores a second tap while it runs. Text statuses advance
    after 7 seconds and photos after 6 seconds (pausing in the background); videos advance when
    they finish and also move on a left/right tap. Returning from another app or the reply chat
    redraws the current status. A photo load that finishes after moving on no longer hides the new
    status's spinner or shows a wrong error.
  - **Who viewed my status:** the "N views" label in the header of an own status opens the list of
    people who viewed it (names from the profile cache, refreshed in the background).
  - **Reply to a status:** a Reply button on other people's statuses opens the direct chat with
    that person and puts "Replied to your status" in the message box.
  - **Status list:** people with unseen updates come first and the newest update is on top; the
    own-status subtitle also resets when the last own status was deleted elsewhere; a refresh asked
    for while the list is loading runs after the load.
  - **Status composer:** Back in the audience picker keeps the earlier privacy choice and list;
    the hint changes between "What's on your mind?" and "Add a caption (optional)" with the mode;
    tapping the preview opens the picker (or the keyboard in text mode); the counter turns red
    over 700/300; a picked photo is decoded once, not on every caption keystroke.
  - **Chat drafts:** unsent text is saved per conversation when the chat is paused and restored
    when it opens; it comes back after editing a message is cancelled or saved, and is cleared on
    send.
  - **Photo rotation:** chat and status photos now apply the EXIF rotation tag before compression,
    so camera photos are not saved and shown on their side.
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
- **Android CI in the fifth bundle (run 51574808677, commit `bc3cdd1`):** success; the Android app was not changed in that bundle.
- **Static checks:** all XAML, the project file and the manifest are well formed XML; the Windows
  CI compiles the XAML and C# and fails on any error.

Not verified:

- **No Windows 10 Mobile device or emulator was available here.** The fifth and sixth bundles
  were not run on the Lumia 930 here. That the sent-message side, bubble spacing, photo shape,
  list updates and presence refresh (fifth bundle) and the message menu, reply bar, outbox across
  an app restart, photo statuses, profile photo upload, group creation and new pages (sixth bundle)
  behave correctly on the phone is therefore not yet seen; it follows from the code and the CI
  build. The fifth bundle's phone result was not reported back yet.
- **No Android phone or emulator was available here.** The seventh Android build (status viewer
  tap zones, auto-advance, viewers list, reply draft, status list order, composer fixes, chat
  drafts, EXIF rotation) was compiled by CI but not clicked through; it follows from the code and
  the CI build.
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
