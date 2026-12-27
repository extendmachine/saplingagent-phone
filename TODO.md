# Current progress of SeedAgent

## Bug fixes in Android account, link and runtime helpers — TASK-20261226-002

- 2026-12-26, Antigravity, `main`, starting from `4acdab2`. Owner request: fix the bugs found in the previous code review while respecting intentional behaviors from project history. Launcher revision 13 (`versionCode` 1000413).
- Fixed:
  - `Account.java`: added a `session` epoch counter so an in-flight `update()`/`fetch()`/`token()`/`openLink()`/`prepareAi()` cannot write stale tokens, lines, keys, balance or AI settings back after `signOut()` (or across account switches); `update()` now also reopens `AiLink` when the WireGuard private key changes (e.g. after `VPN_PUBLIC_KEY_IN_USE`), not only when `lines` changes; `fetch()` validates `api_base_url` host and defaults `https` URLs to port 443; `prepareAi()` skips writing `http://127.0.0.1:0/v1` when neither `direct` nor `port` is set; `signOut()` separates device removal from `/auth/logout` so a failed device call does not skip logout, reads the current tokens right before logout, and null-checks `device` in `isThisDevice()`.
  - `AiLink.java`: moved DNS resolution and binder IPC outside `this` using a dedicated `connectLock` (keeping `open()` lock-free before `connect()`, unbinding outside `this`, and waking `bound()` when `close()` runs) so slow DNS/IPC does not block `close()`, `lineName()` or `state()`.
  - `AccountActivity.java`: caught `RejectedExecutionException` in `poll` when racing with `onDestroy()`, and filtered `null` device entries safely in `showDevices()`.
  - `StandaloneRuntime.java`: replaced `process.destroy()` with `if (process.isAlive()) process.destroyForcibly()` in the `finally` blocks of `addNetworkTools()`, `addAccountEngine()` and `assignAi()` because PRoot ignores SIGTERM.
- Deliberately kept unchanged (confirmed intentional from git history and docs):
  - `MainActivity.java`: host-only `sapling_client` cookie on `http://127.0.0.1`, `inApp()` allowing any `127.0.0.1` port in standalone mode (`c0df4c3`, needed for dynamic AI settings/maintenance ports), and `HIDE_AI_CHOICE` (`dec93fc`).
  - `assign-ai.mjs`: outer `catch` for workspace load errors leaves `left` unchanged so a customer-modified workspace does not cause an infinite startup retry loop (`dec93fc`).
  - `link.go`: unauthenticated `127.0.0.1:<port>` forwarding for `/health` and the Claude engine (`ACCOUNT.md`).
  - `AccountActivity.java`: `onBackPressed()` moving task to back while undecided, `signOut()` resetting skip state, and Refresh setting `restartWanted` while staying on the account page (`95376c3`, `ACCOUNT.md`).
- Self-checks on host: `bash kernel/android-app/test/derive-test.sh` compiled all Android Java sources against Android 35 and passed (`derive-test: OK (derived.apk)`); `AiWakePolicyTest`, `ConsoleTest`, `PhoneOverlayStateTest` and `RuntimeRecoveryTest` compiled and passed; `node kernel/build-manifest.mjs --maintainer` and `--check` passed (416 owned source files).
- Not verified / pending: standalone APK rebuild and on-device testing of sign-in, sign-out race, `VPN_PUBLIC_KEY_IN_USE` recovery and slow-DNS link close. Human acceptance not performed.

## Sign-in with an assigned AI in the Android app — TASK-20261226-001

- 2026-12-26, Claude Code, `main`. Owner request: after signing in the app reaches our AI through its own encrypted link and the AI is assigned; without an account users enter their own API key; conversations stay on the phone. Launcher revision 8 (versionCode 1000408). Described in `kernel/android-app/ACCOUNT.md`.
- Checks with a test server on the Mac (account API, WireGuard, Claude-style AI) and Android 15 ARM64 emulators: upgrade and fresh install; wrong password, 6-digit code, device limit with removal; a dead line is skipped; answers stream through the link; session renewal, revoked session; offline and back; killed link process back within 6 s; reopening the app; the link works while the Clash VPN runs with a proxy that cannot carry UDP; another account, OpenAI-type group; signing out keeps conversations and own AI settings, signing in again continues them; skipping. The account file is encrypted, no key or token in the logs. Core tests and the packaging test pass.
- 2026-12-26, launcher revision 12 (versionCode 1000412), owner's report: `ping` and `telnet` were missing on the phone. An update does not replace the Linux system, so `ping`, `dig`, `nslookup` and `nc` reached only new installs; `telnet` was never included. The next start now adds missing ones from packages in the APK, offline.
- 2026-12-26, launcher revision 11 (versionCode 1000411), owner's request after the first sign-in on the phone: no AI choice while signed in. The old conversation still used Codex, so no request reached the server. Now the account's AI is always active, all conversations move to it, and the choice is hidden until signing out.
- On the owner's phone with clawtask.shop: sign-in, encrypted link and balance work (1000409); with 1000412 the AI choice and "Configure AI" are gone, the server's AI answers in the old and in a new conversation (15 to 45 s) and runs commands, and the update added ping, telnet, dig, nslookup and nc (ping to 223.5.5.5: 101 of 101; telnet connects).
- 2026-12-26, launcher revision 10 (versionCode 1000410): the sign-in page corrects full-width characters in the email. On the owner's phone the keyboard turned `.` into `。`, so the address was refused.
- 2026-12-26, launcher revision 9 (versionCode 1000409), agreed with the server session: the server now picks account and model (`auto`), without groups; the app uses the Claude engine on `/v1/messages`. A project from an older app version gets that engine from the APK instead of downloading it. Refused requests show their reason after about 40 s instead of 4 minutes.
- Checked against the real server code and WireGuard gateway in local containers (same code as clawtask.shop, upstream AI simulated) on the emulator: sign-in, link, an answer with a command run on the phone, Stop, no balance, no AI account, update of a project without the engine and without the npm registry, a phone removed on the server registers again by itself. The server session tested tool rounds with a simulated Grok (12/12 for both account types).
- Server bandwidth is about 1 Mbps and every AI step sends 120 KB or more: expect at least a second per step; raise it before wider use.
- Not verified: images, a network in mainland China (UDP may be limited), long use and battery, IPv6, an app packaged on the phone.
- [ ] Captcha, registration and password reset are not in the app.

## Command line and Clash VPN in the Android app — TASK-20261225-004

- 2026-12-25, Claude Code, `main`. Owner request: a command line that the AI may use for its own tests, and a Clash VPN that runs the user's imported profile. Launcher revision 7 (versionCode 1000407). Described in `kernel/android-app/README.md`.
- Checks: `ConsoleTest`, packaging test (derive-test), MCP 9/9, Clash core tests. On an Android 15 ARM64 emulator with a fresh install: ping, nslookup, Stop (also for a loop of the shell itself), folder and exit codes kept; a wrong profile shows its reason; with a test proxy on the Mac foreign traffic went through the proxy and Chinese sites directly, also from the command line; server choice, speed test; killing the VPN process left the project running and the network working; Grok ran ping by itself with the VPN on.
- 2026-12-25, OPPO PGKM10 (Android 15, Wi-Fi), fresh install: ping 223.5.5.5 66/66 at 24 ms on average, Stop, nslookup; Grok pinged baidu.com by itself through the command line; VPN with a test profile: import, consent, one site through the proxy and the others directly, speed test, turning off, network afterwards. Fixed there: black screenshots of the command line, Chinese keyboard mode, newest lines hidden after reopening or behind the keyboard.
- Not verified: the owner's own profile, a subscription link, switching between Wi-Fi and mobile data, long use and battery, UDP and IPv6 through a proxy, an app packaged on the phone. Ping times to other hosts are wrong on the emulator, also with Android's own ping.
- An APK update keeps the installed Linux system and MCP files: older installs lack ping (see README) and the AI's `console_*` tools. A fresh install has both.
- Before a public APK: it contains the GPL-3.0 Clash core, so it must be passed on under GPL-3.0 with its source: publish the exact commit it was built from, and say so in the release notes.

