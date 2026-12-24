<h1 align="center">Saplingagent Phone</h1>

<p align="center">
  <img src="assets/brand/saplingagent-growth-logo.png" alt="Saplingagent — a technology sapling growing into a tree" width="280">
</p>

<h3 align="center">Your AI workspace, running entirely on your Android phone.</h3>

<p align="center">
  Chat with AI, build and change your own app, and let the Agent operate other apps on the phone.<br>
  The project, its code and your conversations stay on the device.
</p>

<p align="center">
  <strong>English</strong> · <a href="README.zh-CN.md">简体中文</a>
</p>

<p align="center">
  <a href="https://github.com/extendmachine/saplingagent-phone/releases/latest"><strong>Download the APK</strong></a> &nbsp;·&nbsp;
  <a href="https://clawtask.xin/"><strong>Seed Store</strong></a> &nbsp;·&nbsp;
  <a href="#install">Install</a> &nbsp;·&nbsp;
  <a href="docs/android-install.html">Android guide</a> &nbsp;·&nbsp;
  <a href="kernel/android-app/README.md">Build from source</a>
</p>

<p align="center"><sub>Kernel 1.0.4 · ARM64 Android 8.0+ · MIT open source · Commercial use permitted</sub></p>

## What it is

Saplingagent Phone is the Android edition of [Saplingagent](https://github.com/extendmachine/Saplingagent). One app, **Saplingagent (Local)**, carries a small Debian system, Node.js and the complete Saplingagent project. When you open it, the web interface, the backend services and the AI Agent all run on the phone itself; no computer or server is needed.

- **Chat and build.** Start with one chat page. Ask the AI to change the interface, add features or write code; the project lives in the app's private storage on your phone.
- **Phone control (optional).** After you turn on the accessibility service, the Agent can read the screen, tap, type, scroll, press keys and open apps or links. For example, it can open Chrome, search for something and summarise the results.
- **Works offline until you need AI.** Dependencies and the Grok Build CLI come pre-installed in the APK, so a fresh install starts without downloading them. Model calls need internet access.
- **Private by default.** Only the app's own page can reach the project's local services; other apps on the phone are refused. The APK carries no account or history.

## Seed Store

Find ready-made apps and ideas built with Saplingagent in the **[Seed Store (种子商店)](https://clawtask.xin/)**: good apps you can develop yourself.

<a id="install"></a>

## Install

**Requirements:** an ARM64 Android phone with Android 8.0 or later and about 1.5 GB of free storage. The APK is about 430 MB.

1. Download `Saplingagent-Android-Standalone-<version>-<commit>.apk` from the [latest release](https://github.com/extendmachine/saplingagent-phone/releases/latest). Each file has a `.sha256` checksum.
2. Open the APK on the phone. The app is signed locally, so Android asks you to confirm installing from this source ("Install anyway" / "继续安装").
3. Open **Saplingagent (Local)**. The first launch unpacks the system and the project; keep the screen on until the chat page appears.
4. When asked, allow the app to **run in the background** (battery optimization exemption). Some phones (for example ColorOS) also have their own "allow background activity" switch in the app's settings.
5. Open **Settings → Configure AI** and connect an account. Grok Build is tested on the phone: sign in, or import its account file. Finish AI setup to return to the chat.
6. Optional: turn on **"Saplingagent phone control"** in Android Settings → Accessibility to let the Agent operate other apps.

Install a newer APK over the old one to update it; your project and conversations stay. Uninstalling the app deletes its storage, including the project.

## Using phone control safely

Phone control gives the Agent the same reach as your finger on the screen. Turn it on only when you need it, and watch what it does.

- Text from web pages and other apps reaches the model. A page can contain instructions meant to mislead it; do not leave the Agent unattended on payment, messaging or account screens.
- Android shows its own prompts (opening another app, permissions). Answer them yourself.
- The bridge between the project and the accessibility service listens only on the phone's loopback address and accepts only this app's secret.

## Keep it running

The app runs the project in an Android foreground service. While an AI task runs, it keeps the phone awake and shows a keep-screen-on reminder. Vendor battery managers can still stop background apps; if replies stop after the screen locks, check the background-running settings from step 4.

## Other ways to run it

- **Termux:** run the same project inside an existing Termux setup with `Saplingagent-Android-<version>-<commit>.zip` from the release. See the [Android guide](docs/android-install.html).
- **Desktop:** each release also includes the macOS, GNU/Linux and Windows source packages. Desktop installation and use are documented in [Saplingagent](https://github.com/extendmachine/Saplingagent) and in [docs](docs/index.html).

## Build the APK yourself

Build a locally signed APK from a committed revision with Docker (ARM64 Linux runner), `bsdtar`, Node, JDK 17+, Android SDK 35 and Build-Tools 36.0.0:

```bash
bash kernel/android-app/build-standalone.sh HEAD
adb install -r dist/Saplingagent-Android-Standalone.apk
```

The build prepares all dependencies at the app's in-phone path, so the result starts offline. Updating an installed app requires the same signing key. Details: [Android app build and setup](kernel/android-app/README.md).

## Project layout

| Path | Contents |
| --- | --- |
| `front/` | The chat page and the app you grow from it |
| `backend/` | Agent runtime, workspace, app builder and MCP tools (including the `phone_*` tools) |
| `kernel/` | Installation, restart, AI configuration and engines; `kernel/android-app/` is the Android app, `kernel/ios-app/` the native [iOS edition](kernel/ios-app/README.md) (built from source with Xcode) |
| `docs/` | Human-readable guides |

Every release ships the four source packages (macOS, GNU/Linux, Windows, Android Termux) and the standalone APK, each with a SHA-256 file, built from the release commit. See [CHANGELOG](CHANGELOG.md) and [release rules](contracts/release.md).

<a id="license"></a>

## License

Saplingagent is open source under the [MIT License](LICENSE). Commercial use is allowed: you may use, modify, redistribute and sell it without separate permission or royalties. When you redistribute copies or substantial portions, keep the copyright and permission notice in [LICENSE](LICENSE), including the upstream repository URL **https://github.com/extendmachine/Saplingagent**.

Third-party components, AI accounts and provider services keep their own terms and costs; see [NOTICE](NOTICE) and [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md). The software is provided without warranty as stated in LICENSE.
