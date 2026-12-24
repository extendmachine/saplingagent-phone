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
| https://github.com/appium/WebDriverAgent | Reference for running a server inside a UI test. No code was copied |

XCUITest, WebKit and Keychain behaviour was checked against the headers in Xcode 27.3
and in the iOS 27.0 Simulator.
