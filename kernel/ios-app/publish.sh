#!/bin/bash
# Builds the app for TestFlight, without phone control.
#   publish.sh          build and check build/TestFlight/Saplingagent.ipa
#   publish.sh upload   build, check and upload it to App Store Connect
# Settings: SAPLING_TEAM (paid Apple team ID, required), SAPLING_BUNDLE_ID, SAPLING_BUILD.
# Xcode must be signed in to an Apple Account of that team, or set SAPLING_ASC_KEY (path of the
# .p8 file), SAPLING_ASC_KEY_ID and SAPLING_ASC_ISSUER for an App Store Connect API key.
set -euo pipefail
cd "$(dirname "$0")"
fail() { printf '%s\n' "$@" >&2; exit 1; }
mode="${1:-build}"
case "$mode" in build|upload) ;; *) fail "Usage: publish.sh [upload]" ;; esac
team="${SAPLING_TEAM:-}"
[[ -n "$team" ]] || fail "Set SAPLING_TEAM to your paid Apple team ID. / 请用 SAPLING_TEAM 指定付费的 Apple 团队 ID。"
xcodebuild -version >/dev/null 2>&1 || export DEVELOPER_DIR=/Applications/Xcode.app/Contents/Developer

out=build/TestFlight
rm -rf "$out"
mkdir -p "$out"
chmod 700 "$out"
bundle="${SAPLING_BUNDLE_ID:-org.saplingagent.ios}"
number="${SAPLING_BUILD:-$(date -u +%Y%m%d%H%M)}"
version="$(sed -n 's/^ *"version": *"\([0-9.]*\)".*/\1/p' ../manifest.json | head -1)"

test_ai=../../local-secrets/api-keys/ios-test-ai.json
test_value=""
if [[ -f "$test_ai" ]]; then
  test_value="$(base64 < "$test_ai" | tr -d '\n' | tr '+/' '-_')"
  echo "This build contains the API key from local-secrets/api-keys/ios-test-ai.json. Every tester can extract and use it. / 此构建内含测试用 API 密钥，每位测试者都能提取并使用它。"
fi

settings="$out/TestFlight.xcconfig"
(umask 077; cat > "$settings" <<EOF
SAPLING_BUNDLE_ID = $bundle
SAPLING_VERSION = ${version:?}
SAPLING_BRIDGE_TOKEN =
SAPLING_PHONE_CORE =
SAPLING_VPN =
SAPLING_TEST_AI = $test_value
DEVELOPMENT_TEAM = $team
CURRENT_PROJECT_VERSION = $number
INFOPLIST_FILE = $out/Info.plist
CODE_SIGNING_ALLOWED = NO
EOF
)
# Signed once, for distribution, during export: development signing would need a registered device.
# The silent background audio only serves phone control.
cp Config/App-Info.plist "$out/Info.plist"
/usr/libexec/PlistBuddy -c "Delete :UIBackgroundModes" -c "Delete :NSBonjourServices" "$out/Info.plist"

account=(-allowProvisioningUpdates)
if [[ -n "${SAPLING_ASC_KEY:-}" ]]; then
  account+=(-authenticationKeyPath "$SAPLING_ASC_KEY" -authenticationKeyID "${SAPLING_ASC_KEY_ID:?}" -authenticationKeyIssuerID "${SAPLING_ASC_ISSUER:?}")
fi
options() {
  cat > "$out/$1.plist" <<EOF
<?xml version="1.0" encoding="UTF-8"?>
<!DOCTYPE plist PUBLIC "-//Apple//DTD PLIST 1.0//EN" "http://www.apple.com/DTDs/PropertyList-1.0.dtd">
<plist version="1.0"><dict>
<key>method</key><string>app-store-connect</string>
<key>destination</key><string>$1</string>
<key>teamID</key><string>$team</string>
<key>signingStyle</key><string>automatic</string>
<key>manageAppVersionAndBuildNumber</key><false/>
</dict></plist>
EOF
}

echo "Building $version ($number)… / 正在构建…"
xcodebuild archive -quiet -project Saplingagent.xcodeproj -scheme Saplingagent -configuration Release \
  -destination "generic/platform=iOS" -derivedDataPath build/dd-testflight -archivePath "$out/Saplingagent.xcarchive" -xcconfig "$settings"

app="$out/Saplingagent.xcarchive/Products/Applications/Saplingagent.app"
value() { /usr/libexec/PlistBuddy -c "Print :$1" "$app/Info.plist" 2>/dev/null || true; }
[[ "$(value CFBundleIdentifier)" == "$bundle" && "$(value CFBundleVersion)" == "$number" ]] || fail "The build has the wrong bundle ID or number."
[[ -z "$(value SaplingBridgeToken)" && -z "$(value UIBackgroundModes)" && -z "$(value NSBonjourServices)" ]] || fail "The build still contains phone control settings."
[[ "$(value SaplingTestAI)" == "$test_value" ]] || fail "The test connection was not built in correctly."
[[ -f "$app/PrivacyInfo.xcprivacy" && ! -d "$app/PlugIns" ]] || fail "The build lacks its privacy file or contains test code."

options export
xcodebuild -exportArchive -quiet -archivePath "$out/Saplingagent.xcarchive" -exportPath "$out" -exportOptionsPlist "$out/export.plist" "${account[@]}"
echo "Ready: kernel/ios-app/$out/Saplingagent.ipa / 已生成。"
[[ "$mode" == upload ]] || exit 0
options upload
xcodebuild -exportArchive -archivePath "$out/Saplingagent.xcarchive" -exportPath "$out/upload" -exportOptionsPlist "$out/upload.plist" "${account[@]}"
echo "Uploaded. Apple processes the build before it appears in TestFlight. / 已上传，Apple 处理后会出现在 TestFlight。"