## Android floating window while the AI operates other apps — TASK-20261224-004

- 2026-12-24, Claude Code, `main`. Owner request: show in a transparent window what the AI does outside the app, only while it runs, with a switch in settings to turn it off. Done as described in `kernel/android-app/README.md` ("Floating window"); launcher revision 3 (versionCode 1000403).
- Checks: Android sources compile and dex; `PhoneOverlayStateTest` and `AiWakePolicyTest` pass; MCP suite 8/8; settings page tests 13/13; localization 9/9; Agent accepts the session list and cancel with the service token only. Runtime-manager suite: the same 3 failures as before the change. The switch works in a browser on the new settings page and on the previous one.
- Phone test passed on PGKM10 with APK 1000404 (details: AI_TASKS.md, TASK-20261224-010). Not checked: a fresh install, several conversations at once.
- Installed apps need the new APK. The `purpose` text needs the new MCP files, which an APK update does not replace.
- Open: with several running conversations, Stop refuses phone control but cancels none.

## Android Grok test connection — TASK-20261224-008

- [ ] Before a release: build without the Grok preset, delete the private Grok APKs and ask the owner to revoke the key (it is also used by the iOS test builds).

## iOS edition

- Moved to its own project folder, `../25.3.2 手机版本-ios`, on 2026-12-25 (TASK-20261225-003). Its status, open checks and tasks are kept there.

## Start after a forced stop when the old process ID was reused — TASK-20261222-001

- 2026-12-22, Claude Code, `main`. The phone app exited after about 2 s with "Stop this application before kernel maintenance or starting another instance." although nothing ran: Android had killed it, its saved pid was reused by another program, and the check only asked whether the pid exists. Now all runtime, dependency, update, restore and MCP checks prove the owner's identity (rules in kernel/CONTRACT.md, "Process ownership records"), and a start lock left by a killed start is taken over. APK launcher revision is 2 (versionCode 1000402).
- Checks: kernel 48/48 on macOS plus one Linux-only test skipped there; the new tests 7/7 on ARM64 Linux as a normal user, including 8 simultaneous starts over an abandoned lock. Launcher, runtime-manager, configuration, MCP and scripts suites: same failures as before the change; two further failures under parallel load passed 3/3 when run alone. Manifest `--check` OK.
- Phone-like container (project and Debian system from the MiniMax APK, one app uid, hidden foreign processes, offline, chroot instead of PRoot, preset AI removed): the old kernel gave the reported error when the pid belonged to another user; the new kernel started from that same old record; a second start was still refused while running; a reused pid of the same user plus a leftover start lock also started.
- Phone, read-only, through the installed PRoot: start time and command line are readable, another app's pid answers "not permitted" and is hidden.
- Not verified: an APK with this fix on a phone. Installed apps need that APK; kernel files edited on the phone are kept and not updated. Derived (packaged) apps cannot be updated with the official APK.
- Open: `linux-install.lock` left by a stop during dependency installation still blocks a start; configuration-page locks (kernel/configuration) still use the plain pid check; macOS and Windows have no start-time check.
- Found: the MiniMax APK (1000401) contains only the Codex tool. Its preset engine Claude is downloaded on the first start, which fails without network access (TOOL_INSTALL_FAILED). Possible cause of the first customer start failure, not confirmed.

## Icon choice when packaging an app on the phone — TASK-20261220-001

- 2026-12-20, Claude Code, `main`. Owner request: change the app icon only when packaging; the user picks the new app's icon in the phone packaging dialog. Done: the "Package as app" dialog has an icon preview with "Choose image" / "Use current icon"; the picked image is cropped to its middle square and becomes the derived app's adaptive icon (see kernel/android-app/README.md). Without a pick the derived app keeps the current icon; the installed app's icon never changes at runtime. The start screen shows the app's own icon, so a packaged app shows its picked one.
- Checks: `kernel/android-app/test/derive-test.sh` OK with the new icon checks (picked icon in the derived manifest, base APK icon unchanged, image entry replaced byte for byte, patch without icon unchanged); manifest `--check` OK. Phone (ColorOS, Android 15): the system install screen of a host-derived test app showed the picked image as its icon; that test install was cancelled, nothing was installed.
- Not verified: the picker and dialog on a phone (needs a standalone APK built from this commit), a launcher with a circular mask.

## Resident or on-demand services, auto frontend, phone memory tiers — TASK-20261216-001

- 2026-12-16, Claude Code, `main` (`ea6394e` … `4b6eeed`). Owner request: implement the agreed plan (slow-starting parts stay resident, fast ones start on use; share common parts). Done: plan phases 0–3. Not started: phase 4 (one main app hosting several projects) and phase 5 (shared application dependencies, needs an owner-approved rule change).
- Phase 0, measuring: status and the settings page show startup/wake time per service and memory (RSS) per process; `lastReclaim`/`reclaimHistory` say why an on-demand service is still awake.
- Phase 1: the Android app runs launcher and runtime manager in one Node process (`SAPLING_SINGLE_PROCESS=1`) with `--max-semi-space-size=4`.
- Phase 2: `lifecycle:"on-demand"` services (workspace, page builder, pdf editor; project services may opt in) sleep behind a proxy on their usual port, start on the first connection and stop when idle (10 min; 2 s in the background; at once on memory pressure). Android reports foreground/background/trim; "保持常驻 / Keep running" tile on the settings page; whole project stops after 30 background minutes without an AI run; the chat page stops its page-context heartbeat and long poll while hidden.
- Phase 3: `frontendMode:"auto"` (Android default) serves the last build of `front/`, runs Vite only while `front/` changes and rebuilds in the background.
- Found on the phone (OnePlus/ColorOS): about 5 s after the app leaves the screen the system freezes the app's whole process group (`cgroup.freeze=1`), foreground service and battery whitelist notwithstanding. Nothing runs until the app returns, so reclaim happens in those first seconds (checks at 0, 1, 2.5, 4, 8, 15 s with a 2 s idle limit).
- Checks (Mac): runtime-manager 80 tests, 77 pass, the same 3 failures as before the change (registered frontend/backend order, two static-mode build tests); new on-demand test (sleep, wake, busy keeps it, reclaim, restart, activity endpoint, background stop within seconds) and front-auto tests pass; status 12/12; kernel 42/42; localization 9/9; launcher and scripts/test unchanged against the baseline; front 105/105 and `tsc` OK; derive-test OK; manifest `--check` OK (381). Browser preview of the built chat page: 11 page-bridge requests in 9 s while visible, none in 10 s hidden, resumed when visible.
- Checks (phone, release APK from `46d3705`, `adb install -r` over the existing install): baseline before the change 6 Node processes, about 333 MB PSS. After: chat page open 4 Node processes; on the settings page HOME → workspace and page builder stopped within 3 s, frozen at about 5 s; in the background the Node processes total about 129 MB PSS (manager 57, Agent 71) plus the app's UI process 78 MB; returning unfroze at once, both services started again for the chat page and it rendered normally. Earlier debug build: startup 2.4 s, waking workspace/builder about 0.3 s. Final release APK from `4b6eeed` (not debuggable) installed: chat page renders; settings page → HOME: one service stopped within 1 s, the other within about 10 s, no freeze yet at 12 s on that run (the freeze delay varies). The phone's screen timeout is back to 5 minutes.
- Not reached on existing installs: an APK update does not replace the project's own chat page (`front/`), so the hidden-page change reaches new installs only; on the owner's phone the page builder stays awake (frozen) while the chat page is in the background.
- Not verified: the 30-minute background stop (the frozen app cannot run its check; it runs when the system lets the app run again), auto-mode Vite switch after a front edit on the final build, dark mode.

