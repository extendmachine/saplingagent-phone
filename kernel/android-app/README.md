# Saplingagent Android launcher

The standalone ARM64 APK hosts Debian 12, Node.js and the project in its own
Android app storage. The Termux launcher is also available for an existing
Termux project. Both display the local gateway in Android WebView.

## Standalone APK

Build a locally signed APK from a committed source revision with an ARM64
Linux Docker runner, `bsdtar`, Node, JDK 17+, Go 1.21+, Android SDK 35, Build-Tools 36.0.0
and NDK 28.2.13676358.

```bash
bash kernel/android-app/build-standalone.sh HEAD
adb install -r dist/Saplingagent-Android-Standalone.apk
```

The build prepares the project inside the ARM64 Debian container at the same
path the app uses in PRoot (`/opt/saplingagent/Saplingagent`): `standalone/start.sh
<project> prepare` installs the pinned Grok Build CLI and runs
`ensure-dependencies` (locked npm dependencies of every service plus the AI
tools). Download caches, temporary/lock state and `local-secrets/` are removed
before packing, and recorded tool mtimes are rounded to whole seconds so the
phone's readiness check matches after extraction. The APK is about 430 MB
(1.0.4: 428 MB) and needs roughly 1.5 GB of free app storage once unpacked.

Open **Saplingagent (Local)**. A fresh install unpacks the project and Linux
runtime and starts without downloading dependencies or the Grok CLI, so the
first launch works offline. An app updated over an older install keeps its
already unpacked project and runtime, which then install what they are
missing as before. Use Settings → Configure AI
to connect an account. The APK carries no user account or history. It can be
installed alongside the Termux launcher and starts a separate app-private
project. Reinstall with the same signing key to keep that project. Uninstalling
the app deletes its Android app storage. Model usage needs internet access.

If starting fails or takes too long, the start page shows a startup log
(app version, device, free storage, the failure, and the tails of the Android
runtime, project launcher and runtime manager logs) with Refresh and Copy log
buttons, so a remote user can send it for diagnosis. It contains process
output only, no credentials.

The Android foreground service owns the Linux process and keeps running when
the WebView is backgrounded. Device battery policy can still suspend or stop
the service. Opening the app reconnects to the existing gateway or starts the
saved project. Logs are app-private under `files/logs/android-runtime/`.
The packaged PRoot executables and Debian image are documented in
[runtime sources](standalone/REFERENCES.md).

### App-only access, AI wake lock and version code

- The APK keeps a random secret in its private storage and passes it to the
  project as `SAPLING_CLIENT_SECRET`. The WebView presents it as a cookie, so the
  local project refuses requests from every other app on the phone, even ones
  that forge browser headers. AI settings and kernel maintenance pages open
  inside the app for the same reason. A project extracted by an older APK keeps
  its original kernel code and does not enforce this check (one kernel per
  install); install the new APK on a fresh app to get it.
- While any AI run is active, the foreground service holds a partial wake lock
  and releases it only after the project reports that all runs finished
  (renewed every 5 seconds, at most 10 minutes past the last confirmation).
  The chat shows a reminder to keep the screen on, because OEM battery policies
  can still pause the app.
- Vendor freezers (for example ColorOS "Hans") freeze the app a few seconds
  after the screen turns off despite the foreground service: they drop its
  wake locks and network, which stalls first-launch `npm ci` and AI runs. On the
  first launch the standalone app asks once to ignore battery optimization
  (`REQUEST_IGNORE_BATTERY_OPTIMIZATIONS`) and offers the app's settings page
  for vendor "Allow background activity" switches. If you skipped it, open the
  system app settings → Battery yourself.
- `versionCode` is derived from `kernel/manifest.json`
  (`MAJOR*1000000 + MINOR*10000 + PATCH*100 + launcher_revision`; 1.0.3 →
  1000300). Raise `launcher_revision` in `build.sh` for a launcher-only rebuild.
- Settings → Configure AI opens the AI setup page automatically and returns
  to the chat when you finish. Sign-in links (Codex/ChatGPT) open the system
  browser. Grok Build has no in-app sign-in: import its account file. These page
  changes are part of the project kernel, so an app extracted by an older APK
  needs a fresh install to get them.
