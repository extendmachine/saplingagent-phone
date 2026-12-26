#!/usr/bin/env bash
# Host test for on-phone packaging (AppPackager/ApkDeriver/AxmlPatcher/TarGzWriter):
# builds a small standalone APK from a dummy payload, derives an app from it with a
# throwaway test key, then checks the result with the Android SDK tools.
set -euo pipefail
native="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd -P)"
root="$(cd "$native/../.." && pwd -P)"
sdk="${SAPLING_ANDROID_SDK:-${ANDROID_SDK_ROOT:-${ANDROID_HOME:-$HOME/Library/Android/sdk}}}"
jdk="${SAPLING_ANDROID_JDK:-${JAVA_HOME:-/Applications/Android Studio.app/Contents/jbr/Contents/Home}}"
tools="$sdk/build-tools/36.0.0"
platform="$sdk/platforms/android-35/android.jar"
mkdir -p "$root/.cache"
work="$(mktemp -d "$root/.cache/derive-test.XXXXXX")"
trap 'rm -rf -- "$work"' EXIT

payload="$work/payload"
mkdir -p "$payload/assets/empty" "$payload/lib/arm64-v8a"
tar -czf "$payload/assets/debian.tar.gz" -C "$payload/assets/empty" .
cp "$payload/assets/debian.tar.gz" "$payload/assets/project.tar.gz"
printf '#!/bin/bash\n' > "$payload/assets/start.sh"
cp "$native/standalone/assign-ai.mjs" "$payload/assets/"
printf 'licenses\n' > "$payload/assets/licenses.txt"
tar -cf "$payload/assets/network-tools.tar" -C "$payload/assets/empty" .
for lib in libproot libproot_loader libtalloc libandroid-shmem libsaplingclash; do printf 'ELF' > "$payload/lib/arm64-v8a/$lib.so"; done
SAPLING_ANDROID_STANDALONE_PAYLOAD="$payload" bash "$native/build.sh" Saplingagent "$work/base.apk" >/dev/null

password=test-only-password
"$jdk/bin/keytool" -genkeypair -storetype PKCS12 -keystore "$work/test.p12" -storepass "$password" -keypass "$password" \
  -alias test -dname 'CN=Derive test' -keyalg RSA -keysize 2048 -validity 2 >/dev/null 2>&1

mkdir -p "$work/apksig" "$work/classes" "$work/gen"
(cd "$work/apksig" && unzip -q "$tools/lib/apksigner.jar" 'com/android/apksig/*')
# R.java for the sources, the same way build.sh generates it.
cp -R "$native/res" "$work/res"
mkdir -p "$work/res/raw"
sed -e '/^\/\//d' -e 's/^export function /function /' "$native/../ui/setup/select-sheet.mjs" > "$work/res/raw/select_sheet.js"
printf '<resources><string name="account_server" translatable="false">https://example.test</string><string name="project_folder" translatable="false">Saplingagent</string><bool name="standalone">true</bool></resources>\n' > "$work/res/values/project.xml"
"$tools/aapt2" compile --dir "$work/res" -o "$work/res.zip"
"$tools/aapt2" link -I "$platform" --manifest "$native/standalone/AndroidManifest.xml" --java "$work/gen" \
  --min-sdk-version 26 --target-sdk-version 34 -o "$work/r.apk" "$work/res.zip"
classpath="$platform:$work/apksig"
"$jdk/bin/javac" -nowarn -Xlint:-options --release 8 -classpath "$classpath" -d "$work/classes" \
  "$work/gen/org/saplingagent/android/R.java" "$native/src/org/saplingagent/android/"*.java "$native/test/ApkDeriverTest.java" \
  2>&1 | { grep -v '^注:\|^Note:' || true; }
# The test runs only plain-Java code paths; android.jar stubs satisfy class linking.
"$jdk/bin/java" --enable-native-access=ALL-UNNAMED -cp "$work/classes:$work/apksig:$platform" org.saplingagent.android.ApkDeriverTest \
  "$work/base.apk" "$work" "$work/test.p12" "$password"

derived="$work/derived.apk"
fail() { printf 'derive-test: FAIL %s\n' "$1" >&2; exit 1; }
env JAVA_HOME="$jdk" "$tools/apksigner" verify --min-sdk-version 26 -v "$derived" 2>/dev/null | grep -q 'Verified using v2 scheme (APK Signature Scheme v2): true' || fail 'v2 signature'
env JAVA_HOME="$jdk" "$tools/apksigner" verify --print-certs "$derived" 2>/dev/null | grep -q 'CN=Derive test' || fail 'signer'
"$tools/zipalign" -c 4 "$derived" || fail 'alignment'
badging="$("$tools/aapt2" dump badging "$derived")"
grep -q "package: name='org.saplingagent.android.standalone.d01abc123'" <<<"$badging" || fail 'package name'
grep -q "application-label:'Saplingagent（本机）.01-修改'" <<<"$badging" || fail 'label'
grep -q "icon='res/mipmap-anydpi[^']*/ic_package_icon.xml'" <<<"$badging" || fail 'picked icon in manifest'
grep -q "icon='res/drawable[^']*/ic_sapling.xml'" <<<"$("$tools/aapt2" dump badging "$work/base.apk")" || fail 'base icon unchanged'
cmp -s <(unzip -p "$derived" assets/assign-ai.mjs) "$native/standalone/assign-ai.mjs" || fail 'assign-ai.mjs'
unzip -l "$derived" assets/network-tools.tar >/dev/null || fail 'network tools'
cmp -s <(unzip -p "$derived" "$(cat "$work/icon-entry.txt")") "$work/icon.png" || fail 'picked icon image'
xml="$("$tools/aapt2" dump xmltree --file AndroidManifest.xml "$derived")"
grep -q 'authorities.*"org.saplingagent.android.standalone.d01abc123.share"' <<<"$xml" || fail 'provider authority'
grep -q 'android:name(0x01010003)="org.saplingagent.android.MainActivity"' <<<"$xml" || fail 'activity class'
unzip -l "$derived" | grep -q 'assets/derivation.json' || fail 'derivation.json'
unzip -l "$derived" | grep -q 'META-INF/.*\.RSA' && fail 'old v1 signature kept'
unzip -l "$derived" | grep -q 'classes.dex' || fail 'classes.dex'
(cd "$work" && unzip -o -q "$derived" assets/derivation.json && [[ -r assets/derivation.json ]]) || fail 'unzip mode of new entries'
mkdir "$work/out"
unzip -p "$derived" assets/project.tar.gz | tar -xzf - -C "$work/out"
listing="$(unzip -p "$derived" assets/project.tar.gz | tar -tvzf -)"
[[ ! -e "$work/out/local-secrets" ]] || fail 'local-secrets packaged'
[[ ! -e "$work/out/.runtime/kernel-operation.lock" ]] || fail 'lock packaged'
[[ "$(readlink "$work/out/node-link")" == /usr/bin/node ]] || fail 'rootfs link not translated'
[[ "$(readlink "$work/out/self-link")" == /opt/saplingagent/Saplingagent/data ]] || fail 'project link not translated'
[[ "$(readlink "$work/out/relative-link")" == data ]] || fail 'relative link changed'
[[ "$(cat "$work/out/.runtime/tool-bindings.json")" == '{"rounded":true}' ]] || fail 'replacement content'
grep -q '世界' "$work/out/data/"n*/chat.json || fail 'long path content'
grep -q '^l' <<<"$listing" || fail 'symlink entries'
printf 'derive-test: OK (%s)\n' "$(basename "$derived")"