## Styled picker on every page, plus phone fixes on the chat page — TASK-20261215-004

- 2026-12-15, Claude Code, `main`. Owner request: the chat page and every other page should get the same styled dropdown; fix whatever else needs fixing.
- Picker (`kernel/ui/setup/select-sheet.mjs`): title from the field's own label (`<label for>` too), search box for lists over ten entries (model catalogues), Android back button closes it, light or dark sheet to match the page, dark backdrop on dark pages.
- Everywhere: the Android app bundles the picker (`res/raw/select_sheet.js`, made by `build.sh`) and runs it on every project page it loads, so the chat page, help, maintenance and the user's own pages get it even with old project files. The kernel control page and help page also embed it; the chat page installs its own application copy (`front/select-sheet.mjs`) for phone browsers.
- Chat page on touch screens: header language/settings, conversation selector, new-conversation, engine/model selectors and buttons are finger-sized (36–38 px, 13 px text); "正在加载模型…" no longer shows twice; "历史记录不可用" no longer shows twice.
- Checks: front tests 105/105 and `tsc -b` OK; kernel 42/42; status page 12/12; setup UI 54/54 and `tsc` OK; launcher language 5/5; localization 9/9; ai-config 99/99; derive-test OK; manifest `--check` OK (378). Browser preview of the chat page at 360 px: picker opens with the right title and options, back closes it, search filters a 30-entry list and shows an empty state, choosing fires `change`, controls 36–38 px, no horizontal overflow.
- Phone (standalone APK from `4517ce2`, no preset key, `adb install -r`): on the phone's existing, older chat page the engine dropdown opened the styled sheet (Codex / OpenCode / Claude Agent ✓ / Grok Build) through the app's injection; the Android back button closed it and left the page and selection unchanged; the help page language dropdown opened the sheet ("语言", 简体中文 ✓) and back closed it. Nothing was changed or saved; the phone was left on the chat page.
- Noticed, not changed: the help page still describes only the desktop install (macOS/Windows terminal); there is no Android section.
- Not done: an APK update still does not replace the phone project's own chat-page files, so the chat-page size fixes reach new installs only (the picker reaches every install through injection).

## Styled picker instead of the system dropdown list — TASK-20261215-003

- 2026-12-15, Claude Code, `main`. Owner request: tapping a dropdown on the settings or AI configuration page still opened the plain system list.
- New `kernel/ui/setup/select-sheet.mjs`: on touch screens a tap on a `<select>` opens a bottom sheet (grip, title from the field label, large rows, check mark on the current choice, slide-up, closes on backdrop tap or Escape). The `<select>` stays the source of truth: choosing sets its value and fires `input`/`change`, so page logic and React state are unchanged. A finger that moves (scrolling) does not open it; mouse and desktop keep the normal list.
- Used by the AI configuration page (`main.tsx`, language, start-from, engine, protocol) and embedded in the runtime settings page (language). Selects now have a drawn arrow instead of the system arrow on both pages.
- Checks: setup UI 54/54, `tsc` OK, status page 12/12, kernel 42/42, manifest `--check` OK (378). Browser preview at 360 px: sheet opens with the right title and options, choosing updates React state (engine change disables the protocol field) and fires the settings page language request, Escape closes.
- Phone (OnePlus, 360 dp, standalone APK built from `ffb633a` without a preset key, `adb install -r`): settings page and AI page both opened the styled sheet instead of the system list; choosing English on the settings page switched the page and back to 中文; the Agent engine sheet on the AI page showed the three engines with OpenCode checked; tapping outside closed it with the value unchanged; scrolling over the fields did not open it. Nothing was saved. Dark mode not checked on the phone.
- Not covered: the chat page (`front/`) selects; they are application-owned and the phone's project copy of `front/` is not refreshed on APK update.

## Phone-friendly settings and AI configuration pages — TASK-20261215-002

- 2026-12-15, Claude Code, `main`. Owner request: phone layout for the runtime settings page and the AI configuration page, waiting states on buttons, a smoother feel; free design.
- Settings page (`kernel/services/runtime-manager/status-page.mjs`), same ids, keys and logic:
  - sticky top bar with logo, language and help icon;
  - hero card with project name, a colored status badge (pulsing while starting) and a full-width Open app button;
  - controls as a two-column icon grid (three columns on wide screens), Stop app as its own red button;
  - services as compact rows with a status dot, PID and a port chip;
  - notes folded into "About these controls" / "What these states mean";
  - spinner on the pressed control until its request settles; light and dark themes; reduced-motion support;
  - on Android, Package as app is shown and Open logs hidden.
- AI configuration page (`kernel/ui/setup/styles.css`, `main.tsx`): mobile-first stylesheet with the same class names (light/dark), tabs as one scrollable segmented row that keeps the selected tab in view, 46 px inputs, sticky Save bar on phones, two-row header on phones, spinner on the pressed button while the page is busy, a spinner on progress messages.
- Android: `KernelRefresh` updates the kernel files of an already extracted project after an APK update (unedited files only), so the phone gets the new pages; see `kernel/android-app/README.md`.
- Fixed on the way: the Package as app line added in TASK-20261215-001 referenced `window` directly and broke 11 status page tests (`node --test kernel/services/runtime-manager/test/status.test.mjs`).
- Verified on the Mac:
  - status page tests 12/12; kernel 42/42; manifest `--check`;
  - setup UI typecheck and all 54 setup tests (`node --test --experimental-vm-modules kernel/ui/setup/*.test.mjs`);
  - derive-test with the new kernel refresh test (untouched file updated, local edit kept, new executable file added, app files and dependency trees untouched);
  - both pages rendered at 390 px in light and dark mode with mock data; the spinner shows on Restart and on Save.
- Seen, not fixed: 3 runtime-manager tests fail before and after this change (`registered independent frontend/backend…`, two static mode tests).
- Phone check 2026-12-15 (OnePlus PGKM10): standalone APK built from `ad3e22f` (no preset key) installed over the existing install with data kept. On the first start the kernel refresh brought the new pages into the extracted project: settings page shows the new layout with Package as app and without Open logs; Configure AI shows a spinner while preparing; the AI settings page rebuilt itself with the new styles; at 360 dp the header first clipped Finish AI settings, fixed in `ad3e22f` (compact controls that wrap) and rechecked on the phone.
- Not verified on the phone: dark mode (the phone is in light mode), the waiting spinner on Save in the AI settings page (checked in the browser only).

## On-phone packaging of a derived app — TASK-20261215-001

- 2026-12-15, Claude Code, `main`. Owner request with five decisions:
  - rebuild from the installed APK;
  - always remove `local-secrets/`;
  - name `<original>.<NN>-<suffix>`;
  - package everything the project uses;
  - licensing is confirmed by the owner, and packages are not for sale.
- New standalone feature **Package as app**, on the start screen and on the runtime page through the `SaplingagentAndroid.packageApp()` bridge:
  - packs the live rootfs (Grok and apt/npm tools included) and the live project, without local-secrets, caches, logs or runtime state;
  - rewrites the manifest package, the share authority and the labels;
  - copies the other APK entries raw;
  - signs v2/v3 with apksig and a key kept in the Android Keystore;
  - saves to `Download/Saplingagent` and offers the share sheet.
- New files: `AxmlPatcher`, `ApkDeriver`, `TarGzWriter`, `AppPackager`, `ShareProvider`, the manifest provider and strings (en/zh). `build.sh` bundles `com/android/apksig/**`. apksig (Apache-2.0) is recorded in REFERENCES and THIRD_PARTY_NOTICES.
- Verified:
  - `kernel/android-app/test/derive-test.sh` passes: v2 signature, zipalign, package `…standalone.d01abc123`, label `Saplingagent（本机）.01-修改`, renamed provider authority, class names unchanged, old v1 signature dropped, local-secrets and locks excluded, PRoot host-path links translated, long paths, replaced bindings;
  - full sources compile;
  - Android policy tests pass;
  - kernel 42/42;
  - manifest `--check`.