- Android 13+ shows the service notification only after the user allows
  notifications. The APK does not request this permission yet.

### Styled picker for dropdowns

`build.sh` bundles `kernel/ui/setup/select-sheet.mjs` as `res/raw/select_sheet.js`, and
`MainActivity` runs it on every project page it loads (chat, settings, AI setup, help,
maintenance and the user's own pages). On a touch screen a tap on a `<select>` then opens a
styled bottom sheet instead of the system list; the select keeps its value and events, so
page logic is unchanged. Pages that already installed the picker ignore the second copy. This
works whatever the age of the project's own files, because the source comes from the APK.

### Kernel update after an APK update

The project is extracted on the first start only, so an APK update would not
reach it. On the first start after an update (the package's `lastUpdateTime`
changed), `KernelRefresh` reads the APK's `project.tar.gz`, stages its source
files (no dependency trees, `.runtime/` or `data/`) and updates each file that
`kernel/manifest.json` lists: a file is replaced only when it still matches the
installed manifest or is missing, so local edits are kept and logged in the
startup log. Application files (chat UI, Skills, data) are never touched. The
configuration page rebuilds itself when its sources change. Changed kernel
dependencies are not installed by this step.

### Phone control (standalone only)

The standalone APK has an accessibility service, "Saplingagent phone control",
that lets the project's AI operate other apps (for example a browser) when you
ask it to. Turn it on in Android Settings → Accessibility → Saplingagent phone
control. Sideloaded apps on Android 13+ may first need App info → ⋮ → "Allow
restricted settings". It can read everything on screen, including typed
passwords; turn it off when you do not use it.

- The foreground service runs a loopback HTTP bridge on an OS-assigned port,
  writes the port to `files/.android-runtime/phone-bridge` and binds that file
  into PRoot at `/run/saplingagent-phone-bridge`. Requests are
  `POST /phone/<action>` with `Authorization: Bearer <app client secret>`;
  anything else returns 401 `APP_CLIENT_REQUIRED` or 404.
- The port file is emptied before the bridge starts, when it fails to start and
  when the service stops, so the MCP tools never send the secret to a port the
  app no longer owns; an empty file makes them report `PHONE_UNAVAILABLE`.
- Each request (line, headers and body) must arrive within 3 seconds of being
  accepted; four requests are served at a time, so idle local connections cannot
  hold phone control for long.
- Actions: `status`, `open_settings`, `screen` (accessibility tree of the active
  window, optional screenshot), `screenshot` (Android 11+), `tap`, `swipe`,
  `scroll`, `type`, `key`, `open` (app package or URL), `apps`. When the service
  is off, actions other than `status`/`open_settings` return 409
  `PHONE_CONTROL_DISABLED`.
- The project's MCP server registers matching `phone_*` tools only when the
  bridge file exists, so desktop and Termux catalogs are unchanged (see
  `backend/mcp-runtime/CONTRACT.md`).
- The MCP tools are project (application) code: an app extracted by an older APK
  needs a fresh install, or the AI can copy the new MCP files into its project.

#### Floating window

While the AI operates another app, a translucent window at the top of the screen
shows the app, the current step and the one before it, with a Stop button.

- It appears with the AI's first phone action in a run and closes when the
  project reports no active AI run (checked every second meanwhile), or 60
  seconds after the last action if that status cannot be read. It is hidden
  while Saplingagent itself is on screen.
- Settings page → "AI floating window: on/off" (default on). When off, the AI
  works the same without the window, so there is no Stop button either; stop it
  in the chat.
- Stop refuses every further phone action with 409 `PHONE_STOPPED_BY_USER` until
  no AI run is left. It also cancels the conversation when exactly one is
  running; with several, the others keep running without phone control.
- It is an accessibility overlay of the phone-control service and needs no extra
  permission. Touches pass through it except on Stop. It hides during
  screenshots, is left out of `screen`, and moves to the other end of the screen
  before a tap or swipe that would start under it.
- Typed text and the content of input fields are never shown. Actions may carry
  `purpose`, the AI's own short description, which is shown first. That field
  comes from the project's MCP files; without it the step alone is shown.
- Code: `PhoneOverlayState` (when and what, tested by
  `test/PhoneOverlayStateTest.java`), `PhoneOverlay` (views), `PhoneStep` (texts).

### Account and assigned AI (standalone only)

Signing in connects to our AI and sets it up without a choice; it can be skipped. See [ACCOUNT.md](ACCOUNT.md).

### Command line (standalone only)

"Command line" on the start screen and on the settings page opens a Bash shell in
the project's Linux system, in the project folder. It keeps its folder and
variables between commands and also works while the project does not start.

- The AI uses the same shell through the MCP tools `console_run`, `console_read`
  and `console_stop` (bridge actions of the same names); its commands appear
  with "AI $". One command runs at a time. This needs no accessibility service.
- Stop sends SIGINT, 2 seconds later SIGKILL, and at last ends the shell; the
  next command opens a new one in the same folder. An unused shell ends after
  10 minutes.
- There is no terminal behind it: programs get no input, and full-screen
  programs (vim, top) do not work.
- The Linux system contains ping, telnet, dig, nslookup and nc. An APK update does
  not replace that system: when one of them is missing, the next start adds them
  from the packages in the APK (`assets/network-tools.tar`), without a download.
- Code: `Console` (shell), `ConsoleStream` and `ConsoleText` (tested by
  `test/ConsoleTest.java`), `ConsoleActivity` (page).

### Clash VPN (standalone only)

"VPN (Clash)" on the start screen and on the settings page imports the user's own
Clash profile (YAML file or https subscription link) and runs it with the mihomo
core as an Android VPN. Android asks for permission the first time.

- The profile's proxies, groups, rules and DNS servers are kept. Ports,
  controllers, TUN and interface settings are replaced (`clash/core/clash.go`).
- Every app uses the VPN, also this one with its AI and command line. The core's
  own connections are let out with `VpnService.protect()`.
- `ClashVpnService` runs in its own process (`:vpn`), which ends with the VPN: a
  failure of the core does not touch the project or an AI run.
- Profiles contain passwords. They are in `files/clash`, outside the project and
  its Linux system, and are left out of packaged apps.
- The AI can read the state and test servers (`vpn_status`). It cannot import
  profiles or turn the VPN on or off.
- `ping` in the VPN goes directly to the address, or is answered by the core for
  the placeholder addresses (198.18.x.x) that names resolve to. It does not measure
  the proxy; "Test speed" does.
- **License:** the core and its address lists are GPL-3.0, so an APK (also a
  packaged app) may only be passed on under GPL-3.0 with its source. The license
  texts are in the APK and on the VPN page. This repository's own source stays MIT.
- `clash/build.sh` builds the core; it needs Go 1.21 or later and Android NDK
  28.2.13676358. `clash/build.sh test` runs its tests.

## Stopping the Linux runtime (standalone only)

PRoot ignores SIGTERM, so `Process.destroy()` does not end the project.
`LinuxRuntime.end()` asks the project's launcher to stop, waits 8 seconds, then
kills PRoot's first process, which ends everything PRoot runs (Android blocks
SIGQUIT in an app's child processes, so PRoot never receives it). It runs when the service
stops (30 minutes in the background, or Stop in the notification) and before
every start. Without it a reopened app found the old project, its new service
exited, and phone control and the AI wake lock stayed off.

## Standalone APK with a preset AI (MiniMax)

The same full standalone APK can ship with an AI connection already saved, so
the Agent works on first launch without Configure AI:

```bash
SAPLING_ANDROID_AI_KEY_FILE=local-secrets/api-keys/minimax.json \
  bash kernel/android-app/build-standalone.sh HEAD dist/Saplingagent-Android-Standalone-MiniMax.apk
```

`seed-ai.mjs` saves the preset through the normal AI configuration store:
Claude Agent engine, Anthropic protocol, `https://api.minimaxi.com/anthropic/v1`,
model `MiniMax-M3` (override with `SAPLING_AI_BASE_URL`, `SAPLING_AI_MODEL`,
`SAPLING_AI_LABEL`, `SAPLING_AI_CONTEXT`, `SAPLING_AI_MAX_OUTPUT`). The files go
into the packed project's `local-secrets/`; Settings can still change them.

`SAPLING_AI_ENGINE` and `SAPLING_AI_PROTOCOL` select another engine. Example for
an OpenAI-compatible gateway serving Grok models:

```bash
SAPLING_ANDROID_AI_KEY_FILE=local-secrets/api-keys/grok-openmiao.json \
SAPLING_AI_ENGINE=codex SAPLING_AI_PROTOCOL=responses SAPLING_AI_LABEL=Grok \
SAPLING_AI_BASE_URL=https://openmiao.cn/v1 SAPLING_AI_MODEL=grok-4.7 \
  bash kernel/android-app/build-standalone.sh HEAD dist/Saplingagent-Android-Standalone-Grok.apk
```

Use Codex with `responses` for that gateway (checked 2026-12-24). With Claude
Agent it returns 502 on the request after a tool call, because it does not
accept the replayed thinking blocks.

- **The key is inside the APK.** Keep it private, never attach it to GitHub
  Releases, and rotate the key if the APK leaks.
- The preset applies to a fresh install. An install updated over an older one
  keeps its already unpacked project and its existing AI settings; uninstall
  first (this deletes that app's data) to use the preset.

## Memory: what stays running (standalone only)

- One Node process runs both the launcher and the runtime manager
  (`SAPLING_SINGLE_PROCESS=1` in `standalone/start.sh`); every Node process
  uses a smaller young generation (`--max-semi-space-size=4`).
- Resident while the app runs: runtime manager and gateway, the Agent service.
  On demand: workspace, page builder (and pdf editor), started by their first
  request and stopped after 10 idle minutes. AI engine processes already start
  per conversation.
- The chat page is served from its last build (`frontendMode` auto); Vite runs
  only while `front/` is being edited and stops after a background rebuild.
- Background tiers: when the app leaves the screen the runtime is told and
  services idle for 2 seconds stop within a few seconds. The chat page
  stops its page-context heartbeat and long poll while hidden, so the page
  builder can stop too. This has to happen early: some phones (seen on
  ColorOS) freeze the whole app, foreground service included, about 5 seconds
  after it leaves the screen, and nothing runs until it returns. After 5 minutes with no AI run the
  page is parked on a blank document, which stops its polls and releases the
  page's renderer memory (a page with an unsent draft is kept and only its
  timers pause); returning reloads the same page. After 30 minutes with no AI
  run the whole project stops and the notification goes away; reopening the
  app starts it again (on a phone that freezes background apps this check
  only runs when the system lets the app run again). Memory-pressure callbacks stop idle services at once.
- "保持常驻 / Keep running" on the settings page (next to Package as app)
  skips the 30-minute stop. The page is still parked while hidden.
- Startup time per service and memory per process are on the settings page
  (services table) and in `logs/runtime-manager/`.

## Packaging a derived app on the phone (standalone only)

Users can turn their modified project into a new app that others install.
**Package as app** is on the start screen and on the runtime page, where it
uses the `SaplingagentAndroid.packageApp()` WebView bridge (it only opens the
native dialog). The runtime page comes from the project's kernel, which an APK
update does not replace, so the app also adds the button to that page after it
loads (projects extracted by an older APK show it too). The user enters a name
suffix, may pick an image as the new app's icon, and taps **Package**:

- **Base:** the installed APK (`ApplicationInfo.sourceDir`). Its entries are
  copied byte for byte, keeping their compression (`ApkDeriver`).
- **Name:** `<this app's name>.<NN>-<suffix>`, for example
  `Saplingagent（本机）.01-修改`. `NN` is a per-phone sequence. The label is
  written as a literal into every `android:label` (`AxmlPatcher`).
- **Package:** `<this package>.d<NN><first 6 hex of the signer SHA-256>`. The
  share provider authority `<package>.share` is renamed with it. Class names
  stay the same. The versionCode stays the same.
- **Icon:** without a picked image the new app keeps this app's icon. With
  one, the middle square of the image is scaled into the visible 288 of a
  432-pixel layer and written over `res/drawable-xxxhdpi/ic_package_image.png`
  (a transparent placeholder in every APK), and `AxmlPatcher` points
  `android:icon` at `@mipmap/ic_package_icon`, an adaptive icon with that
  image on white. The installed app's own icon cannot change; only a newly
  packaged app gets the picked one.
- **Contents:**
  - `assets/debian.tar.gz`: the live Linux system, with Grok Build and
    anything installed with apt or npm. `dev`, `proc`, `sys`, `run`, `tmp`
    and the project mount point are kept as empty directories. `root/.npm`
    and `root/.cache` are left out.
  - `assets/project.tar.gz`: the live project, including pages, Skills,
    chats, files, Git and the AI tools in `.runtime/android-tools`.
  - Always removed: `local-secrets/` (AI accounts, keys and the MiniMax
    preset), `.cache/`, `logs/`, and runtime state (`.runtime/tmp`, launcher
    temp/build, `go-path`, `mcp-access`, `*.lock`/`*.flock`, address and
    session files, android-tools staging/cache/locks). Whoever installs the
    app signs in with their own account.
  - `assets/derivation.json`: name, package, number, time, base app and signer.
    No user data.
- **Links:** PRoot records symbolic links as host paths
  (`/data/user/0/<package>/files/...`). `TarGzWriter` writes them back as
  in-PRoot paths (`/usr/...`, `/opt/saplingagent/<folder>/...`), so they work
  under the new package. Times are whole seconds, and the archived
  `.runtime/tool-bindings.json` fingerprints are rounded to match, as the APK
  build does.
- **Signing:** APK Signature Scheme v2 and v3 with apksig (from Build-Tools
  `lib/apksigner.jar`; `build.sh` includes `com/android/apksig/**`). The key
  is an RSA key in this phone's Android Keystore. It cannot be exported, and
  it is lost when the app is uninstalled.
- **Output:** the result is kept in `files/derived/` (only the latest one) and
  shared through the system share sheet (`ShareProvider`, read-only, not
  exported). On Android 10 and later it is also saved to
  `Download/Saplingagent`. Temporary files are in `files/.derive` and are
  removed afterwards. Packaging needs about three times the base APK's size in
  free storage.
- **Limits:**
  - The project keeps running while it is packed. Finish AI runs first.
  - Each package is a new app. Installing over an earlier derived app does not
    replace its unpacked project.
  - Packaged apps are for sharing, not for sale.

Host test: `bash kernel/android-app/test/derive-test.sh` builds a small
standalone APK, derives from it with a throwaway key, and checks the result
with `apksigner verify`, `zipalign -c`, `aapt2 dump badging/xmltree` and the
archive contents.

## Termux launcher build and signing

Use a JDK 17 or later, Android SDK Platform 35, Build-Tools 36.0.0 and Node.
From the project root, pass the exact name of the installed project folder.

```bash
bash kernel/android-app/build.sh Saplingagent-Android-1.0.3-80c52b89
```

The default output is `dist/Saplingagent-Android.apk`. An optional second
argument changes the output path. Set `SAPLING_ANDROID_JDK` and
`SAPLING_ANDROID_SDK` when the toolchains are outside their standard locations.
The generated private signing key and password file stay in
`local-secrets/android/`. Keep the key for later updates to this app.

## Phone setup

Install and configure the phone project using the
[Android guide](../../docs/android-install.html). The launcher can connect to
the running project as soon as you open it. For one-tap startup from a stopped
project, set `allow-external-apps = true` in `~/.termux/termux.properties` in
Termux, run `termux-reload-settings`, and grant the Saplingagent app the Termux
command permission when prompted. Termux grants this permission per app.

When the launcher starts the backend, it asks Termux to hold its service wake
lock. The wake lock is shared by Termux sessions, so a launcher attempt does
not release it when the attempt ends. You can release it from Termux when
finished. The launcher only issues the startup command for the configured
project folder. The app checks the project identity in the existing
loopback runtime status, then connects to its local gateway. Account credentials
stay in the installed project. See the
[Termux command documentation](https://github.com/termux/termux-app/wiki/RUN_COMMAND-Intent)
and [Android signing documentation](https://developer.android.com/studio/publish/app-signing).

On devices that pause Termux when the launcher is foreground, allow Termux to
run in the background in the phone's app battery settings. The Saplingagent
app uses the existing project gateway at the default port 5173 or a nearby
port selected by that gateway.

The launcher keeps the chat page open during short loopback timeouts. A
longer delay shows a reconnection message and preserves the page. A cold
launch asks Termux to start only after two checks confirm that the project
has no listener. An already opened app offers an explicit restart when the
backend has stopped.
