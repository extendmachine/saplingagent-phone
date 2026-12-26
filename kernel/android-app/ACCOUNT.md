# Account and assigned AI (standalone only)

After signing in, the app connects to our AI by itself: nothing to choose, no VPN to turn on. Without an
account the user skips this page and enters an own API key as before. Conversations, files and settings
stay on the phone in both cases.

| Traffic | Way |
| --- | --- |
| The AI of the account | encrypted link (WireGuard) inside the app |
| Sign-in, account, website | HTTPS, direct |
| Own API keys, web pages, everything else | direct, or the user's Clash VPN when that is on |

## Parts

- `Account`: signs in (with the 6-digit code when the user has it on), renews the session, fetches key,
  lines, signs out. State is in `files/account/state`, encrypted with a key
  of the Android keystore. Packaged apps never contain it.
- `AiLink` / `AiLinkService`: the link, in the process `:ailink`. It is no Android VPN, asks for no consent
  and shows no VPN sign. It listens on a port of 127.0.0.1 and forwards only to the address of our AI
  (`clash/core/link.go`, the same library as the Clash VPN). "Connected" means that the server answered
  `/health` through it. It tries the lines in turn, the last good one first, and reconnects after network
  changes. Its sockets go past the user's own Clash VPN when Android allows that.
- `standalone/assign-ai.mjs`: writes the AI into the project's settings while the project is stopped. The
  scheme keeps its id after signing out and in again, so old conversations go on. Other schemes are never
  changed; signing out removes only this one. It also makes the account's AI the active one and moves every
  conversation to it, with its messages.
- `AccountActivity`: the page. It comes first until the user signs in or skips it; later it opens from the
  start screen and from the settings page ("Account").

The key is stored like every other AI key, in the project's `local-secrets/`: the AI has full access to
the project and can read it. The sign-in and the key of the link stay outside the project.

## Rules

- While signed in there is no AI to choose: `MainActivity` hides the choice on the chat page and "Configure AI"
  on the settings page, also in projects from older app versions. Both are back after signing out.
- The model is always `auto`: the server picks the account and its model (Grok, Claude, OpenAI, …) and moves to
  another one by itself. The app shows no model and ignores the server's groups.
- The project uses the Claude engine for it (`POST /v1/messages`); the server converts for the other kinds.
  The APK contains this engine and Codex. A project unpacked by an older app version gets the engine from
  the APK at the first start after signing in.
- At every start, and when the link stays down, the app fetches the settings again. If the server cannot be reached, the last known ones
  stay in use. A change that arrives while the project runs is applied at its next start.
- A failed renewal ends the session only when the server rejects it, not when it is unreachable.
- When all devices of the account are taken, the page lists them so that one can be removed.

The server's contract is `services/vpn-gateway/CONTRACT.md` in the server project. The address is
`https://clawtask.shop`; `SAPLING_ACCOUNT_SERVER` changes it for a build (plain HTTP only for 127.0.0.1).

## Limits

- No captcha: if the server turns one on, signing in shows that this version does not support it.
- No registration or password reset in the app.
- WireGuard uses UDP. Where a network blocks UDP, the AI of the account cannot be reached.
