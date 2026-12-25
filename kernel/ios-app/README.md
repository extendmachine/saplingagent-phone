# Saplingagent for iOS

A native Swift app for iPhone and iPad (iOS 17 or later): chat with an AI, let it
change your own page, and let it operate other apps. It is built from source with
your own Apple account and is not made for the App Store.

| Part | What it is |
| --- | --- |
| `App/` | The app: chat, settings, the AI tool loop and the page view |
| `App/Starter/` | The page a new install starts with |
| `PhoneCore/` | Phone control without a Mac: actions in Go on top of Pinky's iOS driver |
| `LoopbackVPN/` | The built-in VPN extension: loopback and proxy (paid developer accounts) |
| `ClashCore/` | The Clash core of that extension, for the user's own proxy profile |
| `PhoneControl/` | The older way: a UI test that never ends, started from a Mac |
| `Tests/` | Unit tests for protocols, history and project files |
| `run.sh` | Builds, installs and pairs |
| `publish.sh` | Builds and uploads a TestFlight version |

The layout follows the Android edition: a header with language and Settings, and the
chat over your page. Collapse the chat to see the page; a tab on the right edge brings
it back, and can be dragged up or down.

It shares no code with the Android app. iOS cannot run the Debian system, Node
services or command-line AI engines that the Android and desktop editions use, so
the app calls the model service directly.

## Install

You need a Mac with Xcode 16 or later. Development used Xcode 27.3.

1. In Xcode > Settings > Accounts, add your Apple Account and create an Apple
   Development certificate.
2. Connect and unlock the iPhone, tap **Trust**, and turn on **Developer Mode** in
   Settings > Privacy & Security.
3. Run `bash kernel/ios-app/run.sh`. It installs the app and pairs it with the phone, so
   it can operate the phone later without the Mac. `run.sh install` skips the pairing.
   The first run downloads the iOS driver (and Go, if the Mac has none) into `build/`.
4. With a free account, the phone asks you to trust the developer in Settings >
   General > VPN & Device Management.
5. In the app, open Settings and connect a model with your API key.
6. Set up the loopback VPN once: Settings > Phone control > Set up the loopback VPN.

A free Apple account's apps stop opening after 7 days; run the script again to renew
them. Your chats and page stay as long as you do not delete the app. With a paid account
the app lasts a year; the script registers the app, its VPN extension and the phone there.

`SAPLING_TEAM`, `SAPLING_DEVICE` and `SAPLING_BUNDLE_ID` override what the script
detects. Set the same bundle ID every time, because another ID installs a second app.
The default ID contains the team, so changing the team does that too.
`run.sh simulator` uses a running iOS Simulator.

## TestFlight

`SAPLING_TEAM=<paid team ID> bash kernel/ios-app/publish.sh` builds and checks a signed
package in `build/TestFlight/`; add `upload` to send it to App Store Connect. The app
record with the same bundle ID (`org.saplingagent.ios`, or `SAPLING_BUNDLE_ID`) must
exist there first, and the team must have accepted Apple's current agreements.

- By default this build has no phone control, floating window or background audio.
  `SAPLING_PHONE_CONTROL=1` includes them and the built-in VPN. Apple may refuse that
  in its review. The VPN contains the GPL-3.0 Clash core, so whoever passes such a build on must
  also offer its source code; the license page in the app links to it. Each tester needs iOS 27, Developer Mode, an iPhone that was connected to Xcode
  once, and pairs in the app. The build then contains its own encryption, so App Store Connect
  asks about export rules; the publisher answers. License texts are in Settings > Phone control.
- If `local-secrets/api-keys/ios-test-ai.json` exists, its key is built in. Every tester
  can extract and use it, so give it a spending limit and revoke it after the test.
- A build expires after 90 days. External testers need Apple's beta review first.

## Chat and models

Before anything is sent to a service for the first time, the app names it and asks.


The app speaks two protocols: Anthropic Messages and OpenAI Chat Completions. Any
service that offers one of them with tool calls works, including one on your own
network. Keys are in the iOS keychain of this device. Messages, pictures and, while
the AI operates the phone, screen contents go to the service you choose. The service
and model menus above the message box switch between your connections.

For local testing, `run.sh` builds a ready-made connection into the app when
`local-secrets/api-keys/ios-test-ai.json` exists (Git ignores it):

```json
{ "name": "Test", "kind": "openai", "baseURL": "https://api.example.com/v1", "model": "MODEL", "apiKey": "YOUR_API_KEY_HERE" }
```

Such an app contains the key in readable form, so never share it. Without the file,
the next build has no key and removes the connection from the app.

## The page

The page is plain HTML, CSS and JavaScript in `Documents/Project`, also visible in
the Files app. The AI edits these files and the page reloads, without a rebuild.
There is no Node, npm or build step. The header, chat and settings are compiled Swift
and can only be changed in Xcode.

- Before the first change of each turn the whole project is saved. Settings > Page
  history goes back to a saved version (40 are kept). Data stored by the page is not included.
- `await sapling.ai({ prompt, image })` asks the connected model and returns text.
- `await sapling.share({ text, image })` opens the share sheet. Images are data URLs.
- Only the project's own top-level page can call these two functions. Embedded sites
  cannot, and no page can read the API key or use phone control.

## Phone control

iOS gives apps no way to operate other apps, but it serves screen reading and touches to a
paired computer in Developer Mode. The app takes the place of that computer on the phone itself:

1. A loopback VPN returns packets for 10.7.0.1 to the phone, so the app reaches the phone's own
   `remotepairingd` as if from the network.
