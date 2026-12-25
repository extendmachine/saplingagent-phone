# Third-party notices

Saplingagent's MIT license applies to project-owned source. It does not replace the copyright or license terms of third-party software, dependencies or bundled tools. Their original notices must be retained when those components are redistributed.

Direct dependency metadata checked from the installed locked packages on 2026-10-10:

| Component | Version | License |
| --- | --- | --- |
| React / React DOM | 19.3.0 | MIT |
| assistant-ui React | 0.15.26 | MIT |
| assistant-ui Markdown | 0.14.20 | MIT |
| remark-gfm | 4.0.1 | MIT |
| lucide-react | 1.54.0 | ISC |
| TypeScript | 7.0.2 | Apache-2.0 |
| Vite | 8.3.4 | MIT |
| MCP TypeScript SDK | 1.32.1 | MIT |
| yaml | 2.9.1 | ISC |
| zod | 4.6.5 | MIT |
| OpenCode SDK / CLI | 1.19.0 | MIT |

This list covers direct packages, not every transitive dependency. Installed packages retain their own LICENSE/NOTICE files. The source ZIP does not embed node_modules or the Node/Codex binaries: the installer retrieves them from their original sources. Redistributing an installed runtime requires retaining the applicable notices of all included components.

Node.js and official Codex CLI retain their upstream licenses. Saplingagent does not claim their trademarks, model services or authentication rights. The bundled rules attachment `rules/clawtask-package-skill-v2.zip` is an imported Clawtask workflow/tool snapshot; its contents and attribution remain separate from the license grant for Saplingagent-authored source. The import does not grant rights to relicense that tool, operate the Clawtask platform or use OpenAI services commercially.

User-generated code and applications are not automatically relicensed by this project notice. Their ownership, external dependencies and distribution terms must be reviewed independently.

- **Claude Agent SDK 0.3.296 and its native platform packages** (`@anthropic-ai/claude-agent-sdk`): Anthropic. SDK use is governed by Anthropic Commercial Terms, with individual dependency licensing as supplied by the packages. This project's MIT license does not replace those terms or grant authentication rights. Official overview/terms entry: https://code.claude.com/docs/en/agent-sdk/overview ; package: https://www.npmjs.com/package/@anthropic-ai/claude-agent-sdk . Native binaries are installed locally by npm and are not bundled into the source ZIP.

- **apksig** (Android SDK Build-Tools 36.0.0): The Android Open Source Project, Apache License 2.0. It is compiled into the Android APKs to sign apps packaged on the phone. Source and license: https://android.googlesource.com/platform/tools/apksig/ (checked 2026-12-15).

- **Pinky** (commit `31357d6`): DIYgod and contributors, Apache License 2.0. `kernel/ios-app/PhoneCore/build.sh` downloads it to build phone control into iOS apps that you install yourself; its source is not in this repository, and TestFlight builds contain it only with `SAPLING_PHONE_CONTROL=1`. Anyone who distributes an app built with it must include its license and those of the Go modules it uses; `publish.sh` puts these texts into the app. Source and license: https://github.com/DIYgod/pinky (checked 2026-12-24).

- **mihomo** (v1.19.36) and **meta-rules-dat** (commit `0e965f0`): MetaCubeX and contributors, GNU General Public License 3.0. `kernel/ios-app/ClashCore/build.sh` downloads them to build the Clash core into the VPN extension of iOS apps signed with a paid account; their source is not in this repository, and TestFlight builds contain them only with `SAPLING_PHONE_CONTROL=1`. This project's own source stays under MIT, but an app built with the core may only be passed on under GPL-3.0 with its source code. The App Store's terms are widely considered incompatible with that license. Source and licenses: https://github.com/MetaCubeX/mihomo and https://github.com/MetaCubeX/meta-rules-dat (checked 2026-12-25).

## Project-local Go toolchain

Customer launcher compilation downloads official Go1.27.2 archives from https://go.dev/dl/ with pinned SHA256 verification. Go uses its BSD-style license; the downloaded distribution includes its LICENSE/PATENTS and remains in the customer's .runtime directory. The source package ships launcher source and checksum metadata, not a Go distribution or customer-generated executable. See kernel/launcher/REFERENCES.md.
