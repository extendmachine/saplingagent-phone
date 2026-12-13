# Saplingagent Lite (simple MiniMax APK)

A small Android chat app (about 25 KB) that talks to MiniMax directly. It has
no Agent, Linux runtime, Termux, MCP or project files: one chat page in a
WebView, with requests made in Java so the page never handles the key.

- Package `org.saplingagent.simple`, name "Saplingagent Lite" / "树苗助手 简版".
  Installs alongside the standalone and Termux apps.
- Endpoint `https://api.minimaxi.com/v1/chat/completions` (OpenAI-compatible,
  streaming), model `MiniMax-M3`. Both verified with a live call on
  2026-12-12; the international host `api.minimax.io` rejects this key.
- Chat history stays in the app's WebView storage (last 200 messages, last 40
  sent as context). "New chat" clears it. `<think>` reasoning is shown folded
  and is not sent back to the model.

## Build

```bash
bash kernel/android-simple/build.sh            # dist/Saplingagent-Android-MiniMax.apk
adb install -r dist/Saplingagent-Android-MiniMax.apk
```

Needs Node, JDK 17+, Android SDK Platform 35 and Build-Tools 36.0.0, and the
existing signing key in `local-secrets/android/`.

The key is read at build time from `local-secrets/api-keys/minimax.json`
(`{"api_key": "..."}`), which Git ignores. Overrides:
`SAPLING_MINIMAX_KEY_FILE`, `SAPLING_MINIMAX_ENDPOINT`, `SAPLING_MINIMAX_MODEL`.

**The key is inside the APK.** Anyone who has the APK can extract it and use
your MiniMax quota. Keep this APK private, do not attach it to GitHub
Releases, and rotate the key in the MiniMax console if the APK leaks; then
rebuild.
