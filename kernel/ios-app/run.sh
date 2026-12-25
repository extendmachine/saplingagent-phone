#!/bin/bash
# Builds the iOS app and installs it on your iPhone.
#   run.sh            install the app with phone control that needs no Mac (iOS 27), and pair it
#   run.sh install    the same without pairing; the app can pair by itself
#   run.sh control    older way: phone control that runs while this command runs (Ctrl-C stops it)
#   run.sh simulator  use a running iOS Simulator instead of an iPhone
# Settings: SAPLING_TEAM (Apple team ID), SAPLING_DEVICE (device ID), SAPLING_BUNDLE_ID.
set -euo pipefail
cd "$(dirname "$0")"
fail() { printf '%s\n' "$@" >&2; exit 1; }

mode="${1:-pair}"
case "$mode" in pair|install|control|simulator) ;; *) fail "Usage: run.sh [install|control|simulator]" ;; esac

if ! xcodebuild -version >/dev/null 2>&1; then
  export DEVELOPER_DIR=/Applications/Xcode.app/Contents/Developer
  xcodebuild -version >/dev/null 2>&1 || fail "Install Xcode from the App Store and open it once. / 请先从 App Store 安装 Xcode 并打开一次。"
fi

mkdir -p build
local=build/Local.xcconfig
saved() { [[ -f "$local" ]] && sed -n "s/^$1 = //p" "$local" || true; }
token="$(saved SAPLING_BRIDGE_TOKEN)"
[[ ${#token} -ge 32 ]] || token="$(openssl rand -hex 24)"
version="$(sed -n 's/^ *"version": *"\([0-9.]*\)".*/\1/p' ../manifest.json | head -1)"

team="${SAPLING_TEAM:-$(saved DEVELOPMENT_TEAM)}"
if [[ "$mode" == simulator ]]; then
  device="${SAPLING_DEVICE:-$(xcrun simctl list devices booted | sed -nE 's/.*\(([0-9A-F-]{36})\) \(Booted\).*/\1/p' | head -1)}"
  [[ -n "$device" ]] || fail "Start an iPhone in the Simulator app first. / 请先在“模拟器”里启动一台 iPhone。"
else
  if [[ -z "$team" ]]; then
    team="$(security find-certificate -c "Apple Development" -p 2>/dev/null | openssl x509 -noout -subject -nameopt sep_multiline 2>/dev/null | sed -n 's/^ *OU=//p' | head -1)" || true
  fi
  [[ -n "$team" ]] || fail "No Apple signing identity was found." \
    "Add your Apple Account in Xcode > Settings > Accounts, create an Apple Development certificate there, then run this again." \
    "没有找到 Apple 签名身份。请在 Xcode > Settings > Accounts 添加 Apple 账户并创建 Apple Development 证书，然后重新运行。"
  device="${SAPLING_DEVICE:-}"
  if [[ -z "$device" ]]; then
    found="$(xcodebuild -project Saplingagent.xcodeproj -scheme PhoneControl -showdestinations 2>/dev/null | sed '/Ineligible/,$d' |
      sed -nE 's/.*platform:iOS,.* id:([^,]+), name:(.*) \}/\1 \2/p' | grep -vi placeholder || true)"
    [[ -n "$found" ]] || fail "No iPhone was found. Connect it, unlock it, tap Trust, and turn on Developer Mode in Settings > Privacy & Security." \
      "没有找到 iPhone。请连接并解锁手机，点“信任”，并在 设置 > 隐私与安全性 中打开“开发者模式”。"
    [[ "$(wc -l <<<"$found")" -eq 1 ]] || fail "Several devices were found. Choose one with SAPLING_DEVICE=<id>: / 找到多台设备，请用 SAPLING_DEVICE=<id> 指定：" "$found"
    device="${found%% *}"
  fi
fi

# Bundle IDs are unique across Apple accounts, so the default includes the team.
bundle="${SAPLING_BUNDLE_ID:-org.saplingagent.ios${team:+.$(tr '[:upper:]' '[:lower:]' <<<"$team")}}"

# A test connection kept outside Git is built into the app. Delete the file to build without it.
test_ai=../../local-secrets/api-keys/ios-test-ai.json
test_value=""
if [[ -f "$test_ai" ]]; then
  test_value="$(base64 < "$test_ai" | tr -d '\n' | tr '+/' '-_')"
  echo "This build contains the API key from local-secrets/api-keys/ios-test-ai.json. Do not share it. / 此构建内含测试用 API 密钥，请勿分发。"
fi

core=""
if [[ "$mode" == pair || "$mode" == install ]]; then
  echo "Building phone control… The first time takes a few minutes. / 正在构建手机控制，首次需要几分钟…"
  bash PhoneCore/build.sh
  core=PHONE_CORE
fi

# Apple allows VPN extensions only with a paid account. Xcode knows which kind the team is.
vpn=""
if [[ -n "$core" ]]; then
  if defaults export com.apple.dt.Xcode - 2>/dev/null | plutil -extract IDEProvisioningTeamByIdentifier json -o - - 2>/dev/null |
    tr '{' '\n' | grep "\"teamID\":\"$team\"" | grep -q '"isFreeProvisioningTeam":false'; then
    vpn=LOOPBACK_VPN
    echo "Building the Clash core for the VPN… / 正在构建 VPN 的 Clash 内核…"
    bash ClashCore/build.sh
  else
    echo "Without a paid Apple developer account the app has no loopback VPN of its own; use Clash Mi. / 没有付费的 Apple 开发者账号，App 不含内置回环 VPN，请使用 Clash Mi。"
  fi
fi

cat > "$local" <<EOF
SAPLING_BUNDLE_ID = $bundle
SAPLING_VERSION = ${version:-1.0.4}
SAPLING_BRIDGE_TOKEN = $token
SAPLING_TEST_AI = $test_value
SAPLING_PHONE_CORE[sdk=iphoneos*] = $core
SAPLING_VPN[sdk=iphoneos*] = $vpn
DEVELOPMENT_TEAM = $team
EOF
chmod 600 "$local"

args=(-project Saplingagent.xcodeproj -destination "id=$device" -derivedDataPath build/DerivedData -allowProvisioningUpdates -allowProvisioningDeviceRegistration)
products=build/DerivedData/Build/Products
if [[ "$mode" == pair || "$mode" == install ]]; then
  xcodebuild build -quiet -scheme Saplingagent "${args[@]}"
  xcrun devicectl device install app --device "$device" "$products/Debug-iphoneos/Saplingagent.app"
  echo "Installed. / 已安装。"
  [[ "$mode" == pair ]] || exit 0
  # Whoever has this file can operate the phone. It stays in the Git-ignored folder for credentials.
  secrets=../../local-secrets/ssh
  mkdir -p "$secrets"
  bash PhoneCore/build.sh pair
  (umask 077; build/PhoneCore/pair pair -udid "$device" -out "$secrets/ios-pairing-$device.plist" >/dev/null) ||
    fail "Pairing over USB failed. Unlock the phone and run this again, or pair in the app: Settings > Phone control. / USB 配对失败，请解锁手机后重试，或在 App 的 设置 > 手机控制 里配对。"
  xcrun devicectl device copy to --quiet --device "$device" --domain-type appDataContainer --domain-identifier "$bundle" \
    --source "$secrets/ios-pairing-$device.plist" --destination Library/phone-pairing.plist
  echo "Paired. Next, set up the loopback VPN in the app: Settings > Phone control. / 已配对。接下来在 App 的 设置 > 手机控制 里设置回环 VPN。"
  exit
fi

echo "Building… / 正在构建…"
xcodebuild build-for-testing -quiet -scheme PhoneControl "${args[@]}"
# Starting the test only installs the control part, so install the app itself first.
if [[ "$mode" == simulator ]]; then xcrun simctl install "$device" "$products/Debug-iphonesimulator/Saplingagent.app"
else xcrun devicectl device install app --device "$device" "$products/Debug-iphoneos/Saplingagent.app"; fi
# Start again when the app asks for it (the user stopped the session with the volume buttons) and
# when the control part was closed on the phone. Give up when it repeatedly does not start.
trap 'exit 130' INT TERM
failures=0
while :; do
  echo "Starting phone control. Keep the phone unlocked. / 正在启动手机控制，请保持手机解锁。"
  xcodebuild test-without-building -collect-test-diagnostics never -scheme PhoneControl "${args[@]}" 2>&1 | tee build/phone-control.log | awk '
    /SAPLING_PHONE_CONTROL_READY/ { print "Phone control is running. Leave this window open; Ctrl-C stops it. / 手机控制运行中。请保留此窗口，按 Ctrl-C 停止。"; fflush() }
    /error:|Testing failed/ && !/devicectl/ { print; fflush() }' || true
  if grep -q '^SAPLING_PHONE_CONTROL_READY' build/phone-control.log; then failures=0; else failures=$((failures + 1)); fi
  [[ $failures -lt 5 ]] || break
  sleep 3
done
echo "Phone control did not start. Details: kernel/ios-app/build/phone-control.log / 手机控制没有启动，详情见该日志。"
exit 1