- Phone test 2026-12-15 (OnePlus PGKM10, over the MiniMax install, data kept):
  - Packaging works: Android Keystore signing, 607 MB APK in about 40 s, saved to `Download/Saplingagent`; v2/v3 signature, zipalign, package `…standalone.d017090f5`, label and share authority checked on the Mac.
  - **Found and fixed a key leak**: the first package contained the MiniMax key at rootfs `/seed/api-keys/…`. `build-standalone.sh` bind-mounts the preset key at `/seed` and its rootfs tar did not exclude it, so the private MiniMax APK carries an extra copy there. Fix: `--exclude=./seed` in `build-standalone.sh`; the on-device packager skips `seed` (`AppPackager.skipsSystem`, unit-tested with the project rules). The leaked package was deleted from the phone and the Mac. The second package (`.02-2`) has 0 key matches and no `/seed`.
  - Fixed: central records claimed Unix with mode 0, so desktop unzip produced mode-000 files. Copied entries now keep their made-by; new entries use MS-DOS.
  - Not verified: installing and starting a derived app. `adb install` waited on the phone's install confirmation and was stopped; the second package is still in `Download/Saplingagent` for a manual install.
  - Settings page button (owner report: not visible): the runtime page is served by the phone project's kernel files, which the APK update does not replace; the phone project came from the 12-12 MiniMax install, without the button. `MainActivity` now adds the button on `/__saplingagent/runtime` after load (unhides it on newer pages). Script checked on simulated old/new pages; on the phone not yet verified because another session was testing on it.
  - Seen, not fixed: **Open logs** on the phone runtime page fails with `LOGS_UNAVAILABLE` (no folder opener on Android).
  - Grok on the phone: the owner asked to copy the Mac's Grok `auth.json`; Claude does not transfer login tokens. The owner can push the file and import it under Configure AI themselves.
  - Follow-up: the existing private MiniMax APK still has `/seed` in its rootfs (the key is in that APK anyway). Rebuild it with the fixed script before handing it out again. Installs from it keep `/seed` on the phone, but derived packages now skip it.

## Startup log on the Android start page — TASK-20261212-001 (continued)

- 2026-12-12, Claude Code, `main` `42f2c6e`. Owner report: the MiniMax standalone build shows "start failed" on a customer phone that is not available here. The start page now shows a startup log (Refresh, Copy log) when starting fails or times out: app/device/storage/phase, the failure with its cause, extraction and start steps, and tails of the Android runtime, project launcher and runtime manager logs. Launcher revision 1 (versionCode 1000401) updates 1.0.4 installs in place.
- Built `dist/Saplingagent-Android-Standalone-MiniMax.apk` from `42f2c6e` (MiniMax preset, changeable in Settings; sha256 `d45de133073e44a11c953eede1888c1b37f7dea4b8a0f1123bd8072a4cd9c629`).
- Verified: launcher compile, Android policy tests, kernel 42/42, manifest `--check`; APK payload in an ARM64 container: Agent ready (Claude Agent, MiniMax-M3), chat completed. Not verified: the log panel on a real phone; the cause of the phone start failure (unknown until a log is collected). The owner's phone had the 1000400 MiniMax build freshly installed 2026-12-12 21:01 and then disconnected.

## Full standalone APK with MiniMax preset — TASK-20261212-001 (continued)

- 2026-12-12, Claude Code, `main`. Owner clarified: the full standalone APK, with the AI part fixed to MiniMax (not the small chat app).
- `build-standalone.sh` takes `SAPLING_ANDROID_AI_KEY_FILE`; `kernel/android-app/seed-ai.mjs` saves an active Claude Agent API scheme (`https://api.minimaxi.com/anthropic/v1`, `MiniMax-M3`) through the normal ConfigurationStore into the packed project's `local-secrets/` (`615f7b8`).
- Build fix: Termux removed proot 5.1.107.104 (404); `fetch_deb` reuses the ignored vendor cache when it matches the pinned SHA-256 (`28860a4`).
- Engine fix: PRoot `-0` makes the Agent uid 0 and Claude Code refused bypassPermissions as root (exit 1), so the Claude engine could never start in the standalone APK. `IS_SANDBOX=1` is set only when `SAPLING_CLIENT_SECRET` is present and uid is 0 (`b6c4b64`).
- Built `dist/Saplingagent-Android-Standalone-MiniMax.apk` from `b6c4b64` (428 MB, package `org.saplingagent.android.standalone`, versionCode 1000400, existing signing key, sha256 `12c375c90809bae43192c1c0c8805dd4f9046c915398cca6a1fe955f34960ffd`).
- Verified: kernel 42/42 and manifest `--check`; claude adapter tests 15/18 with the same 3 failures before the change (pre-existing); APK payload in an ARM64 container with the client secret set: Agent ready (Claude Agent, MiniMax-M3), a chat completed through MiniMax with a tool call (patched run) and again from the final unpatched APK. Not verified: install and chat on a phone.
- Limits: the key is inside the APK (keep private, never attach to GitHub Releases); the preset applies only to a fresh install (an update keeps the unpacked project and its AI settings). The earlier small app `kernel/android-simple/` remains on main pending the owner's decision.

## Simple MiniMax chat APK — TASK-20261212-001

- 2026-12-12, Claude Code, `main`. Owner request: a simple version with the MiniMax API written in. New `kernel/android-simple/` (see its README): native WebView chat page, Java streaming requests to `https://api.minimaxi.com/v1/chat/completions`, model `MiniMax-M3`. The key is saved in ignored `local-secrets/api-keys/minimax.json` (ledger id `minimax-api`) and injected only at build time.
- Built `dist/Saplingagent-Android-MiniMax.apk` (25 KB, package `org.saplingagent.simple`, versionCode 1000400, signed with the existing local key, sha256 `29e3a3974455ebd5e94a1d7d862a4f80218b61682972f981d3d61d360169504f`).
- Verified: endpoint and model with a live call (MiniMax-M2/M2.1 are retired; `api.minimax.io` rejects the key); APK badging, contents and signature; the key is in the APK and in no tracked file; chat page in headless Chrome with a mock bridge (streaming, folded thinking, code blocks, saved history). Not verified: installing and chatting on a phone (no device or emulator image attached).
- Risk: the key ships inside the APK; keep the APK private and rotate the key if it leaks.

## Phone-version README — TASK-20261210-001

- 2026-12-10, Claude Code, `main`. README.md and README.zh-CN.md rewritten for Saplingagent Phone: what it is, Seed Store link https://clawtask.xin/ (page title checked 2026-12-10: "种子商店 · 好应用，自己开发"), APK install steps from the saplingagent-phone latest release, phone-control safety, keeping it running, Termux/desktop alternatives, building the APK, layout, release assets, MIT license with the upstream URL kept. App and accessibility names match the APK strings; all relative links exist.
- Not changed: the release branch README (showcase), docs pages and the 18 old-repository download URLs. The release page link works only for signed-in collaborators while the repository is private.

## Phone version repository — TASK-20261209-004