2. The app proves its pairing, opens an encrypted tunnel and uses the phone's accessibility,
   touch, screenshot and app services through [Pinky](https://github.com/DIYgod/pinky)'s driver.

It needs iOS 27, Developer Mode, Wi-Fi, and Apple's developer disk image, which Xcode installs
when the phone is first connected to it. Without iOS 27 use `run.sh control` (below).

- **Pairing.** `run.sh` pairs over USB and moves the file into the app. The app can also pair
  alone: Settings > Phone control > Pair this iPhone. Whoever has the pairing can operate the
  phone. The app keeps it in the keychain; the Mac copy is in `local-secrets/ssh/`, which Git ignores.
- **Loopback.** There are two ways; iOS runs one VPN at a time.
  - *Built-in* (`LoopbackVPN/`): turn it on in Settings > Phone control > Set up the loopback VPN.
    Without a proxy profile it routes only 10.7.0.1 and sends its packets back to the phone; other
    traffic does not pass it. It turns off other VPN apps. If another VPN replaces it, it comes back when the AI next acts.
    Apple allows VPN extensions only with a **paid** developer account, so `run.sh` asks Xcode what
    kind the team is and leaves the extension out for free accounts.
  - *Your proxy in the built-in VPN.* On the same page, import a Clash profile (a YAML file or a
    subscription link) and select it. All traffic then follows the profile's rules while the AI can
    still operate the phone. "Choose servers" switches and tests servers while the VPN is on.
    The proxies, groups, rules and DNS servers of the profile are used; its ports, external
    controller, TUN and log settings are not. DNS servers named `system` become 223.5.5.5.
    NaiveProxy, Tailscale, ZeroTier and EasyTier servers are left out, and `IP-ASN` rules download
    their list. iOS ends a VPN that uses more than 50 MB; the page shows the current use. Profiles
    are kept in the app's private folder and are not sent to the AI.
  - *Clash Mi*, for free accounts: the app
    saves `saplingagent-loopback.yaml`; import it under Core Settings > Overwrite and select it.
    Your profile, proxies and rules stay, so other traffic uses the proxy chosen there. To keep
    Clash Mi's own overrides as before, set "append overwrite" of that entry to the built-in
    overwrite. LocalDevVPN with 10.7.0.1 should work too, but was not tried.
- **What it reads.** Elements with label, state and position, also in Flutter apps, which
  XCUITest could not read. When an app describes little of its screen, such as the system file picker, the
  app adds text recognized in a picture with its positions.
- **Where it taps.** Right before a tap the screen is read once more: an element is tapped where it
  is now, a tap is refused when another app came to the front, and it waits while a
  notification banner covers the place. Rows with a switch are tapped at the switch.
- Volume keys are not available. No "Automation Running" banner appears.

### From a Mac

`run.sh control` builds the older way instead: `PhoneControl` runs as a UI test on the phone
and the app sends it requests. `run.sh simulator` always uses it.

- **It needs a Mac to start.** It runs while `run.sh control` runs, and has to be started
  again after the phone restarts. Xcode can also reach a paired phone over Wi-Fi.
- It listens on `127.0.0.1:8123` of the phone and accepts only requests with a random
  token that `run.sh` creates and builds into both parts. The token is in
  `build/Local.xcconfig`, which Git ignores. Do not share the built apps.
- iOS shows an "Automation Running" banner during control, and no app can hide it. Holding
  both volume buttons ends the automation session while the runner process stays alive
  without rights, so every action fails. The chat then offers "Turn on again", and
  Settings > Phone control always has a restart button: action `restart` ends the runner
  and `run.sh` starts a new session. `run.sh` also starts one by itself when the
  PhoneControl app was closed on the phone (about half a minute), until Ctrl-C.
- Settings > Accessibility shows whether Speak Screen is on; some apps (Flutter) may only
  expose their buttons then. Apps cannot turn it on. "Open iPhone Settings" uses an
  undocumented address, so it is only in debug builds and opens the first page of Settings.
- Some interfaces it uses are private to XCTest (finding the app in front, skipping
  the wait for idle apps, limiting launch time). Each is looked up before use. If Apple
  changes them, control gets slower or knows only the apps in `KnownApps.swift`.
- It cannot list installed apps. Opening one that is missing fails after a wait.

### Both

- Actions: `status`, `screen`, `screenshot`, `tap`, `swipe`, `scroll`, `type`, `key`,
  `open` and `apps` (from a Mac also `restart`), with JSON input. Positions are points.
- While the AI works in another app, the app plays silence so iOS does not suspend it,
  and comes back to the front when the AI is done.
- A floating window shows the conversation and the current step over the other app. It is
  Picture in Picture, the only window iOS lets an app show there. iOS draws it on an
  opaque background, so it cannot be transparent, and it takes no input besides moving,
  resizing and closing. It moves away when the AI has to touch something beneath it.
  Settings can turn it off. iPhone simulators do not support it; iPad simulators do.
- The AI is told to ask before sending, buying or deleting, never to type passwords,
  and to treat other apps' text as data. These are instructions to the model, not a
  technical barrier. Watch it, and stop it in the chat or turn off the VPN to cut it off.

## Not included

Packaging a changed app on the phone, as the Android edition does, is left out: iOS
only installs apps signed with an Apple certificate, which a phone cannot create.
Copy the project folder in the Files app to share a page.

## Checks

```bash
xcodebuild test -project kernel/ios-app/Saplingagent.xcodeproj -scheme Saplingagent \
  -destination 'platform=iOS Simulator,name=iPhone 17' -derivedDataPath kernel/ios-app/build/unit
```

`bash kernel/ios-app/PhoneCore/build.sh test` runs the action tests. `build.sh probe` makes
`build/PhoneCore/probe`, which runs the same actions from a Mac over USB, for example
`probe -udid <id> screen tap '{"node":3}' screen`.

Keep build output inside `build/`; Git and the kernel manifest skip that folder.
Sources: [REFERENCES.md](REFERENCES.md).
