# iOS edition sources

Checked 2026-12-24, TASK-20261224-001. No sign-in is needed to read these pages.

| Source | Used for |
| --- | --- |
| https://developer.apple.com/support/compare-memberships/ | Free Apple account limits: 7-day provisioning, 3 devices, 3 apps per device |
| https://developer.apple.com/app-store/review/guidelines/ | Why this edition is distributed as source (2.5.2, 4.7) |
| https://github.com/appium/appium-xcuitest-driver/blob/master/docs/guides/run-preinstalled-wda.md | How XCUITest runners start on real devices, and why iOS 27 needs `xcodebuild` |
| https://developer.apple.com/documentation/AVKit/adopting-picture-in-picture-for-video-calls | Floating window: supported devices and no touch input (address and summary checked through search; details from the AVKit headers in Xcode 27.3) |
| https://developer.apple.com/help/app-store-connect/test-a-beta-version/testflight-overview/ | TestFlight tester limits, beta review and 90-day expiry (checked through search, 2026-12-24) |
| https://developer.apple.com/news/?id=ey6d8onl | Permission before sharing data with third-party AI (checked through search, 2026-12-24) |
| https://appium.github.io/appium-xcuitest-driver/6.2/guides/troubleshooting | The automation banner on iOS 15 and later and stopping with both volume buttons (checked through search, 2026-12-24) |
| https://github.com/DIYgod/pinky (commit `31357d6`, Apache-2.0) | `PhoneCore/` builds on its iOS driver and pairing code; the port search follows its `PairingPort.swift` (2026-12-24, TASK-20261224-007) |
| https://github.com/StikDebug/StikDebug | The loopback setting for Clash Mi, from `loopback.yaml` (2026-12-24) |
| https://developer.apple.com/documentation/networkextension/nepackettunnelprovider | The built-in loopback VPN. Address not opened; the API was checked against Xcode 27.3's headers, and that free teams lack the capability by Xcode's own error (2026-12-24, TASK-20261224-011) |
| https://github.com/MetaCubeX/mihomo (v1.19.36, GPL-3.0) | `ClashCore/`: the proxy core of the built-in VPN, unchanged, fetched at build time (2026-12-25, TASK-20261225-001) |
| https://github.com/MetaCubeX/meta-rules-dat (commit `0e965f0`, GPL-3.0) | Address and site lists for GEOIP and GEOSITE rules (2026-12-25, TASK-20261225-001) |
| https://developer.apple.com/forums/thread/73148 | The memory limit of VPN extensions, through search; the owner's iPhone reported 50 MB (2026-12-25) |
| https://github.com/KaringX/clashmi | How Clash Mi imports and merges overrides (source read, no code used, 2026-12-24) |
| https://go.dev/dl/ | Go 1.27.3, downloaded with its checksum when the Mac has no Go |
| https://github.com/appium/WebDriverAgent | Reference for running a server inside a UI test. No code was copied |

XCUITest, WebKit and Keychain behaviour was checked against the headers in Xcode 27.3
and in the iOS 27.0 Simulator.