- 2026-12-09: the phone version is managed in https://github.com/extendmachine/saplingagent-phone.git (private). main, release and all tags pushed and verified equal to local; local `origin` = new repository, `saplingagent` = previous repository.
- GitHub Release v1.0.4 recreated in the new repository on owner request (https://github.com/extendmachine/saplingagent-phone/releases/tag/v1.0.4, Latest): the same 10 assets from release `56a41635` (four source ZIPs, standalone APK, checksums); downloaded back, checksums and byte equality verified. The new repository is private, so only signed-in collaborators can download them.
- Open decisions: whether installer/download URLs in 18 files should move from extendmachine/Saplingagent (note: the new repository is private, so anonymous downloads from it would fail); default branch (`main` now, project convention for public distribution is `release`).

## GitHub Release v1.0.4 with APK — TASK-20261209-003

- Claude Code, 2026-12-09. Owner request: upload the APK to GitHub Releases; every future release ships source packages plus the APK.
- Published https://github.com/extendmachine/Saplingagent/releases/tag/v1.0.4 (Latest, not draft/prerelease), tag `v1.0.4` → release `56a4163` unchanged. Assets built from `56a41635`, each with `.sha256`: `Saplingagent-{macOS,Linux,Windows,Android}-1.0.4-56a41635.zip` (about 4.1 MB each; audited: no private/runtime/dependency files, `delivery.json` kernelVersion 1.0.4, sourceCommit 56a41635) and `Saplingagent-Android-Standalone-1.0.4-56a41635.apk` (429 MB, sha256 `f4ede722421890ce101fa9aff81658c65320f58652fc2270d11c611091f3b9ff`, versionCode 1000400, embedded source commit 56a41635, built with main `4156897` tooling).
- Verified: APK signing certificate SHA-256 `3019a010…184f` equals the app installed on the OnePlus (updates in place); APK payload offline in an ARM64 container reached `ready` with no downloads and `grok 1.0.106`; all 10 assets downloaded back from GitHub match the local files byte for byte and their checksums. Not verified: installing the release APK on a phone.
- Rule: contracts/release.md "Required GitHub Releases assets", docs/release-checklist.html and AGENTS.md now require these five packages plus checksums for every release; docs/android-install.html points to the latest release APK. These docs are on main only; release branch docs update with the next promotion.

## Standalone APK with pre-installed dependencies — TASK-20261209-002

- Claude Code, 2026-12-09, `main`. Owner request: package the APK and get ready for a new phone (no new phone yet).
- Change: the standalone build prepares the project in the ARM64 rootfs container at its in-app PRoot path with the new `start.sh <project> prepare` mode (Grok Build 1.0.106 into `/root/.grok`, `ensure-dependencies` for kernel/front/backend services and the Codex tool), removes caches, temporary/lock state and `local-secrets/` (only Codex temp dirs, no tokens), and rounds recorded tool mtimes to whole seconds (tool readiness compares exact mtimes; tar keeps seconds).
- Built `dist/Saplingagent-Android-Standalone.apk` from `00c8d3c` (Kernel 1.0.4, versionCode 1000400): 428 MB, sha256 `8a6982f16474a3f4bd74b0a51a2f7a9a5e338ec0b100caefbc026da97e51cbfb`, signed with the existing local key (`local-secrets/android`, so it can update the current phone install). Assets: debian.tar.gz 188 MB, project.tar.gz 239 MB.
- Verified: the APK's own rootfs imported as an ARM64 container with `--network none`, project extracted at `/opt/saplingagent/Saplingagent`, normal `start.sh`: no dependency installation or download, runtime `phase: ready`, front 200, `grok 1.0.106`. Not verified: a real phone fresh install (no new phone yet; PRoot is slower than the container), extraction time and storage on a phone.
- Pending: install on the new phone; it still needs "continue install", the background-running exemption, optional accessibility, and AI sign-in.

## Phone bridge fixes and pre-release check — TASK-20261209-001

- Claude Code, 2026-12-09, local branch `feat/kernel-android-termux`, commit `600d1c3`. Owner request after the read-only review; no push, no main/release synchronization.
- Fixed: the bridge port file is emptied before the bridge starts, on start failure and on service stop (a stop during start no longer leaves a running bridge or a recorded port); each bridge request must arrive within 3 s of accept, four workers, correct status reason phrases.
- Verified on the host: Java compile (launcher build), Android policy tests (AiWakePolicy, RuntimeRecovery), MCP 7/7 including the empty-port-file case, kernel 42/42, manifest `--check`. Standalone APK from `600d1c3` (sha256 `d27aa524…9eaa`) installed over the existing app with data kept. Not verified on the phone: the bridge request deadline and port-file clearing (the phone was locked; the app is not debuggable, so the file is read only through the MCP tools).
- Pre-release suites on this branch: agent-runtime 68/68, app-builder 17/17, workspace 40/40, mcp-access 12/12, ai-config 99/99, front 105/105 plus type check, kernel setup type check. Suites with failures match release `ea168af3` on this Mac (Homebrew Node 26.4.0 without the expected npm path → `TOOL_NODE_REQUIRED`/npm errors; missing Claude SDK): tooling 10, configuration 10, launcher 6, runtime-manager 3, scripts 24 (25 on release), engines 8 (7 on release; the extra shutdown-timing test passes 3/3 alone).
- Publication (owner request 2026-12-09: version 1.0.4, update main and release, tag): the 29 branch commits were applied onto main `68dfcae` (two README.zh-CN conflicts resolved without release-only text), then `c74b0cf` declares Kernel 1.0.4 (manifest, mirrors, current-version docs, CHANGELOG). On that main line: kernel 42/42, MCP 7/7, ai-config 99/99, front 105/105 and type check, manifest `--check`. main pushed `68dfcae..c74b0cf`. Release merge `56a4163` (parents `ea168af` + `c74b0cf`) keeps the release showcase; its difference from main is only the 9 release-only files. `verify-release.mjs --ref release --main c74b0cf --version 1.0.4 --tag v1.0.4` passed. release pushed `ea168af..56a4163`; annotated tag `v1.0.4` (`8a941d4`) → `56a4163` pushed. Not done: a GitHub Releases page and downloadable assets (docs link to the v1.0.4 tag page), visual footer check, on-device bridge check. The local `feat/kernel-android-termux` branch is superseded by main and kept untouched.

## Android phone control for the Agent — TASK-20261208-004

- Claude Code, 2026-12-08, local branch `feat/kernel-android-termux`. Owner request ("let it control other apps, e.g. the browser"); no main/release synchronization.
- Standalone APK: opt-in accessibility service "Saplingagent phone control" plus a loopback bridge (OS-assigned port, Bearer app client secret) bound into PRoot at `/run/saplingagent-phone-bridge`. MCP adds 11 `phone_*` tools (screen tree/screenshot, tap, swipe, scroll, type, keys, open app/URL, list apps) only when that file exists.
- Verified: MCP tests 7/7 (3 new for phone tools), Java compile via the launcher build.
- Phone (fresh install from `af3098f`, sha256 `37dadc2c…0a29`): project started, chat page loaded with the app cookie, battery exemption granted by the owner; phone bridge listening on loopback and refusing requests without or with a wrong key (401 `APP_CLIENT_REQUIRED`). Settings opened in the app, but Configure AI still showed the copy-address text: on Linux `openExternal` returned normally, so the runtime reported `browserRequested: true`. Fixed: it now returns false and the runtime treats that as not opened (kernel configuration/launcher; runtime test extended; configuration+launcher suites 161 pass / 16 fail, identical to unmodified baseline).
- Phone (fresh install from `d7ec020`): Configure AI now navigated to setup on its own, but the AI configuration server refused the same-site page load with 403 `CROSS_SITE`. Fixed: same-site is accepted only for a top-level GET navigation outside `/api/` (new raw-HTTP test; AI configuration suite 99/99).
- Phone (fresh install from `b290a5d`, sha256 `10875952…3156`): Settings → Configure AI opened the AI settings page inside the app automatically (no copy-address step). Not yet exercised: finishing setup and returning, phone-control actions.
- Phone end-to-end (2026-12-08, same install): owner turned on "Saplingagent 手机控制" (bound in `dumpsys accessibility`). Grok imported from a refreshed local account file via Import a copy (the older phone copy had expired); the temporary `/sdcard/Download/grok-auth.json` was then deleted. Finish AI setup returned to the chat page. A Grok turn used phone_status → phone_open (https://www.bing.com, Chrome) → phone_screen → phone_tap (search box) → phone_type (`open source agent`, enter) → phone_screen; Chrome showed `bing.com/search?q=open+source+agent` and the AI reported the first visible result title. ColorOS asked once "Saplingagent（本机）想要打开 Chrome" (answered Open, not "always allow"). The keep-screen-on reminder showed during the run; `Saplingagent:AiRunning` was held 22:00:57–22:02:15 and released after the run.
- Notes: the Grok access token expires about every 12 hours and the project does not refresh it; the AI settings page opened in English while the app UI was Chinese (not investigated); `adb input text` is converted by the Chinese IME unless it is switched to English (test harness only).
- Pending: none required for this task (the bridge check and AI-driven browser test above are done); optional POST_NOTIFICATIONS and Grok token refresh remain open (Android may require "Allow restricted settings" for sideloaded apps). Stale bridge port and idle-connection fixes: TASK-20261209-001.

## Android battery-optimization exemption — TASK-20261208-003

- Claude Code, 2026-12-08, local branch `feat/kernel-android-termux`. Owner request; no main/release synchronization.
- Finding: after a fresh install on the OnePlus PGKM10 (ColorOS, Android 15), ColorOS "Hans" froze the app 9 s after the screen locked (`OAppNetControlService` blacklisted the app uid), released the `LocalStart` wake lock early and stalled first-launch `npm ci` with no CPU or network. The same freeze would stop screen-off AI runs.
- Change: standalone manifest requests `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS`; on the first launch, when not exempt, a bilingual dialog asks for the exemption and links to the app's settings for vendor background switches (asked once per install).
- Verification: kernel 42/42 after manifest refresh; standalone APK from `d004a60` (sha256 `90e4de62…48eb`, versionCode 1000300) installed over the fresh install on the OnePlus. The bilingual dialog appeared on launch and Allow opened the system "allow running in the background" prompt, which is left for the owner to accept. Not yet verified: that ColorOS stops freezing the app with the exemption, first-launch `npm ci` completing with the screen off, and the Configure AI auto-open/return flow.

## Automatic AI setup and sign-in navigation on Android — TASK-20261208-002

- Claude Code, 2026-12-08, local branch `feat/kernel-android-termux`, commits `e943275`..`2ccb5c4`. Owner request; no main/release synchronization.
- The runtime status page opens AI setup in the same page when no browser could open (once per configuration request); AI-only setup returns to the opening app page after finishing; both APKs route `window.open`/`target=_blank` (local pages in the WebView, sign-in sites in the system browser).
- Verified: runtime-manager status tests 12/12 (one test updated from the old copy-address behaviour; suite still has the 3 pre-existing fixture failures), setup UI 53/53 plus new return-address test and type check (kernel dependencies installed locally under ignored `kernel/node_modules`), kernel 42/42 after manifest refresh, APK compile.
- Phone: standalone APK from `2ccb5c4` (sha256 `8ca405a4…d678`) installed over the existing app with data kept. The phone was locked afterwards, so the flow was not exercised on the device. The existing app keeps its originally extracted project, so only the WebView routing reaches it; the auto-open and return pages need a fresh install.
- Pending: owner decision on a fresh install, on-device Configure AI → setup → return flow, Grok import and screen-off AI run; delete the temporary `/sdcard/Download/grok-auth.json` after import.

## Android app-only access, version code and AI wake lock — TASK-20261208-001

- Claude Code, 2026-12-08, local branch `feat/kernel-android-termux` from `44aabe6`. Owner request; no main/release synchronization.
- With `SAPLING_CLIENT_SECRET` (set only by the standalone APK) the gateway/control port, Agent, AI configuration page, kernel maintenance page and Vite dev server require the app cookie or the service token on every request. Internal launcher/worker/readiness probes send the service token. Desktop and Termux behaviour unchanged.
- Standalone APK: app-private secret bound into PRoot and set as a WebView cookie; local settings/maintenance pages stay in the WebView; the service holds a wake lock while `GET /api/status` reports `activeRuns > 0` and releases it after a confirmed idle report; the chat shows a bilingual keep-screen-on reminder. versionCode now derives from the kernel version (1.0.3 → 1000300).
- Verified: new contract/gateway tests and Agent HTTP test, Agent 68/68 (+1 new), AI configuration 98/98, kernel 42/42 after manifest regeneration, frontend 105/105 plus type check and build, JVM policy tests, check APK compile/sign with versionCode 1000300, live Vite gate (401 without cookie, 200 with it). Runtime-manager has 3 and launcher scripts 24 failures that reproduce identically on unmodified `44aabe6` (fixture environment), so they are pre-existing.
- Phone (2026-12-08): built the standalone APK from `6e8aaab` (sha256 `4d5608c5…f9fa`, versionCode 1000300) and installed it over the existing standalone app on the OnePlus PGKM10 / Android 15 with data kept. The app opened the existing project and conversation, the foreground service ran, and on screen-off the `AiCheck` wake lock was taken and released by the monitor within 30 ms with no AI active. The imported Grok access token has expired, so no AI turn could run.
- Not verified: real WebView cookie/settings flow on a fresh install and a screen-off AI run (needs Grok sign-in again). An already installed standalone app keeps its extracted project, so only the wake lock reaches it; app-only enforcement and the reminder need a fresh install. Notification permission (Android 13+) is not requested yet.
- Handover: [Android launcher README](kernel/android-app/README.md), runtime-manager/Agent/AI configuration contracts.

## Standalone Android APK — TASK-20261207-005

- The signed ARM64 APK starts its own Debian/Node runtime and project in app storage. It can be installed alongside the Termux launcher under a separate application ID.
- An ARM64 Android 15 emulator with no Termux opened the local UI, connected an official Grok account and let Grok add a visible button by editing the phone-local `front/App.tsx`.
- The same on-device gateway survived switching away and putting the emulator screen to sleep for 20 seconds. Reopening the app showed the modified page.
- On the OnePlus, the signed standalone APK opened successfully. Grok was configured and completed a real turn that wrote, read and removed a temporary project file. After uninstalling the old launcher, the standalone app, Grok account and completed session were checked again. Termux and its old project were retained. No main synchronization or release publication.
- Handover: [standalone Android build](kernel/android-app/README.md).

> English translation of committed project records. Historical task statuses below retain their original time and scope. Live development ownership/progress are authoritative in the original project's .worktrees/coordination when present. This candidate does not assert human acceptance or branch synchronization.

## Android reconnect and startup status — TASK-20261207-004

- Codex, 2026-12-07. A slow loopback response was treated like a stopped project. The old launcher could also release a shared Termux wake lock when a launch attempt exited.
- The launcher now separates slower or uncertain responses from confirmed absence, preserves the existing WebView while reconnecting, and keeps Termux's shared wake lock during and after a launcher attempt. User-initiated release is still available from Termux.
- JVM recovery policy cases passed. The Android 14 fixture kept the chat view through 800 ms responses and repeated 2.6 second timeouts, then cleared the reconnection notice without reloading the page.
- Reacquired the existing Termux wake lock on the OnePlus phone, updated the signed application to version code 3, and verified the Grok chat page before and after returning to the app. Extended screen-off recovery remains a device-specific check.

## Android launcher APK — TASK-20261207-003

- Codex, 2026-12-07, local branch `feat/kernel-android-termux` from `80c52b8`.
- Built and locally signed the Saplingagent APK with launchable activity, icon, project identity check, loopback WebView and per-app Termux startup.
- Android 15 OnePlus: installed the APK, loaded the existing frontend in WebView, completed a real Grok turn, switched away and back, then stopped the idle backend and verified cold startup from the APK with prior conversation history retained.
- Ran the foreground/background diagnosis on the phone. Termux startup resumed when brought to the foreground. A Termux-only battery optimization exemption allowed the APK cold startup to finish without opening Termux. Termux maintains its wake lock during the launcher-owned runtime.
- Verified the APK signature, archive alignment and checksum. All 27 launcher/menu tests passed. The build key stays in ignored project-local storage.
- Handover: [Android launcher build and setup](kernel/android-app/README.md). User's full conversation-driven page edit remains a separate manual check.

## Android on-device preview — TASK-20261207-001 and TASK-20261207-002

- 2026-12-07, Codex. Local candidate branch `feat/kernel-android-termux` based on official `v1.0.3` (`ea168af3`).
- Added ARM64 Termux install, start, configure and diagnostics through Debian 12, a source ZIP packager, and English/Simplified Chinese installation instructions.
- Added browser request cancellation compatibility for WebViews that lack `AbortSignal.any`.
- Android 14 ARM64 emulator, Termux 0.118.3, Debian 12 and WebView 113: loopback setup and app opened, local Codex 0.171.0 ran a command to add a button through the mock Responses provider, the same button and session survived full restart, and the WebView sent a follow-up after switching apps.
- Host checks: 105 frontend tests and frontend build passed. Launcher/menu/package checks passed, with the two Linux-only bootstrap cases skipped on macOS.
- Physical Android device testing and real Codex device-code login/inference remain pending. The local candidate stays on its feature branch.
- Handover: [Android installation guide](docs/android-install.html), [kernel launcher](kernel/scripts/README.md), and [frontend contract](front/CONTRACT.md).

## RUN-19e0a395 bottom version and refresh reminder

2026-10-10 / Codex / Local main. The current `branch · version number` display has been added at the bottom of the page; the `version`/`fingerprint` field has been added to the Agent Git status, and the page is checked every 5 seconds and when it is restored to visibility. When there is a new submission or file modification after the page is loaded, "Discover new version, refresh update" is displayed at the bottom, and the user clicks and reloads; do not automatically refresh, do not create branches, do not operate release/testcode or remote. Agent 41 and front-end 20 tests passed, TypeScript/Vite construction passed; keep the existing build prompts greater than 500kB. After the local service is restarted, the 5173 and Git interface will be checked, and the final visual and button interaction will be manually experienced by the user.

## RUN-89cd5a9e Git panel save and submit

2026-10-10 / Codex / Local main. "Save Submission" is added to the Git version panel in the upper right corner: when there is a change in the workspace, save all the current branch without ignoring the changes as a local Git submission, and display the new short SHA; when it is clean, the button is disabled. Do not push, do not create/delete/switch branches, and the back-end refuses to write when the Agent dialogue is running or detached HEAD. Agent 42, front-end 20 and TypeScript/Vite construction have been passed; after restarting, check the real HTTP route and page display, and the final interaction of the button is manually experienced by the user.

## TASK018 Current three branches

The user has completed the delivery of 64366886 test and authorized collection and cleaning. Main maintains pure AI chat, including tested Mac installer, Codex App Server/MCP/Skills and access to README; testcode retains 80cb9eb user test page; release client version is currently the same as main. The running root directory is still in testcode, and the business source code/real data is not changed. Main has been collected and tested and submitted (merge c626fb64febcf53596218372d9fe0fe92cab8945); this time, README clone and three-branch instructions are synchronized separately, GitHub defaults main, and temporary branches are cleaned up according to user requirements.

|Branch|Role|Current verification/source|
| --- | --- | --- |
| main |Pure AI chat starting point, Mac installation and Codex access|The tested source is 64366886; the single chat source code is consistent with the original baseline, and the current branch sorting only changes the description.|
| testcode |Evolution page of user self-test|Keep 80cb9eb5457be76036dc92798d99903103c8fd9d, not suitable for business components|
| release |The version used by the customer|It points to the same submission as main, and all files are the same.|

The authoritative coordination record continues to be saved in the original main project .worktrees/coordination with detached HEAD; the old branch/task history is not regarded as the current active branch. The release confirmed by subsequent users is synchronized according to main→release, and the specific results can be found in the actual Git refs and the local authoritative record.

## History TASK017 GitHub Code and README Delivery

The user authorizes to upload all the source code to https://github.com/extendmachine/Saplingagent.git. This branch chore/project/github-delivery is based on TASK015 to freeze the installation candidate f1c690d8, and the new product README: GitHub acquisition/ZIP installation, personal login, in-project Codex AppServer stdio protocol, automatic MCP/Skills, model configuration, diagnosis/device code/logout, permission and authentication boundary. The original complete specification distribution instructions are folded and retained at the end of README, and the 19 rules are as they are; docs/index synchronous navigation, and the business source code has not changed.

At present, the candidate snapshot is delivered for the source code; the specific submission, push and GitHub default branch results are summarized by the authoritative records of the coordinated branch, and the candidates are frozen without filling back. The remote private empty repository has been verified, and the main/testcode/Mac candidate and repair branches have been retained, and the main has not been merged. The previous installation candidate 42 test/construction/real model verification is still seen below. At present, only document modification adopts link, command and source code consistency check, and does not pretend to be the user's own login and Intel real machine has been accepted.

## Historical TASK015 macOS Delivery Candidate

This work tree is chore/project/macos-delivery, created from main9271c18; authoritative coordination is recorded in the original main project.worktrees/coordination. Four .command, Node24.21/Codex0.146.1 installation in macOS13.5+ projects, user self-login, automatic MCP/Skills ready start-up, diagnosis and clean source code packaging have been realized. TASK016 exit cleanup repair has been integrated (source submission 29f84a93d6a4). Real Apple Silicon installation, duplicate installation, no global auth import, 42 isolation/protocol tests and TypeScript/Vite build passed. The decompression of the delivery package and the return of the real model will be checked after freezing the candidates. The final result can be found in the authoritative coordination record and delivery receipt. main/testcode remains unchanged; not released remotely; the user's manual Finder/Intel process is to be verified, and the main needs to be specified to submit the test confirmation.


## Historical Git Branch Management (TASK014)

The user authorizes to save the main single chat baseline before the current testcode and AI add functions on the web page by itself; this file is saved with the corresponding branch. The exact SHA is checked by git log -1 <branch>, and does not require its own SHA to be included in the submission. At present, only root is written, and the main working directory keeps the testcode and does not push the remote.

|Branch|Version|Verification|Main merger|Location/Execution AI|
| --- | --- | --- | --- | --- |
| testcode |The current code, including clock, project file bar, screenshot and the latest back-end interface|Save as is, credentials/temporary storage/catalog review|None (save the current version independently)|Root Directory / Codex TASK014|
| main |The starting point of the single chat restored after verification, retaining the Full Access core|Precise recovery of 15 front-end items + 9 back-end contracts; 32 inspections and construction passed|Not applicable (baseline initial saving)|Git branch object; temporary recovery copy in .cache / Codex TASK014|

The front-end 15 items come from the baseline of 5d8cf4fc-b63a-47e7-a700-a464099478ea, and SHA256 is consistent one by one; 9 back-end and shared contracts are reversed according to the successful native patch 493→433→426→414, and 22 hunk uniquely match and consistent with the independent verification hash; 4 service/interface instructions are restored according to 623→583→493. The back-end retains the user's authorized Full Access kernel, removes the file bar API and checked-write; does not rebuild the earlier protected kernel.

This time, the current running application source code or the user's session/real credentials have not been changed; data, logs, snapshots, environments, dependencies and construction products remain ignored. The current file corresponds to the main version. For details of the source and recovery boundaries, please refer to docs/git-versions.html.

## Current Task: Full Access (TASK010 to 013)

Users have clearly canceled MCP compulsory protection, and have realized danger-full-access/never, general file and shell tools, canceled directory whitelisting, forced compilation/hash threshold, one-by-one confirmation and automatic return. Root coordination TASK010, MCP011, builder012, front-end copywriting 013; retain existing user pages, sessions and local authentication, and the source code and commands are executed with the current OS user rights. The following TASK005 to 009 retains the history, and the old controlled restrictions have been replaced.

### Current baseline page

There is only one basic dialog box; there is no clock, file bar, screenshot and other post-adding components. The original front-end file is accurately restored by historical snapshots.

### This verification

- True Codex startup response: sandbox dangerFullAccess, approvePolicy never; actual gpt-5.6-sol/medium; 15 MCP, 3 Skills ready.
- The real model directly writes backend/agent-runtime/.full-access-check.txt through workspace_write_file; MCP cat and native Node command exit code 0; active page_rollback is rolledBack, the temporary file does not exist, and the approval event is 0. changeId 3c94e2ad-839a-4fc0-bef5-e6a45f639661.
- This branch restores a single chat page; testcode retains the components currently generated by the user.
- 32 isolation/protocol checks passed: agent10, workspace4, builder13, MCP1 (covering 15 tools), front4; front-end TypeScript/Vite production construction passed, and three Skills formats and independent behavior assessment passed.
- Builder overwrites any path/symbolic link/binary, old snapshot compatibility, no forced compilation or hash blocking, no start-up automatic rollback; snapshot/log failure does not prevent direct operation; timeout and stop only terminate its own command, and the real state is not confused.
- MCP official SDK verification registration failed to continue to be executed with warning, no forged taskId, HTTP canceled transmission to builder. Agent registration failure only warns, and does not misreport the completed action failure.
- 19 public rules are consistent with the source by byte; 652 public text checks do not find the real credentials of the project, and 44 HTML local links are valid.
- The browser tool refuses to access the localhost page. This time, the automatic visual retest or real screen authorization click has not been completed; the service, project file API, build and protocol test have been verified. The screenshot selector requires the user to manually authorize in the browser, and the actual experience of the new version of the user is waiting for feedback.

### The next step

This implementation and self-test is completed; users can directly request to modify the back-end, MCP, Skills or components on the existing web page, and actively restore the record as needed. There is no new permission to confirm the steps. The current service has been restarted and kept running, and the actual API is ready=true. Cloud, customer distribution and long-term layout effects have not yet been implemented.

## Historical realization (TASK005 to 009)

- TASK001/002: Specification introduction, eight concepts and architecture; TASK003 multi-panel has been replaced by 004 single page.
- TASK005: Codex App Server Real Agent, Model Selection, SSE, Continuous Thread, Request De-weighting, Cancellation, Error Recovery, Running Period Authoritative Task Registration.
- TASK006: Official stdio MCP 12 tool; three project Skills, which can be expanded through the controlled Markdown process.
- TASK007: Session/Preference Atomic JSON Persistence, Evidence, Request Ledger and Version Conflict.
- TASK008: Real candidate TypeScript/Vite construction, AST path check, complete YAML, application/hash conflict protection, snapshot/recovery.
- TASK009: assistant-ui single-page real stream/Markdown, stop/retry/new dialogue, snapshot refresh and restore, tool Chinese status and MCP confirmation; fixed chat base.

## Current delivery

Local http://127.0.0.1:5173/; unified start node scripts/dev.mjs; rely on node scripts/install.mjs for the first time; project login node scripts/login.mjs. Public configuration config/runtime.json, explain docs/runtime.html. Node≥24.11, this machine 26.4.0/Codex0.146.1, the actual model gpt-5.6-sol/medium. The global Codex configuration is not covered.

## Historical verification (TASK005 to 009)

- Real model streaming reply, MCP skills_list actual call, seed-research actual networking and official link, cross-service restart continuation memory success.
- The real reply of the browser, the refresh message retention, the refresh/events recovery during operation, and the stop button is interrupted successfully.
- The model real page_propose verification and page_apply application is successful, and the browser sees temporary components; from the chat to approve the MCP form and the real page_rollback is successful, the original App hash is restored, and the browser returns to the single chat.
- Official SDK → Real workspace/builder: Skill candidate/application/discovery/rollback, synthetic preference save and delete, secret read rejection success; test data has been withdrawn.
- 29 quarantine/protocol checks passed (agent8, workspace4, builder12, MCP1, front-end 4), TypeScript/Vite construction passed; the final test summary was handed over in TASK005; repeated no sessionId request and replayed session, conflict 409, cross-site 403. Previously, the agreement gap that MCP confirmed and rejected has been fixed to a formal form confirmation, and an authorized temporary test has actually been approved.

- Finally, after managed repair, real registration again → candidate validated → applied → cancel rolledBack, changeId 44d3225b-8c72-48e0-94d8-829befb176e4, App original hash is the same. Earlier, the model waited for the active stop and the follow-up was successful, and did not claim that the first response delay was constant.
- The AI_TASKS hash is consistent before and after the ordinary chat read-only request; modify the internal registration of the tool to binds the real MCP parameter fingerprint, and does not execute the downstream when rejecting. 19 rules are consistent with the source. The actual credentials of the public document are matched and scanned without leakage. The HTML link and the front-end life cycle log have actually been checked.

## Current boundary and follow-up

- The single-page entrance and business content are determined by the dialogue, and the existing user page is maintained. All front-end and back-end, MCP, Skills, dependencies and rules can be modified, and there is no MCP directory whitelist.
- Native and MCP files/shell are Full Access, which can modify the back-end and executable MCP; the loading changes after the process is restarted. Record the real execution results, and the user will actively return on demand. Any side effect of the command is not guaranteed to be restored.
- There is evidence that the preference has been implemented; long-term active layout improvement and effect indicators still need real use feedback.
- Customer packaging, single file self-unpacking seeds, cross-platform delivery, cloud and public release follow-up implementation.
- JS is about 706kB (gzip215kB) and there is a volume prompt. All Codex functions or long-term performance have not been verified; authentication, network and quota errors are clearly feedback.
- When the storage cannot be written, the snapshot is not saved in the process and reports failure; the process exit cannot guarantee that the last segment has not been dropped. The suspension of the initiated atomic change may be completed, subject to the change record.

## Coordination and human acceptance

Standard 2026-09-29.1. Root AI_TASKS/TODO is an authoritative record of non-Git projects; during the running period, agent-runtime tries to record the root AI_TASKS block (non-blocking), and the details are in its ai-tasks/runtime. TASK010 to 013 implementation and self-inspection have been completed, waiting for the new version of the user experience, which does not represent manual business acceptance. No Git, branch, commit, Worktree, main merge or external deployment.

The running MCP calls Agent's internal POST /internal/register-task before the actual change, and Bearer authenticates and binds the current App Server MCP item fingerprint. Before modification, project_context({modification:true}) returns taskId; read-only without registration; continue operation after the callback failure warning.

Latest modification: 2026-10-09; Codex/root TASK014 restores the main single chat baseline from the real original/patch and saves two Git versions. 32 recovery version isolation/protocol inspection and construction passed; the root working directory maintains the testcode, and the user's current page and data have not been returned. There is no remote push.

## English release preparation — TASK-20261010-013 to 018

2026-10-10 / Codex/root. English source/UI/docs/rules/Skills/installers are prepared sequentially from main 78ac3a7. 86 existing isolated checks, frontend build and synthetic browser checks pass. Project-owned source uses PolyForm Noncommercial; commercial permission and OpenAI commercial authentication are separate. Syntax/metadata, local links and source-package exclusions are checked; final package/frozen SHA and recipient-install evidence are recorded in the authoritative coordination index after creation. No main/testcode/release synchronization or external publication is claimed. Existing credentials/conversations and previous task records remain intact.

## TASK-20261011-009 through 014 — Version-compatible restart candidate

2026-10-11, Codex/root, detached .worktrees/branch-restart based on user-saved main07928eb. Runtime manager/gateway, Agent drain, frontend restart/draft/reconnect, workspace/builder drain, launcher/config/human docs implemented and self-checked with isolated tests and browser fixtures. No real inference/data/auth migration. Pending exact-version human test, main synchronization/push and first-adoption local launcher restart. Final test count and frozen SHA are recorded after freeze in .worktrees/coordination/{TODO,AI_TASKS}.md; main merge none. Other branch tips and independent canvas work preserved.
