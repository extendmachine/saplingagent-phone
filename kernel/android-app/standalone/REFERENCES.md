# Standalone Android runtime sources

Source links and versions checked on 2026-12-07.

- Android requires apps targeting API 29 or higher to use APK-packaged native
  binaries for direct execution. The PRoot host and loader are installed in
  the APK native library directory. [Android execution rules](https://developer.android.com/about/versions/10/behavior-changes-10#execute-permission)
- The Android foreground service manages the owned Linux userland while the
  local project runs. [Android foreground service types](https://developer.android.com/develop/background-work/services/fgs/service-types#special-use)
- ARM64 PRoot 5.1.107.104, talloc 2.5.0 and libandroid-shmem 0.7 come from the
  Termux package repository with SHA-256 pins in `../build-standalone.sh`.
  Packaging removes the original native library search path and binds talloc
  to the APK library name. [PRoot source](https://github.com/termux/proot/tree/v5.1.107.104) · [Termux build recipes](https://github.com/termux/termux-packages/tree/master/packages) · [talloc source](https://talloc.samba.org/) · [libandroid-shmem source](https://github.com/termux/libandroid-shmem)
- Debian 12 and Node 24.21.0 use the pinned ARM64 official Node Docker image.
  Debian distributes curl, Git and CA certificates through its package
  archive. The rootfs includes their package copyright notices.
  [Node image source](https://github.com/nodejs/docker-node) · [Debian packages](https://www.debian.org/distrib/packages)
- Grok Build 1.0.106 is installed on the phone over HTTPS from the provider
  and verified against the pinned SHA-256 in `start.sh`. Its official CLI
  and the user's account remain subject to the provider's terms.
  [Grok Build CLI requirements](https://docs.grok.com/build/overview)
- apksig (Apache-2.0, The Android Open Source Project) signs apps packaged on
  the phone (APK Signature Scheme v2/v3). The classes come from Android SDK
  Build-Tools 36.0.0 `lib/apksigner.jar`. Checked 2026-12-15, TASK-20261215-001.
  [apksig source](https://android.googlesource.com/platform/tools/apksig/) ·
  [LICENSE](https://android.googlesource.com/platform/tools/apksig/+/refs/heads/main/LICENSE)
- mihomo v1.19.36 (GPL-3.0) is the core of the Clash VPN, unchanged, built by
  `../clash/build.sh` with the `cmfa` tag for Android apps without root. Address
  and site lists: meta-rules-dat, commit `0e965f0` (GPL-3.0). Checked in the
  downloaded source 2026-12-25, TASK-20261225-004.
  [mihomo](https://github.com/MetaCubeX/mihomo) ·
  [meta-rules-dat](https://github.com/MetaCubeX/meta-rules-dat)
- Android's VPN API was used from the SDK Platform 35 stubs; the page was not
  opened. [VpnService](https://developer.android.com/reference/android/net/VpnService)
