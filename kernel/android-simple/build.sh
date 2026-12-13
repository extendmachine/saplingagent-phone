#!/usr/bin/env bash
# Build the simple MiniMax chat APK. The API key is read at build time from
# local-secrets/api-keys/minimax.json and written only into the temporary
# build folder; it never enters source or Git, but it IS inside the APK.
set -euo pipefail

native="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd -P)"
root="$(cd "$native/../.." && pwd -P)"
output="${1:-$root/dist/Saplingagent-Android-MiniMax.apk}"
key_file="${SAPLING_MINIMAX_KEY_FILE:-$root/local-secrets/api-keys/minimax.json}"
endpoint="${SAPLING_MINIMAX_ENDPOINT:-https://api.minimaxi.com/v1/chat/completions}"
model="${SAPLING_MINIMAX_MODEL:-MiniMax-M3}"
# Bump only for a rebuild of the same kernel version (0-99).
revision=0

sdk="${SAPLING_ANDROID_SDK:-${ANDROID_SDK_ROOT:-${ANDROID_HOME:-$HOME/Library/Android/sdk}}}"
jdk="${SAPLING_ANDROID_JDK:-${JAVA_HOME:-}}"
studio_jdk='/Applications/Android Studio.app/Contents/jbr/Contents/Home'
if [[ -z "$jdk" && -x "$studio_jdk/bin/javac" ]]; then jdk="$studio_jdk"; fi
[[ -x "$jdk/bin/javac" ]] || { echo 'Set SAPLING_ANDROID_JDK to a JDK 17 or later.' >&2; exit 1; }
tools="$sdk/build-tools/36.0.0"
platform="$sdk/platforms/android-35/android.jar"
for tool in aapt2 d8 zipalign apksigner; do
  [[ -x "$tools/$tool" ]] || { echo 'Install Android SDK Build-Tools 36.0.0.' >&2; exit 1; }
done
[[ -f "$platform" ]] || { echo 'Install Android SDK Platform 35.' >&2; exit 1; }
[[ -f "$key_file" ]] || { echo "Missing MiniMax key file: $key_file" >&2; exit 1; }
signing="$root/local-secrets/android"
[[ -f "$signing/signing.p12" && -f "$signing/signing-password" ]] || {
  echo 'Missing the Saplingagent signing key in local-secrets/android.' >&2; exit 1; }

version="$(node -p 'require(process.argv[1]).version' "$root/kernel/manifest.json")"
if [[ ! "$version" =~ ^([0-9]+)\.([0-9]+)\.([0-9]+)$ ]] || (( BASH_REMATCH[2] > 99 || BASH_REMATCH[3] > 99 )); then
  echo "Kernel version $version cannot be mapped to an Android versionCode." >&2; exit 1
fi
version_code=$(( BASH_REMATCH[1] * 1000000 + BASH_REMATCH[2] * 10000 + BASH_REMATCH[3] * 100 + revision ))

mkdir -p "$root/.cache" "$(dirname "$output")"
umask 077
stage="$(mktemp -d "$root/.cache/android-simple.XXXXXX")"
trap 'rm -rf -- "$stage"' EXIT

cp -R "$native/res" "$stage/res"
# Key, endpoint and model become string resources; the key is validated so it
# needs no XML escaping and is never printed.
node - "$key_file" "$endpoint" "$model" "$stage/res/values/minimax.xml" <<'EOF'
const fs = require('fs');
const [keyFile, endpoint, model, out] = process.argv.slice(2);
const key = String(JSON.parse(fs.readFileSync(keyFile, 'utf8')).api_key || '');
if (!/^[A-Za-z0-9._-]{20,400}$/.test(key)) { console.error('The MiniMax key file has no usable api_key.'); process.exit(1); }
if (!/^https:\/\/[^\s<>&"']+$/.test(endpoint)) { console.error('Endpoint must be an https URL.'); process.exit(1); }
if (!/^[A-Za-z0-9._-]+$/.test(model)) { console.error('Invalid model name.'); process.exit(1); }
fs.writeFileSync(out, '<resources>' +
  `<string name="minimax_api_key" translatable="false">${key}</string>` +
  `<string name="minimax_endpoint" translatable="false">${endpoint}</string>` +
  `<string name="minimax_model" translatable="false">${model}</string>` +
  '</resources>\n', { mode: 0o600 });
EOF

mkdir -p "$stage/gen" "$stage/classes" "$stage/dex"
"$tools/aapt2" compile --dir "$stage/res" -o "$stage/res.zip"
"$tools/aapt2" link -I "$platform" --manifest "$native/AndroidManifest.xml" --java "$stage/gen" \
  -A "$native/assets" \
  --min-sdk-version 26 --target-sdk-version 34 --version-code "$version_code" --version-name "$version" \
  -o "$stage/resources.apk" "$stage/res.zip"
"$jdk/bin/javac" --release 8 -nowarn -classpath "$platform" -d "$stage/classes" \
  "$stage/gen/org/saplingagent/simple/R.java" "$native"/src/org/saplingagent/simple/*.java
"$jdk/bin/jar" cf "$stage/classes.jar" -C "$stage/classes" .
env JAVA_HOME="$jdk" "$tools/d8" --min-api 26 --lib "$platform" --output "$stage/dex" "$stage/classes.jar"
(cd "$stage/dex" && zip -q -0 "$stage/resources.apk" classes.dex)
"$tools/zipalign" -f 4 "$stage/resources.apk" "$stage/aligned.apk"
env JAVA_HOME="$jdk" "$tools/apksigner" sign --ks "$signing/signing.p12" \
  --ks-key-alias saplingagent --ks-pass "file:$signing/signing-password" --v4-signing-enabled false \
  --out "$stage/signed.apk" "$stage/aligned.apk"
env JAVA_HOME="$jdk" "$tools/apksigner" verify "$stage/signed.apk"
umask 022
mv "$stage/signed.apk" "$output"
chmod 644 "$output"
(cd "$(dirname "$output")" && shasum -a 256 "$(basename "$output")" > "$(basename "$output").sha256")
printf 'Signed APK: %s (model %s, version %s)\n' "$output" "$model" "$version"
